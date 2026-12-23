package io.github.choulio0.tvaccueil;

import java.util.Collection;
import java.util.Set;
import java.util.TreeSet;

/** Les boutons retirés de la rangée du haut (vrai = retiré), dans l'ordre des constantes de VueHaut. */
final class BoutonsHaut {
    /** Noms gardés dans les réglages : ils ne changent pas si l'ordre des boutons change. */
    private static final String[] CLES = {"profil", "fond", "liens", "sources", "meteo", "store", "parametres",
            "distance", "casque", "wifi"};

    private BoutonsHaut() {
    }

    /** Paramètres reste toujours là : sans aucun bouton, on ne pourrait plus remettre les autres. */
    static boolean[] lire(Collection<String> cles) {
        boolean[] retires = new boolean[CLES.length];
        for (int i = 0; i < CLES.length; i++) retires[i] = i != VueHaut.REGLAGES && cles.contains(CLES[i]);
        return retires;
    }

    static Set<String> cles(boolean[] retires) {
        Set<String> s = new TreeSet<>();
        for (int i = 0; i < CLES.length; i++) if (retires[i]) s.add(CLES[i]);
        return s;
    }

    /** Le premier bouton visible après i dans ce sens (-1 : gauche, 1 : droite), ou -1 au bout de la rangée. */
    static int suivant(boolean[] retires, int i, int sens) {
        for (i += sens; i >= 0 && i < retires.length; i += sens) if (!retires[i]) return i;
        return -1;
    }

    /** Combien de boutons visibles à droite de i. */
    static int aDroite(boolean[] retires, int i) {
        int n = 0;
        while ((i = suivant(retires, i, 1)) >= 0) n++;
        return n;
    }
}
