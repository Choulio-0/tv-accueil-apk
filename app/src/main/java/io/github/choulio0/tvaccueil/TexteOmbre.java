package io.github.choulio0.tvaccueil;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.RectF; // FETES
import android.graphics.Typeface;
import android.util.TypedValue;
import android.widget.TextView;

/** Un texte blanc avec ses deux ombres (large puis serrée), lisible même sur un fond très clair. */
final class TexteOmbre extends TextView {
    private final float taille;
    // FETES {
    /** L'heure porte un chapeau pendant les fêtes. */
    boolean coiffe;
    private final RectF place = new RectF();
    // FETES }

    TexteOmbre(Context c, Typeface police, float taille) {
        super(c);
        this.taille = taille;
        setTypeface(police);
        setTextSize(TypedValue.COMPLEX_UNIT_PX, Echelle.px(taille));
        setTextColor(Color.WHITE);
        setIncludeFontPadding(false);
        setSingleLine(true);
        setFocusable(false);
        // Déclarée à TextView pour qu'il laisse la place à l'ombre la plus large.
        setShadowLayer(Ombre.rayonLarge(taille), 0, Echelle.px(2), Color.argb(150, 0, 0, 0));
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        // Deuxième passage avec l'ombre serrée (on règle la peinture directement : pas de nouvel affichage).
        Ombre.serree(getPaint(), 1f);
        super.onDraw(c);
        Ombre.large(getPaint(), taille, 1f);
        // FETES {
        if (coiffe && Habillage.fete != Fete.AUCUNE) {
            // Sur le coin du dernier chiffre (un chiffre fait 0,73 de la taille en hauteur).
            float t = Echelle.px(taille), bas = getBaseline(), droite = getWidth() - 0.02f * t;
            place.set(droite - t, bas - 0.73f * t, droite, bas + 0.1f * t);
            Habillage.coifferADroite(c, place);
        }
        // FETES }
    }
}
