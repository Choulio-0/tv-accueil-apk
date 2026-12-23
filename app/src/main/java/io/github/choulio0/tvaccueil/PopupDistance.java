package io.github.choulio0.tvaccueil;

import android.content.Context;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;

/**
 * Popup Accès à distance : le débogage par le réseau (ADB) est-il actif, et l'adresse à taper dans Termux.
 * Boutons « Ouvrir Remote Access » et « Options pour les développeurs ». Pas d'interrupteur : couper l'accès par
 * erreur empêcherait tvac d'installer quoi que ce soit.
 */
final class PopupDistance extends PopupListe {
    interface Actions {
        void ouvrirRemoteAccess();

        void optionsDeveloppeurs();
    }

    private final Handler principal = new Handler(Looper.getMainLooper());
    private Actions actions;
    private Etat.Adb adb;
    private String ip = "";
    private int lecture;

    PopupDistance(Context c, Typeface normal, Typeface semiGras) {
        super(c, normal, semiGras);
        largeurPanneau = 760;
        colonnesInfos = 1;
    }

    void setActions(Actions a) {
        actions = a;
    }

    @Override
    protected void preparer() {
        adb = null;
        ip = Reseau.adresseIp(getContext());
        // Les propriétés système se lisent hors du fil de l'écran.
        final int g = ++lecture;
        final Context app = getContext().getApplicationContext();
        new Thread(() -> {
            Etat.Adb lu = Etat.lireAdb(app);
            principal.post(() -> {
                if (g != lecture || !estOuverte()) return;
                adb = lu;
                majContenu();
            });
        }, "popup-adb").start();
    }

    @Override
    protected void liberer() {
        lecture++;
    }

    @Override
    protected void remplir() {
        surTitre = "Accès à distance";
        if (adb == null) {
            titre = "…";
        } else if (!adb.allume) {
            titre = "Coupé";
            sousTitre = "Pour le rallumer : Options pour les développeurs, Débogage";
        } else if (!adb.parLeReseau()) {
            titre = "Par câble USB seulement";
            sousTitre = "Pas d'accès par le réseau : tvac ne peut pas joindre la TV";
        } else {
            titre = "Actif";
            sousTitre = adb.port > 0 ? "Débogage par le réseau, port " + adb.port : "Débogage sans fil";
            if (ip.isEmpty()) {
                infos.add(new Info("Adresse de la TV", "Pas de réseau"));
            } else if (adb.port > 0) {
                infos.add(new Info("Dans Termux", "adb connect " + ip + ":" + adb.port));
            } else {
                infos.add(new Info("Adresse de la TV", ip + " (port affiché dans Débogage sans fil)"));
            }
        }
        ajouterBouton("Ouvrir Remote Access", () -> {
            if (actions != null) actions.ouvrirRemoteAccess();
        });
        ajouterBouton("Options pour les développeurs", () -> {
            if (actions != null) actions.optionsDeveloppeurs();
        });
    }
}
