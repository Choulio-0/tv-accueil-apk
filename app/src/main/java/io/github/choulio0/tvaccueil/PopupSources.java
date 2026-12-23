package io.github.choulio0.tvaccueil;

import android.content.Context;
import android.graphics.Typeface;

/**
 * Popup Sources : les entrées HDMI (et AV…) de la TV (voir Sources). Branché ou rien de branché
 * (les entrées vides sont grisées). OK passe sur l'entrée ; « Toutes les sources » ouvre le choix de la TV.
 * Pas de ligne TV (antenne). Ce que l'ancien lanceur faisait dans son module Sources.
 */
final class PopupSources extends PopupListe {
    interface Actions {
        void ouvrirEntree(String id);

        void toutesLesSources();
    }

    private Actions actions;

    PopupSources(Context c, Typeface normal, Typeface semiGras) {
        super(c, normal, semiGras);
        largeurPanneau = 680;
    }

    void setActions(Actions a) {
        actions = a;
    }

    @Override
    protected void remplir() {
        titre = "Sources";
        for (Sources.Entree e : Sources.lister(getContext())) {
            String id = e.id;
            lignes.add(new Ligne(e.titre(), e.detail(), "", !e.branche, () -> {
                if (actions != null) actions.ouvrirEntree(id);
            }));
        }
        if (lignes.isEmpty()) vide = "Aucune entrée trouvée sur cette TV";

        ajouterBouton("Toutes les sources", () -> {
            if (actions != null) actions.toutesLesSources();
        });
    }
}
