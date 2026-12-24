package io.github.choulio0.tvaccueil;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.text.TextPaint;

/** Ce que le dock et la bibliothèque dessinent de la même façon : tuiles, icône grille, texte avec ombre. */
final class Dessin {
    /** L'icône de la tuile « Réglages de l'accueil » (donnée par l'accueil au démarrage). */
    static Drawable engrenage;

    private Dessin() {
    }

    static float mix(float a, float b, float t) {
        return a + (b - a) * t;
    }

    /**
     * Sur un anneau de longueur tour, la place de s la plus proche du milieu (0) : entre -tour/2 et +tour/2,
     * décalé de decal.
     */
    static float surAnneau(float s, float tour, float decal) {
        float debut = decal - tour / 2f;
        float reste = (s - debut) % tour;
        return debut + (reste < 0 ? reste + tour : reste);
    }

    /** Ombre du texte : 0 1px 4px, noir à 45 %. */
    static void ombreTexte(Paint p) {
        Ombre.serree(p, 1f);
    }

    static TextPaint texte(Typeface police, float taille) {
        TextPaint p = new TextPaint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        p.setTypeface(police);
        p.setTextSize(Echelle.px(taille));
        p.setColor(Color.WHITE);
        ombreTexte(p);
        return p;
    }

    /**
     * Une tuile. t va de 0 (normale) à 1 (en focus) : le fond devient plus opaque, le bord passe de 1,5 px
     * blanc à 14 % à 4 px blanc, et une ombre douce apparaît.
     */
    static void tuile(Canvas c, Appli a, RectF r, float rayon, float t,
                      Paint fond, Paint bord, Paint ombre, Paint grille) {
        if (t > 0.01f) {
            // Le dessous de l'ombre est couvert par la tuile ; sa couleur suit l'opacité du fond en focus.
            ombre.setColor(Color.argb(Math.round(200 * t), 10, 12, 18));
            ombre.setShadowLayer(Echelle.px(36) * t + 0.01f, 0, Echelle.px(14) * t,
                    Color.argb(Math.round(110 * t), 0, 0, 0));
            c.drawRoundRect(r, rayon, rayon, ombre);
        }
        fond.setColor(Color.argb(Math.round(mix(0.62f, 0.90f, t) * 255), 16, 18, 26));
        c.drawRoundRect(r, rayon, rayon, fond);

        if (a.toutes) {
            dessinerGrille(c, r, grille);
        } else if (a.reglages) {
            Drawable d = engrenage;
            if (d != null) {
                float cote = r.width() * 0.46f;
                d.setBounds(Math.round(r.centerX() - cote / 2f), Math.round(r.centerY() - cote / 2f),
                        Math.round(r.centerX() + cote / 2f), Math.round(r.centerY() + cote / 2f));
                d.setAlpha(235);
                d.draw(c);
            }
        } else {
            Paint p = a.peinture();
            if (p != null) {
                if (a.pleine) {
                    a.placer(r.left, r.top, r.width());
                    c.drawRoundRect(r, rayon, rayon, p);
                } else {
                    a.placer(r.left, r.top, r.width());
                    c.drawRect(r, p);
                }
            }
        }

        float epaisseur = mix(Echelle.px(1.5f), Echelle.px(4), t);
        bord.setStrokeWidth(epaisseur);
        bord.setColor(Color.argb(Math.round(mix(0.14f, 1f, t) * 255), 255, 255, 255));
        float d = epaisseur / 2f;
        c.drawRoundRect(r.left + d, r.top + d, r.right - d, r.bottom - d, rayon - d, rayon - d, bord);
        Habillage.tuile(c, r, rayon, t, a.nom.hashCode()); // FETES
    }

    /** L'icône « Toutes les applis » : une grille de 3×3 petits carrés arrondis. */
    static void dessinerGrille(Canvas c, RectF r, Paint p) {
        float cote = r.width() * 0.13f;
        float ecart = r.width() * 0.065f;
        float total = cote * 3 + ecart * 2;
        float x0 = r.centerX() - total / 2f, y0 = r.centerY() - total / 2f;
        float ray = cote * 0.3f;
        // FETES {
        boolean fete = Habillage.fete != Fete.AUCUNE;
        if (fete) ray = cote * 0.5f;
        int blanc = p.getColor();
        // FETES }
        for (int l = 0; l < 3; l++) {
            for (int k = 0; k < 3; k++) {
                float x = x0 + k * (cote + ecart), y = y0 + l * (cote + ecart);
                if (fete) p.setColor(Habillage.carre(l * 3 + k)); // FETES
                c.drawRoundRect(x, y, x + cote, y + cote, ray, ray, p);
            }
        }
        p.setColor(blanc); // FETES
    }

    static Paint remplissage() {
        return new Paint(Paint.ANTI_ALIAS_FLAG);
    }

    static Paint trait() {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.STROKE);
        return p;
    }

    static Paint peintureGrille() {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(Color.argb(235, 255, 255, 255));
        return p;
    }
}
