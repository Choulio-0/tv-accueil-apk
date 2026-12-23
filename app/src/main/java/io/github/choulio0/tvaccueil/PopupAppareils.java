package io.github.choulio0.tvaccueil;

import android.content.Context;
import android.graphics.Typeface;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * « Appareils connectés » (Réglages de l'accueil) : les tablettes et téléphones qui ont tapé le code à 4 chiffres.
 * OK deux fois en retire un (perdu, vendu…) : il devra refaire le code. Google garde sa propre liste pour les
 * touches (croix, volume) : l'accueil ne peut pas la changer.
 */
final class PopupAppareils extends PopupListe {
    /** L'appareil dont le retrait attend un deuxième OK. */
    private String aRetirer;

    PopupAppareils(Context c, Typeface normal, Typeface semiGras) {
        super(c, normal, semiGras);
        largeurPanneau = 860;
    }

    @Override
    protected void preparer() {
        aRetirer = null;
    }

    @Override
    protected void remplir() {
        titre = "Appareils connectés";
        sousTitre = "Un appareil retiré doit refaire le code de la TV";
        SimpleDateFormat jour = new SimpleDateFormat("d MMMM yyyy", Locale.FRANCE);
        for (Appareils.Connu a : Appareils.liste(getContext())) {
            boolean confirmer = a.id.equals(aRetirer);
            lignes.add(new Ligne(a.nom, "Depuis le " + jour.format(new Date(a.depuis)),
                    confirmer ? "OK pour confirmer" : "Retirer", false, () -> {
                        if (confirmer) Appareils.oublier(getContext(), a.id);
                        aRetirer = confirmer ? null : a.id;
                        majContenu();
                    }));
        }
        if (lignes.isEmpty()) vide = "Aucun appareil connecté";
    }
}
