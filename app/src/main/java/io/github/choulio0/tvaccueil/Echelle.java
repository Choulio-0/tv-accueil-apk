package io.github.choulio0.tvaccueil;

/**
 * Toutes les mesures du cahier des charges sont en pixels pour un écran 1920×1080.
 * On les multiplie par ce facteur pour qu'elles restent justes quelle que soit la densité déclarée par la TV.
 */
final class Echelle {
    static float f = 1f;

    private Echelle() {
    }

    /** Pour ce qui démarre sans l'accueil (service du volume, écran de veille). */
    static void initialiser(android.content.Context c) {
        android.util.DisplayMetrics m = c.getResources().getDisplayMetrics();
        int max = Math.max(m.widthPixels, m.heightPixels);
        if (max > 0) f = max / 1920f;
    }

    static float px(float mesure) {
        return mesure * f;
    }

    static int ipx(float mesure) {
        return Math.round(mesure * f);
    }
}
