package io.github.choulio0.tvaccueil;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;

import org.json.JSONException;
import org.json.JSONObject;

/**
 * Les réglages de l'accueil, communs à toute la TV (tuile « Réglages de l'accueil » dans Toutes les applis, et
 * onglet Réglages de l'appli Télécommande).
 */
final class Reglages {
    private static final String PREFS = "reglages", ANIMATIONS = "animations_reduites", QUI = "qui_allumage",
            DIAPORAMA = "diaporama", INTRO = "intro_demarrage", HAUT_RETIRES = "haut_retires", AFFICHAGE = "affichage",
            GRANDES_ICONES = "grandes_icones", VILLE = "ville";
    private static final String FETES = "fetes"; // FETES
    /** Les délais proposés avant l'écran de veille (minutes) et la durée de chaque fond dans le diaporama (s). */
    static final int[] VEILLE_MINUTES = {2, 5, 10, 15, 30, 60};
    static final int[] DIAPORAMA_SECONDES = {10, 20, 30, 60};
    private static final int VEILLE_DEFAUT = 5 * 60_000, DIAPORAMA_DEFAUT = 20;
    private static final Handler principal = new Handler(Looper.getMainLooper());
    private static Runnable ecouteur;
    private static final String[] CLES_VOLUME = {"barre_largeur", "barre_hauteur", "barre_droite", "barre_y"};
    /** La barre de volume : largeur, hauteur, marge à droite, décalage vertical (px pour 1920×1080). */
    static final int[] VOLUME_DEFAUT = {96, 440, 96, 0};
    static final int[] VOLUME_MIN = {48, 160, 0, -440};
    static final int[] VOLUME_MAX = {260, 1000, 600, 440};
    /** Combien de temps la barre de volume reste affichée (ms, par pas de 50 ms). */
    static final int DUREE_VOLUME_DEFAUT = 4000, DUREE_VOLUME_MIN = 500, DUREE_VOLUME_MAX = 10_000;
    private static final String DUREE_VOLUME = "barre_duree";

    private Reglages() {
    }

    /** Animations réduites : choisi dans les réglages de l'accueil, ou échelle d'animation de la TV à 0. */
    static boolean animationsReduites(Context c) {
        return choixAnimationsReduites(c) || animationsCoupeesParLaTv(c);
    }

    static boolean choixAnimationsReduites(Context c) {
        return prefs(c).getBoolean(ANIMATIONS, false);
    }

    static void setAnimationsReduites(Context c, boolean oui) {
        prefs(c).edit().putBoolean(ANIMATIONS, oui).apply();
    }

    /** « Qui regarde ? » au démarrage de la TV et à la sortie de veille (s'il y a plusieurs profils). */
    static boolean quiAlAllumage(Context c) {
        return prefs(c).getBoolean(QUI, true);
    }

    static void setQuiAlAllumage(Context c, boolean oui) {
        prefs(c).edit().putBoolean(QUI, oui).apply();
    }

    /** L'intro (si elle a été envoyée) se joue au démarrage de la TV. */
    static boolean introAuDemarrage(Context c) {
        return prefs(c).getBoolean(INTRO, true);
    }

    static void setIntroAuDemarrage(Context c, boolean oui) {
        prefs(c).edit().putBoolean(INTRO, oui).apply();
    }

    /** Les boutons retirés de la rangée du haut. */
    static boolean[] boutonsRetires(Context c) {
        return BoutonsHaut.lire(prefs(c).getStringSet(HAUT_RETIRES, java.util.Collections.emptySet()));
    }

    static void setBoutonsRetires(Context c, boolean[] retires) {
        prefs(c).edit().putStringSet(HAUT_RETIRES, BoutonsHaut.cles(retires)).apply();
    }

    /** Comment les applis sont rangées en bas de l'accueil : VueDock.CLASSIQUE, ETAGERE ou HORIZON. */
    static int affichage(Context c) {
        int v = prefs(c).getInt(AFFICHAGE, VueDock.CLASSIQUE);
        return v < 0 || v >= VueDock.AFFICHAGES.length ? VueDock.CLASSIQUE : v;
    }

    static void setAffichage(Context c, int affichage) {
        prefs(c).edit().putInt(AFFICHAGE, affichage).apply();
    }

    /** Les applis en bas de l'accueil en plus grand, dans les trois affichages. */
    static boolean grandesIcones(Context c) {
        return prefs(c).getBoolean(GRANDES_ICONES, false);
    }

    static void setGrandesIcones(Context c, boolean oui) {
        prefs(c).edit().putBoolean(GRANDES_ICONES, oui).apply();
    }

    /** La ville de la météo, {ville, latitude, longitude} (voir Previsions.ville), ou null : pas choisie. */
    static JSONObject ville(Context c) {
        String v = prefs(c).getString(VILLE, null);
        try {
            return v == null ? null : new JSONObject(v);
        } catch (JSONException e) {
            return null;
        }
    }

    static void setVille(Context c, JSONObject ville) {
        prefs(c).edit().putString(VILLE, ville == null ? null : ville.toString()).apply();
    }

    // FETES {
    /** L'accueil s'habille pour Noël et le Nouvel An (voir Fete). */
    static boolean fetes(Context c) {
        return prefs(c).getBoolean(FETES, true);
    }

    static void setFetes(Context c, boolean oui) {
        prefs(c).edit().putBoolean(FETES, oui).apply();
    }

    // FETES }
    /** Combien de secondes chaque fond reste dans le diaporama de l'écran de veille. */
    static int diaporama(Context c) {
        return prefs(c).getInt(DIAPORAMA, DIAPORAMA_DEFAUT);
    }

    static void setDiaporama(Context c, int secondes) {
        prefs(c).edit().putInt(DIAPORAMA, Math.max(5, Math.min(600, secondes))).apply();
    }

    /**
     * Le délai avant l'écran de veille de la TV (ms) : c'est le réglage « mise en veille de l'écran » d'Android
     * (screen_off_timeout), que la TV utilise pour lancer son économiseur d'écran.
     */
    static int delaiVeille(Context c) {
        try {
            int v = Settings.System.getInt(c.getContentResolver(), Settings.System.SCREEN_OFF_TIMEOUT, VEILLE_DEFAUT);
            return v <= 0 ? VEILLE_DEFAUT : v;
        } catch (RuntimeException e) {
            return VEILLE_DEFAUT;
        }
    }

    /** Vrai si l'accueil a le droit de changer ce délai (accordé une fois par tvac : appops WRITE_SETTINGS). */
    static boolean peutChangerVeille(Context c) {
        try {
            return Settings.System.canWrite(c);
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** Change le délai avant l'écran de veille. Faux si l'accueil n'en a pas le droit. */
    static boolean setDelaiVeille(Context c, int minutes) {
        if (!peutChangerVeille(c)) return false;
        try {
            return Settings.System.putInt(c.getContentResolver(), Settings.System.SCREEN_OFF_TIMEOUT,
                    Math.max(1, Math.min(120, minutes)) * 60_000);
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** L'écran de veille de la TV est-il le nôtre, et activé (par tvac) ? */
    static boolean veilleTvActive(Context c) {
        try {
            String comp = Settings.Secure.getString(c.getContentResolver(), "screensaver_components");
            int oui = Settings.Secure.getInt(c.getContentResolver(), "screensaver_enabled", 0);
            return oui == 1 && comp != null && comp.contains(c.getPackageName());
        } catch (RuntimeException e) {
            return false;
        }
    }

    // ------------------------------------------------------------------ changements venus de l'appli

    /** L'accueil écoute les changements faits depuis l'appli (appelé sur le fil principal). */
    static void ecouter(Runnable r) {
        ecouteur = r;
    }

    static void arreterEcoute(Runnable r) {
        if (ecouteur == r) ecouteur = null;
    }

    static void change() {
        principal.post(() -> {
            Runnable r = ecouteur;
            if (r != null) r.run();
        });
    }

    static int[] volume(Context c) {
        SharedPreferences p = prefs(c);
        int[] v = new int[4];
        for (int i = 0; i < 4; i++) v[i] = p.getInt(CLES_VOLUME[i], VOLUME_DEFAUT[i]);
        return v;
    }

    static void setVolume(Context c, int[] v) {
        SharedPreferences.Editor e = prefs(c).edit();
        for (int i = 0; i < 4; i++) e.putInt(CLES_VOLUME[i], Math.max(VOLUME_MIN[i], Math.min(VOLUME_MAX[i], v[i])));
        e.apply();
    }

    static int dureeVolume(Context c) {
        return prefs(c).getInt(DUREE_VOLUME, DUREE_VOLUME_DEFAUT);
    }

    static void setDureeVolume(Context c, int ms) {
        int v = Math.round(Math.max(DUREE_VOLUME_MIN, Math.min(DUREE_VOLUME_MAX, ms)) / 50f) * 50;
        prefs(c).edit().putInt(DUREE_VOLUME, v).apply();
    }

    /** « 4 s », « 4,5 s », « 4,35 s ». */
    static String texteDuree(int ms) {
        return new java.math.BigDecimal(ms).movePointLeft(3).stripTrailingZeros().toPlainString().replace('.', ',')
                + " s";
    }

    static boolean animationsCoupeesParLaTv(Context c) {
        try {
            return Settings.Global.getFloat(c.getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f;
        } catch (RuntimeException e) {
            return false;
        }
    }

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
