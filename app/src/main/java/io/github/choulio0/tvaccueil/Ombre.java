package io.github.choulio0.tvaccueil;

import android.graphics.Bitmap;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;

/**
 * Lisibilité sur n'importe quel fond, sans dégradé, sans zone sombre et sans contour : deux ombres sous chaque
 * texte et chaque icône blanche. Une serrée (0 1px 4px, noir à 45 %, celle du cahier des charges) et une large,
 * douce, qui détache le blanc même sur un fond très clair.
 */
final class Ombre {
    private Ombre() {
    }

    /** L'ombre serrée. */
    static void serree(Paint p, float opacite) {
        p.setShadowLayer(Echelle.px(4), 0, Echelle.px(1), Color.argb(Math.round(115 * opacite), 0, 0, 0));
    }

    /** L'ombre large et douce ; son rayon suit la taille du texte ou de l'icône. */
    static void large(Paint p, float taille, float opacite) {
        p.setShadowLayer(rayonLarge(taille), 0, Echelle.px(2), Color.argb(Math.round(150 * opacite), 0, 0, 0));
    }

    static float rayonLarge(float taille) {
        return Echelle.px(Math.max(10f, Math.min(22f, taille * 0.16f)));
    }

    /** Une icône déjà dessinée, avec ses deux ombres, et la marge ajoutée autour pour les loger. */
    static final class Cuite {
        final Bitmap image;
        final int marge;

        Cuite(Bitmap image, int marge) {
            this.image = image;
            this.marge = marge;
        }

        /** Dessine l'icône pour que sa partie utile occupe le carré (x, y, côté). */
        void dessiner(Canvas c, float x, float y, Paint p) {
            c.drawBitmap(image, x - marge, y - marge, p);
        }
    }

    interface Dessin {
        void dessiner(Canvas c, int cote);
    }

    /**
     * Dessine une fois pour toutes une icône blanche avec ses ombres (flou calculé hors de la puce graphique,
     * où il est sûr), pour qu'à l'écran on n'ait plus qu'à poser une image.
     */
    static Cuite cuire(int cote, float tailleDessin, Dessin dessin) {
        float large = rayonLarge(tailleDessin);
        int marge = Math.round(large * 1.6f + Echelle.px(3));
        Bitmap icone = Bitmap.createBitmap(Math.max(1, cote), Math.max(1, cote), Bitmap.Config.ARGB_8888);
        dessin.dessiner(new Canvas(icone), cote);
        Bitmap alpha = icone.extractAlpha();

        Bitmap sortie = Bitmap.createBitmap(cote + 2 * marge, cote + 2 * marge, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(sortie);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        p.setColor(Color.argb(150, 0, 0, 0));
        p.setMaskFilter(new BlurMaskFilter(large, BlurMaskFilter.Blur.NORMAL));
        c.drawBitmap(alpha, marge, marge + Echelle.px(2), p);
        p.setColor(Color.argb(115, 0, 0, 0));
        p.setMaskFilter(new BlurMaskFilter(Echelle.px(4), BlurMaskFilter.Blur.NORMAL));
        c.drawBitmap(alpha, marge, marge + Echelle.px(1), p);
        c.drawBitmap(icone, marge, marge, null);
        alpha.recycle();
        icone.recycle();
        return new Cuite(sortie, marge);
    }
}
