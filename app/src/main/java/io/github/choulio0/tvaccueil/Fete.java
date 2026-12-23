package io.github.choulio0.tvaccueil;

import android.content.Context;

import java.util.Calendar;

/**
 * Les fêtes : quand l'accueil s'habille (Noël les 24 et 25 décembre, Nouvel An du 31 décembre 6 h au 1er janvier
 * midi), les vœux et le compte à rebours. Une seule année, choisie par ANNEE ; après, tout redevient normal.
 * Le dessin est dans Habillage (tuiles) et VueFete (neige, traîneau, feux d'artifice).
 */
final class Fete {
    static final int AUCUNE = 0, NOEL = 1, NOUVEL_AN = 2;
    /** L'année du mois de décembre des fêtes. */
    static final int ANNEE = 2026;
    /** Combien de temps « Bonne année » reste au milieu de l'écran après minuit. */
    static final long BONNE_ANNEE = 20_000;
    /** En essai, minuit arrive au bout de ce temps : de quoi fermer les réglages et voir le compte à rebours. */
    static final long MINUIT_ESSAI = 15_000;

    /** « Essai » des Réglages de l'accueil : jamais enregistré, oublié dès qu'on quitte l'accueil. */
    private static int essai;
    private static long minuitEssai;

    private Fete() {
    }

    private static long le(int annee, int mois, int jour, int heure) {
        Calendar c = Calendar.getInstance();
        c.clear();
        c.set(annee, mois, jour, heure, 0, 0);
        return c.getTimeInMillis();
    }

    static int auCalendrier(long t) {
        if (t >= le(ANNEE, Calendar.DECEMBER, 24, 0) && t < le(ANNEE, Calendar.DECEMBER, 26, 0)) return NOEL;
        return t >= le(ANNEE, Calendar.DECEMBER, 31, 6) && !finies(t) ? NOUVEL_AN : AUCUNE;
    }

    /** Vrai quand il n'y a plus de fête à venir : le réglage disparaît. */
    static boolean finies(long t) {
        return t >= le(ANNEE + 1, Calendar.JANUARY, 1, 12);
    }

    static int active(Context c) {
        if (essai != AUCUNE) return essai;
        return Reglages.fetes(c) ? auCalendrier(System.currentTimeMillis()) : AUCUNE;
    }

    static int essai() {
        return essai;
    }

    static void essayer(int fete) {
        essai = fete;
        minuitEssai = System.currentTimeMillis() + MINUIT_ESSAI;
    }

    /** Le temps (ms) avant la nouvelle année ; négatif après minuit. */
    static long avantMinuit(long t) {
        return (essai == NOUVEL_AN ? minuitEssai : le(ANNEE + 1, Calendar.JANUARY, 1, 0)) - t;
    }

    /** Ce qui remplace « Bonjour » : « Joyeux Noël », « Bon réveillon », « Bonne année 2027 ». */
    static String voeu(int fete, long t) {
        if (fete == NOEL) {
            boolean le24 = t >= le(ANNEE, Calendar.DECEMBER, 24, 0) && t < le(ANNEE, Calendar.DECEMBER, 25, 0);
            return le24 ? "Bon réveillon" : "Joyeux Noël";
        }
        return avantMinuit(t) > 0 ? "Bon réveillon" : "Bonne année " + (ANNEE + 1);
    }

    /** À la suite de la date, le 31 : «   ·  2027 dans 5 h 12 ». Vide sinon. */
    static String attente(int fete, long t) {
        long minutes = fete == NOUVEL_AN ? (avantMinuit(t) + 59_999) / 60_000 : 0;
        if (minutes <= 0) return "";
        String s = "  ·  " + (ANNEE + 1) + " dans ";
        if (minutes < 60) return s + minutes + " min";
        return s + minutes / 60 + " h" + (minutes % 60 == 0 ? "" : String.format(" %02d", minutes % 60));
    }
}
