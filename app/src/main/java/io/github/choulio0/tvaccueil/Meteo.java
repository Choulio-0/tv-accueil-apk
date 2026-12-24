package io.github.choulio0.tvaccueil;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Handler;
import android.os.SystemClock;
import android.util.Log;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;

/**
 * La température et le ciel maintenant. Si une ville a été choisie depuis un téléphone : Open-Meteo, qui donne aussi
 * les prévisions de {@link PopupMeteo}. Sans ville, ou sans réponse : l'appli Weather (io.github.sumyabazar1.weather)
 * via son GlanceProvider, comme dans l'ancien lanceur ; l'accueil ne va alors pas sur Internet.
 * Lu quand l'accueil revient au premier plan, puis toutes les 10 minutes. Pas de réponse : rien n'est affiché.
 */
final class Meteo {
    interface Ecouteur {
        /** icone = 0 et texte vide quand il n'y a rien à montrer. */
        void meteo(String texte, int icone);
    }

    private static final Uri ADRESSE = Uri.parse("content://io.github.sumyabazar1.weather.glance/now");
    static final String PAQUET = "io.github.sumyabazar1.weather";
    private static final long TOUTES_LES = 10 * 60_000L, APRES_ECHEC = 60_000L;
    /** Sans Internet, une vieille lecture ne se montre pas plus longtemps que ça. */
    private static final long GARDEE = 3 * 3_600_000L;

    /** La dernière lecture d'Open-Meteo, commune à l'accueil et à l'écran de veille. */
    private static final class Lecture {
        final String ville;
        final Previsions previsions;
        final long heure = SystemClock.elapsedRealtime();

        Lecture(String ville, Previsions previsions) {
            this.ville = ville;
            this.previsions = previsions;
        }
    }

    private static volatile Lecture derniere;

    private final Context ctx;
    private final Handler principal;
    private final Ecouteur ecouteur;
    private boolean enMarche;

    private final Runnable tic = new Runnable() {
        @Override
        public void run() {
            if (enMarche) lire();
        }
    };

    Meteo(Context ctx, Handler principal, Ecouteur ecouteur) {
        this.ctx = ctx.getApplicationContext();
        this.principal = principal;
        this.ecouteur = ecouteur;
    }

    void demarrer() {
        if (enMarche) return;
        enMarche = true;
        principal.post(tic);
    }

    void arreter() {
        enMarche = false;
        principal.removeCallbacks(tic);
    }

    /** La ville a pu changer. */
    void relire() {
        principal.removeCallbacks(tic);
        if (enMarche) principal.post(tic);
    }

    /** Les prévisions pour la ville choisie, ou null (pas de ville, ou rien de récent). */
    static Previsions previsions(Context c) {
        return recentes(Reglages.ville(c), GARDEE);
    }

    private static Previsions recentes(JSONObject ville, long age) {
        Lecture l = derniere;
        return l != null && ville != null && l.ville.equals(ville.toString())
                && SystemClock.elapsedRealtime() - l.heure < age ? l.previsions : null;
    }

    /**
     * Demande les prévisions à Open-Meteo, sauf si elles ont moins de 10 minutes. Une demande à la fois. Renvoie dans
     * combien de temps relire : bientôt sans réseau (la TV vient de s'allumer), comme d'habitude après un refus.
     */
    private static synchronized long chercher(JSONObject ville) {
        if (recentes(ville, TOUTES_LES) != null) return TOUTES_LES;
        HttpURLConnection h = null;
        try {
            h = Maj.ouvrir(Previsions.adresse(ville));
            h.setReadTimeout(15_000);
            if (h.getResponseCode() != 200) throw new IllegalStateException("réponse " + h.getResponseCode());
            try (InputStream in = h.getInputStream()) {
                derniere = new Lecture(ville.toString(), new Previsions(Maj.lire(in)));
            }
        } catch (IOException | JSONException | RuntimeException e) {
            Log.w("TvAccueilMeteo", "Open-Meteo", e);
            if (e instanceof IOException) return APRES_ECHEC;
        } finally {
            if (h != null) h.disconnect();
        }
        return TOUTES_LES;
    }

    private void lire() {
        // Il faut parfois télécharger d'abord : jamais sur le fil de l'écran.
        new Thread(() -> {
            JSONObject ville = Reglages.ville(ctx);
            long suite = ville == null ? TOUTES_LES : chercher(ville);
            Previsions p = recentes(ville, GARDEE);
            int[] lu = p == null ? interroger() : new int[]{p.degres, p.code, p.jour ? 1 : 0};
            String texte = lu == null ? "" : lu[0] + "°";
            int icone = lu == null ? 0 : icone(lu[1], lu[2] == 1);
            principal.post(() -> {
                if (!enMarche) return;
                ecouteur.meteo(texte, icone);
                principal.removeCallbacks(tic);
                principal.postDelayed(tic, suite);
            });
        }, "meteo").start();
    }

    /** {degrés, code météo WMO, 1 le jour}, ou null. */
    private int[] interroger() {
        try (Cursor c = ctx.getContentResolver().query(ADRESSE, null, null, null, null)) {
            if (c == null || !c.moveToFirst()) return null;
            return new int[]{c.getInt(c.getColumnIndexOrThrow("temp")),
                    c.getInt(c.getColumnIndexOrThrow("code")),
                    c.getInt(c.getColumnIndexOrThrow("day"))};
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** Le dessin pour un code météo WMO (même découpage que l'ancien lanceur). */
    static int icone(int code, boolean jour) {
        if (code <= 1) return jour ? R.drawable.meteo_soleil : R.drawable.meteo_lune;
        if (code <= 3 || code == 45 || code == 48) return R.drawable.meteo_nuage;
        if (code >= 95) return R.drawable.meteo_orage;
        if ((code >= 71 && code <= 77) || code == 85 || code == 86) return R.drawable.meteo_neige;
        return R.drawable.meteo_pluie;
    }
}
