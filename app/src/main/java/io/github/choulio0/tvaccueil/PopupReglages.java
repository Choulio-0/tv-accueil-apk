package io.github.choulio0.tvaccueil;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.text.TextPaint;
import android.view.KeyEvent;

/**
 * « Réglages de l'accueil » : affichage des applis en bas et taille de leurs icônes (‹ ›), animations réduites
 * (oui/non), voir l'écran de veille et l'intro, ajuster la barre de volume et combien de temps elle
 * reste affichée (‹ ›), régler depuis un téléphone, appareils connectés, mettre à jour l'accueil.
 * Et, tant qu'il reste une fête à venir, ses décorations (‹ ›). // FETES
 * Dessous, l'état de la barre de volume et de l'écran de veille de la TV (tous deux activés par tvac).
 */
final class PopupReglages extends VuePopup {
    interface Actions {
        /** Un autre affichage ou une autre taille est choisi : on le voit tout de suite derrière la fenêtre. */
        void affichageChange();

        void animationsChangees();

        // FETES {
        /** Les décorations des fêtes : coupées, remises, ou montrées pour essayer. */
        void fetesChangees();

        // FETES }
        void voirVeille();

        void voirIntro();

        void ajusterVolume();

        /** La durée de la barre a changé : la montrer (barre du service, sinon celle de l'accueil). */
        void dureeVolumeChangee();

        void telephone();

        void appareils();
    }

    private static final float LARGEUR = 860, MARGE = 44, LIGNE = 58, ECART = 8;

    private final TextPaint titre, ligne, valeur, petit;
    private final Paint fondLigne = Dessin.remplissage();
    private static final String[] NOMS = {"Affichage de l'accueil", "Taille des icônes", "Animations réduites",
            "Voir l'écran de veille", "Voir l'intro", "Ajuster la barre de volume", "La barre de volume reste",
            "Régler depuis un téléphone", "Appareils connectés", "Mettre à jour l'accueil",
            "Décorations des fêtes", // FETES
    };
    private static final int AFFICHAGE = 0, TAILLE = 1, DUREE = 6;
    private static final int FETES = 10; // FETES
    /** Le nombre de lignes. */
    private int lignes = NOMS.length;
    private final Ressort[] focusR = {new Ressort(1, 0.001f), new Ressort(0, 0.001f), new Ressort(0, 0.001f),
            new Ressort(0, 0.001f), new Ressort(0, 0.001f), new Ressort(0, 0.001f), new Ressort(0, 0.001f),
            new Ressort(0, 0.001f), new Ressort(0, 0.001f), new Ressort(0, 0.001f),
            new Ressort(0, 0.001f), // FETES
    };
    private final RectF r = new RectF();
    private int focus;
    private Actions actions;

    PopupReglages(Context c, Typeface normal, Typeface semiGras) {
        super(c);
        titre = texte(semiGras, 40);
        ligne = texte(semiGras, 26);
        valeur = texte(normal, 26);
        valeur.setTextAlign(Paint.Align.RIGHT);
        petit = texte(normal, 24);
        petit.setColor(Color.argb(150, 255, 255, 255));
    }

    private static TextPaint texte(Typeface police, float taille) {
        TextPaint p = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        p.setTypeface(police);
        p.setTextSize(Echelle.px(taille));
        p.setColor(Color.WHITE);
        return p;
    }

    void setActions(Actions a) {
        actions = a;
    }

    @Override
    protected void avantOuverture() {
        Maj.oublier();
        Maj.ecouteur = this::lancer;
        focus = 0;
        // La dernière ligne disparaît une fois les fêtes passées. // FETES
        lignes = Fete.finies(System.currentTimeMillis()) ? FETES : NOMS.length; // FETES
        for (int i = 0; i < focusR.length; i++) focusR[i].fixer(i == 0 ? 1 : 0);
    }

    @Override
    protected void placer(int largeur, int hauteur, RectF p) {
        float l = Echelle.px(LARGEUR);
        float h = Echelle.px(MARGE + 40 * 1.3f + 32 + lignes * LIGNE + (lignes - 1) * ECART + 36 + 2 * 24 * 1.6f + MARGE);
        p.set((largeur - l) / 2f, (hauteur - h) / 2f, (largeur + l) / 2f, (hauteur + h) / 2f);
    }

    private String texteAnimations() {
        Context c = getContext();
        if (Reglages.choixAnimationsReduites(c)) return "Oui";
        return Reglages.animationsCoupeesParLaTv(c) ? "Oui (réglage de la TV)" : "Non";
    }

    private boolean volumeActif() {
        return ServiceVolume.actif();
    }

    private boolean veilleTvActive() {
        return Reglages.veilleTvActive(getContext());
    }

    @Override
    protected boolean dessinerContenu(Canvas c, float dt) {
        boolean bouge = false;
        for (Ressort s : focusR) bouge |= s.avancer(dt, animationsReduites);
        float x = panneau.left + Echelle.px(MARGE), droite = panneau.right - Echelle.px(MARGE);
        float y = panneau.top + Echelle.px(MARGE);
        c.drawText("Réglages de l'accueil", x, y - titre.ascent(), titre);
        y += Echelle.px(40 * 1.3f + 32);

        String[] valeurs = {"‹  " + VueDock.AFFICHAGES[Reglages.affichage(getContext())] + "  ›",
                "‹  " + (Reglages.grandesIcones(getContext()) ? "Grandes" : "Normales") + "  ›",
                texteAnimations(), "", "", "",
                "‹  " + Reglages.texteDuree(Reglages.dureeVolume(getContext())) + "  ›", "", "",
                Maj.texte(getContext()),
                "‹  " + texteFetes() + "  ›", // FETES
        };
        for (int i = 0; i < lignes; i++) {
            float f = Math.max(0, Math.min(1, focusR[i].valeur));
            r.set(x, y, droite, y + Echelle.px(LIGNE));
            fondLigne.setColor(Color.argb(Math.round(Dessin.mix(0.10f, 1f, f) * 255), 255, 255, 255));
            c.drawRoundRect(r, Echelle.px(22), Echelle.px(22), fondLigne);
            int v = Math.round(Dessin.mix(255, 18, f));
            int couleur = Color.rgb(v, v, Math.round(Dessin.mix(255, 28, f)));
            ligne.setColor(couleur);
            valeur.setColor(couleur);
            float yt = r.centerY() - (ligne.ascent() + ligne.descent()) / 2f;
            c.drawText(NOMS[i], r.left + Echelle.px(28), yt, ligne);
            if (!valeurs[i].isEmpty()) c.drawText(valeurs[i], r.right - Echelle.px(28), yt, valeur);
            y += Echelle.px(LIGNE + ECART);
        }

        y += Echelle.px(36 - ECART);
        String volume = volumeActif() ? "Barre de volume : activée"
                : "Barre de volume : pas activée (commande tvac sur la tablette)";
        c.drawText(volume, x, y - petit.ascent(), petit);
        y += Echelle.px(24 * 1.6f);
        int minutes = Math.round(Reglages.delaiVeille(getContext()) / 60_000f);
        String veille = veilleTvActive() ? "Écran de veille de la TV : activé (après " + minutes + " min)"
                : "Écran de veille de la TV : pas activé (l'accueil le lance quand même)";
        c.drawText(veille, x, y - petit.ascent(), petit);
        return bouge;
    }

    private void changerAffichage(int sens) {
        int n = VueDock.AFFICHAGES.length;
        Reglages.setAffichage(getContext(), (Reglages.affichage(getContext()) + sens + n) % n);
        if (actions != null) actions.affichageChange();
        lancer();
    }

    private void changerTaille() {
        Reglages.setGrandesIcones(getContext(), !Reglages.grandesIcones(getContext()));
        if (actions != null) actions.affichageChange();
        lancer();
    }

    // FETES {
    private String texteFetes() {
        if (Fete.essai() != Fete.AUCUNE) return Fete.essai() == Fete.NOEL ? "Essai : Noël" : "Essai : Nouvel An";
        return Reglages.fetes(getContext()) ? "Automatiques" : "Jamais";
    }

    /** Dans l'ordre : automatiques, essai de Noël, essai du Nouvel An (minuit arrive 15 s après), jamais. */
    private void changerFetes(int sens) {
        Context c = getContext();
        int i = Fete.essai() != Fete.AUCUNE ? Fete.essai() : Reglages.fetes(c) ? 0 : 3;
        i = (i + sens + 4) % 4;
        Fete.essayer(i == 3 ? Fete.AUCUNE : i);
        if (i == 0 || i == 3) Reglages.setFetes(c, i == 0);
        if (actions != null) actions.fetesChangees();
        lancer();
    }

    // FETES }
    @Override
    boolean touche(KeyEvent e) {
        int code = e.getKeyCode();
        boolean appui = e.getAction() == KeyEvent.ACTION_DOWN;
        if (code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN) {
            if (appui) {
                int n = focus + (code == KeyEvent.KEYCODE_DPAD_UP ? -1 : 1);
                if (n >= 0 && n < lignes) {
                    focusR[focus].cible = 0;
                    focus = n;
                    focusR[focus].cible = 1;
                    lancer();
                }
            }
            return true;
        }
        if (code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT) {
            if (appui && focus == AFFICHAGE) changerAffichage(code == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1);
            if (appui && focus == FETES) changerFetes(code == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1); // FETES
            if (appui && focus == TAILLE && e.getRepeatCount() == 0) changerTaille();
            // Durée de la barre : ‹ › par 50 ms (250 ms quand on garde la touche enfoncée).
            if (appui && focus == DUREE) {
                int pas = e.getRepeatCount() > 4 ? 250 : 50;
                Context c = getContext();
                Reglages.setDureeVolume(c, Reglages.dureeVolume(c) + (code == KeyEvent.KEYCODE_DPAD_LEFT ? -pas : pas));
                Reglages.change();
                if (actions != null) actions.dureeVolumeChangee();
                lancer();
            }
            return true;
        }
        if (Touches.estOk(code)) {
            if (appui && e.getRepeatCount() == 0 && actions != null) {
                if (focus == AFFICHAGE) {
                    changerAffichage(1);
                } else if (focus == TAILLE) {
                    changerTaille();
                // FETES {
                } else if (focus == FETES) {
                    changerFetes(1);
                // FETES }
                } else if (focus == 2) {
                    Reglages.setAnimationsReduites(getContext(), !Reglages.choixAnimationsReduites(getContext()));
                    actions.animationsChangees();
                    lancer();
                } else if (focus == 3) {
                    actions.voirVeille();
                } else if (focus == 4) {
                    actions.voirIntro();
                } else if (focus == 5) {
                    actions.ajusterVolume();
                } else if (focus == 7) {
                    actions.telephone();
                } else if (focus == 8) {
                    actions.appareils();
                } else if (focus == 9) {
                    Maj.lancer(getContext());
                }
            }
            return true;
        }
        return false;
    }
}
