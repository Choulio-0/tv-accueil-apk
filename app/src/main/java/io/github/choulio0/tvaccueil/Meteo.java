package io.github.choulio0.tvaccueil;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Handler;

/**
 * La température et le ciel maintenant, fournis par l'appli Weather (io.github.sumyabazar1.weather) via son
 * GlanceProvider, comme dans l'ancien lanceur. Ce lanceur n'a pas accès à Internet : c'est Weather qui va chercher.
 * Lu quand l'accueil revient au premier plan, puis toutes les 10 minutes. Pas de réponse : rien n'est affiché.
 */
final class Meteo {
    interface Ecouteur {
        /** icone = 0 et texte vide quand il n'y a rien à montrer. */
        void meteo(String texte, int icone);
    }

    private static final Uri ADRESSE = Uri.parse("content://io.github.sumyabazar1.weather.glance/now");
    private static final long TOUTES_LES = 10 * 60_000L;

    private final Context ctx;
    private final Handler principal;
    private final Ecouteur ecouteur;
    private boolean enMarche;

    private final Runnable tic = new Runnable() {
        @Override
        public void run() {
            if (!enMarche) return;
            lire();
            principal.postDelayed(this, TOUTES_LES);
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

    private void lire() {
        // Weather peut devoir télécharger d'abord : jamais sur le fil de l'écran.
        new Thread(() -> {
            int[] lu = interroger();
            String texte = lu == null ? "" : lu[0] + "°";
            int icone = lu == null ? 0 : icone(lu[1], lu[2] == 1);
            principal.post(() -> {
                if (enMarche) ecouteur.meteo(texte, icone);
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
