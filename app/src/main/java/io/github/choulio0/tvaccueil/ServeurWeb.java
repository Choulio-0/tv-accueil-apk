package io.github.choulio0.tvaccueil;

import android.content.Context;
import android.os.SystemClock;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.SecureRandom;
import java.util.Locale;

/**
 * La page pour un téléphone sans l'appli Télécommande (un iPhone) : les profils (créer, passer, prénom, photo,
 * supprimer), les fonds d'écran et les liens du profil de la TV, la ville de la météo, l'intro du démarrage et
 * « ouvrir ce lien sur la TV », rien d'autre. La page elle-même est
 * libre, mais toute demande porte le code à 4 chiffres affiché par {@link PopupTelephone} (en-tête X-Code) : fenêtre
 * fermée, ou 3 mauvais codes, et il faut la rouvrir.
 */
final class ServeurWeb {
    /** Fenêtre oubliée ouverte : le code s'éteint après 30 min sans demande du téléphone. */
    private static final long DUREE = 30 * 60_000L;

    private static String code;
    private static int essais;
    private static long fin;

    private final Serveur serveur;
    private final Context ctx;
    private final ServeurFonds fonds;
    private final ServeurProfils profils;

    ServeurWeb(Serveur serveur, ServeurFonds fonds, ServeurProfils profils) {
        this.serveur = serveur;
        ctx = serveur.ctx;
        this.fonds = fonds;
        this.profils = profils;
    }

    /** Un nouveau code (la fenêtre s'ouvre). */
    static synchronized String ouvrir() {
        code = String.format(Locale.ROOT, "%04d", new SecureRandom().nextInt(10000));
        essais = 3;
        fin = SystemClock.elapsedRealtime() + DUREE;
        return code;
    }

    static synchronized void fermer() {
        code = null;
    }

    /** Null si le code est bon ; sinon « code » (faux) ou « ferme » (il faut rouvrir la fenêtre). */
    private static synchronized String refus(String essai) {
        long t = SystemClock.elapsedRealtime();
        if (code == null || essais <= 0 || t > fin) return "ferme";
        // Les essais ne reviennent pas après un bon code : 3 erreurs au total par ouverture.
        if (!code.equals(essai)) return --essais > 0 ? "code" : "ferme";
        fin = t + DUREE;
        return null;
    }

    Reponse traiter(Demande d) throws JSONException {
        String route = d.methode + " " + d.chemin;
        if (route.equals("GET /")) return page();
        String refus = refus(d.entete("x-code"));
        if (refus != null) return Reponse.erreur(403, refus);
        Profils.Profil p = Profils.courant(ctx);
        if (p == null) return Reponse.erreur(404, "profil");
        switch (route) {
            case "GET /web/profils":
                return Reponse.json(200, profils.liste());
            case "POST /web/creer": {
                // La TV passe sur le nouveau profil : la suite de la page le modifie.
                Profils.Profil n = Profils.creer(ctx, d.json().optString("prenom"));
                return n == null ? Reponse.erreur(400, "prenom")
                        : profils.profilPasser(new JSONObject().put("id", n.id));
            }
            case "POST /web/passer":
                return profils.profilPasser(d.json());
            case "POST /web/prenom":
                return profils.profilPrenom(d.json());
            case "GET /web/photo":
                return profils.photo(d.params.get("id"));
            case "POST /web/photo":
                return profils.profilPhoto(d.json());
            case "POST /web/profil/supprimer":
                return profils.profilSupprimer(d.json());
            case "GET /web/fonds":
                return fonds.liste(p.id);
            case "GET /web/vignette":
                return fonds.vignette(p.id, d.params.get("nom"));
            case "POST /web/choisir":
                return fonds.fondChoisir(d.json().put("id", p.id));
            case "POST /web/supprimer":
                return fonds.fondSupprimer(d.json().put("id", p.id));
            case "POST /web/renommer":
                return fonds.fondRenommer(d.json().put("id", p.id));
            case "GET /web/liens":
                return profils.liens(p.id);
            case "POST /web/liens":
                return profils.liensEnregistrer(d.json().put("id", p.id));
            case "POST /web/ouvrir":
                return Reponse.json(200, Liens.ouvrir(ctx, d.json().optString("u")));
            case "GET /web/ville": {
                JSONObject v = Reglages.ville(ctx);
                return Reponse.json(200, v == null ? new JSONObject() : v);
            }
            case "POST /web/ville": {
                // Vide : plus de ville, la météo revient à l'appli Weather.
                JSONObject v = d.json(), propre = Previsions.ville(v);
                if (propre == null && !v.optString("ville").isEmpty()) return Reponse.erreur(400, "ville");
                Reglages.setVille(ctx, propre);
                Reglages.change();
                return Reponse.ok();
            }
            case "POST " + Serveur.ENVOI_WEB:
                // Pas d'empreinte (Safari ne sait pas la calculer sans https) : la taille annoncée suffit.
                d.params.remove("sha");
                d.params.put("id", p.id);
                d.params.put("taille", String.valueOf(d.taille));
                d.params.put("choisir", "1");
                return fonds.fondEnvoyer(d);
            case "GET /web/intro":
                return Reponse.json(200, serveur.reglages());
            case "POST /web/intro":
                // Seulement ce réglage-là, pas les autres.
                return serveur.reglagesChanger(new JSONObject().put("intro", d.json().getBoolean("intro")));
            case "POST /web/intro/voir":
                return serveur.introVoir();
            case "POST /web/intro/supprimer":
                return serveur.introSupprimer();
            case "POST " + Serveur.ENVOI_INTRO_WEB:
                d.params.remove("sha");
                d.params.put("taille", String.valueOf(d.taille));
                return fonds.introEnvoyer(d);
            default:
                return Reponse.erreur(404, "route");
        }
    }

    private Reponse page() {
        try (InputStream in = ctx.getResources().openRawResource(R.raw.telephone)) {
            ByteArrayOutputStream o = new ByteArrayOutputStream(16384);
            byte[] b = new byte[4096];
            for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n);
            return new Reponse(200, "text/html; charset=utf-8", o.toByteArray());
        } catch (IOException e) {
            return Reponse.erreur(500, "page");
        }
    }
}
