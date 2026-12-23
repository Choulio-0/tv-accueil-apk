package io.github.choulio0.tvaccueil;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.text.TextPaint;
import android.view.KeyEvent;

/**
 * Le menu quand on reste appuyé sur OK sur une appli : il apparaît au-dessus de la tuile (et en sort), ou dessous
 * pour un bouton de la rangée du haut.
 * Haut/bas pour choisir, OK pour valider, Retour pour fermer.
 */
final class MenuAppli extends VuePopup {
    interface Choix {
        void choisi(int index);
    }

    private static final float LARGEUR = 460, MARGE = 18, LIGNE = 72, ECART = 8, MARGE_COTE = 96;

    private final TextPaint texte;
    private final Paint fondLigne = Dessin.remplissage();
    private final RectF r = new RectF();
    private String[] options = new String[0];
    private Ressort[] focusR = new Ressort[0];
    private int focus;
    private boolean appuiVu;
    private final Rect ancre = new Rect();
    private float ecartAuDessus;
    private Choix choix;

    MenuAppli(Context c, Typeface semiGras) {
        super(c);
        texte = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        texte.setTypeface(semiGras);
        texte.setTextSize(Echelle.px(26));
        texte.setColor(Color.WHITE);
    }

    /** À appeler avant ouvrir() : les choix, et la tuile au-dessus de laquelle le menu apparaît. */
    void preparer(String[] options, Rect tuile, float ecartAuDessus, Choix choix) {
        this.options = options;
        this.choix = choix;
        this.ecartAuDessus = ecartAuDessus;
        ancre.set(tuile);
        focusR = new Ressort[options.length];
        for (int i = 0; i < options.length; i++) focusR[i] = new Ressort(i == 0 ? 1 : 0, 0.001f);
        focus = 0;
    }

    @Override
    protected void avantOuverture() {
        // L'appui long qui a ouvert le menu se relâche ici : il ne doit rien choisir.
        appuiVu = false;
    }

    @Override
    protected void placer(int largeur, int hauteur, RectF p) {
        float l = Echelle.px(LARGEUR);
        float h = Echelle.px(2 * MARGE + options.length * LIGNE + Math.max(0, options.length - 1) * ECART);
        float x = ancre.exactCenterX() - l / 2f;
        x = Math.max(Echelle.px(MARGE_COTE), Math.min(x, largeur - Echelle.px(MARGE_COTE) - l));
        float bas = ancre.top - ecartAuDessus;
        // Tout en haut de l'écran (rangée du haut), il n'y a pas de place au-dessus : le menu va dessous.
        float haut = bas <= Echelle.px(54) ? ancre.bottom + ecartAuDessus : Math.max(Echelle.px(54), bas - h);
        p.set(x, haut, x + l, haut + h);
    }

    @Override
    protected boolean dessinerContenu(Canvas c, float dt) {
        boolean bouge = false;
        for (Ressort s : focusR) bouge |= s.avancer(dt, animationsReduites);
        float y = panneau.top + Echelle.px(MARGE);
        for (int i = 0; i < options.length; i++) {
            r.set(panneau.left + Echelle.px(MARGE), y, panneau.right - Echelle.px(MARGE), y + Echelle.px(LIGNE));
            pilule(c, r, options[i], Math.max(0, Math.min(1, focusR[i].valeur)), fondLigne, texte);
            y += Echelle.px(LIGNE + ECART);
        }
        return bouge;
    }

    @Override
    boolean touche(KeyEvent e) {
        int code = e.getKeyCode();
        boolean appui = e.getAction() == KeyEvent.ACTION_DOWN;
        if (code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN) {
            if (appui) {
                int n = focus + (code == KeyEvent.KEYCODE_DPAD_UP ? -1 : 1);
                if (n >= 0 && n < options.length) {
                    focusR[focus].cible = 0;
                    focus = n;
                    focusR[focus].cible = 1;
                    lancer();
                }
            }
            return true;
        }
        if (code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT) return true;
        if (Touches.estOk(code)) {
            if (appui && e.getRepeatCount() == 0) {
                appuiVu = true;
            } else if (e.getAction() == KeyEvent.ACTION_UP && appuiVu && !e.isCanceled()) {
                appuiVu = false;
                int i = focus;
                fermer();
                if (choix != null) choix.choisi(i);
            }
            return true;
        }
        return false;
    }
}
