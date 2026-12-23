package io.github.choulio0.tvaccueil;

/**
 * Un ressort sans rebond (amortissement critique), d'environ 0,3 s. On peut changer la cible à tout moment :
 * la vitesse en cours est gardée, donc l'animation s'interrompt sans à-coup quand on appuie vite.
 * Calcul exact (pas d'approximation), donc stable quelle que soit la durée d'une image.
 */
final class Ressort {
    /** Pulsation : 21 rad/s donne un mouvement posé en ~0,3 s. */
    private static final float OMEGA = 21f;

    float valeur;
    float vitesse;
    float cible;
    private final float seuil;

    Ressort(float depart, float seuil) {
        this.valeur = depart;
        this.cible = depart;
        this.seuil = seuil;
    }

    /** Place le ressort directement sur sa cible, sans animation. */
    void fixer(float v) {
        valeur = v;
        cible = v;
        vitesse = 0;
    }

    boolean auRepos() {
        return vitesse == 0 && valeur == cible;
    }

    /** Avance de dt secondes. Renvoie vrai si le ressort bouge encore. */
    boolean avancer(float dt, boolean animationsReduites) {
        if (auRepos()) return false;
        if (animationsReduites) {
            fixer(cible);
            return false;
        }
        float c1 = valeur - cible;
        float c2 = vitesse + OMEGA * c1;
        float e = (float) Math.exp(-OMEGA * dt);
        valeur = cible + (c1 + c2 * dt) * e;
        vitesse = (c2 - OMEGA * (c1 + c2 * dt)) * e;
        if (Math.abs(valeur - cible) < seuil && Math.abs(vitesse) < seuil * 10f) {
            fixer(cible);
            return false;
        }
        return true;
    }
}
