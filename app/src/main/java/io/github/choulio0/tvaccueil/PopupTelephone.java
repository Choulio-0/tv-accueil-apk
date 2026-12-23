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
 * « Régler depuis un téléphone » : l'adresse de la page et le code à y taper. La page ({@link ServeurWeb}) ne
 * marche que tant que cette fenêtre est ouverte.
 */
final class PopupTelephone extends VuePopup {
    private static final float LARGEUR = 860, HAUTEUR = 540, MARGE = 44;

    private final TextPaint titre, texte, adresseP, codeP;
    private String adresse = "", code = "";

    PopupTelephone(Context c, Typeface normal, Typeface semiGras) {
        super(c);
        titre = texte(semiGras, 40, 255);
        texte = texte(normal, 26, 180);
        adresseP = texte(semiGras, 56, 255);
        codeP = texte(semiGras, 96, 255);
        codeP.setFontFeatureSettings("tnum");
        codeP.setLetterSpacing(0.2f);
    }

    private static TextPaint texte(Typeface police, float taille, int alpha) {
        TextPaint p = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        p.setTypeface(police);
        p.setTextSize(Echelle.px(taille));
        p.setColor(Color.argb(alpha, 255, 255, 255));
        p.setTextAlign(Paint.Align.CENTER);
        return p;
    }

    @Override
    protected void avantOuverture() {
        code = ServeurWeb.ouvrir();
        String ip = Reseau.adresseIp(getContext());
        adresse = ip.isEmpty() ? "Pas de Wi-Fi" : ip + ":" + Serveur.PORT;
    }

    @Override
    void fermer() {
        ServeurWeb.fermer();
        super.fermer();
    }

    @Override
    protected void onDetachedFromWindow() {
        ServeurWeb.fermer();
        super.onDetachedFromWindow();
    }

    @Override
    protected void placer(int largeur, int hauteur, RectF p) {
        float l = Echelle.px(LARGEUR), h = Echelle.px(HAUTEUR);
        p.set((largeur - l) / 2f, (hauteur - h) / 2f, (largeur + l) / 2f, (hauteur + h) / 2f);
    }

    @Override
    protected boolean dessinerContenu(Canvas c, float dt) {
        float y = panneau.top + Echelle.px(MARGE);
        y = ligne(c, "Depuis un téléphone", titre, y) + Echelle.px(32);
        y = ligne(c, "1. Même Wi-Fi que la TV. Dans Safari, tape :", texte, y) + Echelle.px(12);
        y = ligne(c, adresse, adresseP, y) + Echelle.px(28);
        y = ligne(c, "2. Puis ce code :", texte, y) + Echelle.px(12);
        y = ligne(c, code, codeP, y) + Echelle.px(28);
        ligne(c, "Laisse cette fenêtre ouverte · Retour pour fermer", texte, y);
        return false;
    }

    /** Écrit une ligne centrée à partir de « haut » ; renvoie le bas de la ligne. */
    private float ligne(Canvas c, String s, TextPaint p, float haut) {
        float base = haut - p.ascent();
        c.drawText(s, panneau.centerX(), base, p);
        return base + p.descent();
    }

    @Override
    boolean touche(KeyEvent e) {
        // OK ne doit pas passer au dock derrière.
        return Touches.estOk(e.getKeyCode());
    }
}
