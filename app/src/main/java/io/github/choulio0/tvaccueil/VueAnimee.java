package io.github.choulio0.tvaccueil;

import android.content.Context;
import android.view.View;

/** Une vue animée image par image avec des ressorts (dock, rangée du haut, bibliothèque, popups…). */
abstract class VueAnimee extends View {
    /** L'heure (ns) de l'image précédente ; 0 = l'animation repart. */
    private long derniereImage;

    /** OK enfoncé : la tuile en focus s'enfonce un court instant puis revient (ressort, sans rebond). Dock, rangée du haut et bibliothèque. */
    final Ressort presse = new Ressort(0, 0.0005f);

    VueAnimee(Context c) {
        super(c);
    }

    /** Relance les images (la première compte pour 1/60 s). */
    final void lancer() {
        derniereImage = 0;
        postInvalidateOnAnimation();
    }

    /** Le temps (s) écoulé depuis l'image précédente : 1/60 s pour la première, 0,05 s au plus. */
    final float pas() {
        long maintenant = System.nanoTime();
        float dt = derniereImage == 0 ? 1f / 60f : Math.min(0.05f, (maintenant - derniereImage) / 1e9f);
        derniereImage = maintenant;
        return dt;
    }

    /** Plus d'image demandée : la prochaine repartira de zéro. */
    final void arreter() {
        derniereImage = 0;
    }

    // FETES {
    private final Runnable lumieres = this::invalidate;

    /** Pendant les fêtes, à la fin du dessin : redemande une image quand les lumières changent. */
    final void clignoter(boolean reduites) {
        removeCallbacks(lumieres);
        if (Habillage.fete != Fete.AUCUNE && !reduites) postDelayed(lumieres, Habillage.CLIGNOTE);
    }

    // FETES }
    void pulser() {
        // Repart de zéro : des appuis rapides ne l'enfoncent pas plus.
        presse.fixer(0);
        presse.vitesse = 9f;
        lancer();
    }

    /** L'échelle de l'élément en focus pendant l'appui (≈ 0,94 au plus creux). */
    final float echellePresse() {
        return 1f - 0.4f * Math.max(0f, presse.valeur);
    }
}
