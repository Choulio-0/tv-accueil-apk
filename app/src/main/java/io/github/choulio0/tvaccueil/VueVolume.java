package io.github.choulio0.tvaccueil;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.text.TextPaint;

/**
 * La barre de volume : verticale, 96×440 px, à droite de l'écran, le chiffre au-dessus.
 * Opaque, elle apparaît d'un coup (pour couvrir celle de la TV) et s'efface en fondu 4 s après le dernier
 * changement.
 * Sa taille et sa place se règlent dans « Réglages de l'accueil » (Reglages.volume), par exemple pour la poser
 * sur la barre de la TV. La fenêtre du service fait juste largeurFenetre() × hauteurFenetre().
 */
final class VueVolume extends VueAnimee implements Volume.Affichage {
    static final float CHIFFRE = 44, ECART = 18, MARGE = 28;

    private final Ressort apparition = new Ressort(0, 0.002f);
    private final Ressort niveau = new Ressort(0, 0.001f);
    private final Paint fond = Dessin.remplissage();
    private final Paint bord = Dessin.trait();
    private final Paint remplissage = Dessin.remplissage();
    private final TextPaint chiffre;
    private final RectF r = new RectF();
    private final Path forme = new Path();
    private int pourcent;
    private boolean muet;
    private boolean visible;
    private boolean fige;
    private int largeurBarre = Reglages.VOLUME_DEFAUT[0], hauteurBarre = Reglages.VOLUME_DEFAUT[1];
    boolean animationsReduites;
    private Runnable cachee;

    private final Runnable cacher = () -> {
        visible = false;
        apparition.cible = 0;
        lancer();
    };

    VueVolume(Context c, Typeface semiGras) {
        super(c);
        chiffre = Dessin.texte(semiGras, CHIFFRE);
        chiffre.setTextAlign(Paint.Align.CENTER);
        chiffre.setFontFeatureSettings("tnum");
        // Opaque : la barre de la TV ne se voit pas à travers.
        fond.setColor(Color.rgb(18, 20, 28));
        setFocusable(false);
        setVisibility(GONE);
    }

    /** Taille de la barre, en px pour un écran 1920×1080. */
    void setTaille(int largeur, int hauteur) {
        largeurBarre = largeur;
        hauteurBarre = hauteur;
        invalidate();
    }

    int largeurFenetre() {
        return Echelle.ipx(largeurBarre + 2 * MARGE);
    }

    int hauteurFenetre() {
        return Echelle.ipx(CHIFFRE * 1.3f + ECART + hauteurBarre + 2 * MARGE);
    }

    /** Figée : elle reste affichée (pendant le réglage de sa place). */
    void setFige(boolean f) {
        fige = f;
        removeCallbacks(cacher);
        if (!f && visible) postDelayed(cacher, Math.min(1500, Reglages.dureeVolume(getContext())));
    }

    /** Appelé quand la barre a fini de disparaître. */
    void setCachee(Runnable r) {
        cachee = r;
    }

    @Override
    public void montrer(int pourcent, boolean muet) {
        boolean dejaLa = visible && apparition.valeur > 0.5f;
        this.pourcent = Math.max(0, Math.min(100, pourcent));
        this.muet = muet;
        // FETES {
        // Par-dessus une autre appli, l'accueil n'est pas là pour suivre la date.
        Habillage.fete = Fete.active(getContext());
        // FETES }
        if (dejaLa) niveau.cible = this.pourcent / 100f;
        else niveau.fixer(this.pourcent / 100f);
        visible = true;
        setVisibility(VISIBLE);
        // D'un coup, sans animation : elle doit couvrir tout de suite la barre de la TV.
        apparition.fixer(1);
        removeCallbacks(cacher);
        if (!fige) postDelayed(cacher, Reglages.dureeVolume(getContext()));
        lancer();
    }

    @Override
    protected void onDraw(Canvas c) {
        float dt = pas();
        // Le fondu reste animé même en animations réduites ; seul le glissement disparaît.
        boolean bouge = apparition.avancer(dt, false);
        bouge |= niveau.avancer(dt, animationsReduites);
        float t = Math.max(0, Math.min(1, apparition.valeur));
        if (!visible && t <= 0.002f) {
            setVisibility(GONE);
            arreter();
            if (cachee != null) cachee.run();
            return;
        }

        float x = Echelle.px(MARGE);
        float yChiffre = Echelle.px(MARGE) - chiffre.ascent();
        float haut = Echelle.px(MARGE + CHIFFRE * 1.3f + ECART);
        float l = Echelle.px(largeurBarre), h = Echelle.px(hauteurBarre);
        int a = Math.round(255 * t);

        // Le chiffre au-dessus, avec ses deux ombres.
        String texte = muet ? "Muet" : String.valueOf(pourcent);
        chiffre.setAlpha(a);
        Ombre.large(chiffre, CHIFFRE, t);
        c.drawText(texte, x + l / 2f, yChiffre, chiffre);
        Ombre.serree(chiffre, t);
        c.drawText(texte, x + l / 2f, yChiffre, chiffre);

        // La barre : panneau des popups, remplissage blanc depuis le bas (gris quand c'est muet).
        r.set(x, haut, x + l, haut + h);
        fond.setAlpha(a);
        c.drawRoundRect(r, l / 2f, l / 2f, fond);
        bord.setStrokeWidth(Echelle.px(1.5f));
        bord.setColor(Color.argb(Math.round(0.14f * a), 255, 255, 255));
        c.drawRoundRect(r, l / 2f, l / 2f, bord);

        float m = Echelle.px(10);
        r.inset(m, m);
        float rayon = r.width() / 2f;
        float n = Math.max(0, Math.min(1, niveau.valeur));
        if (n > 0.001f) {
            forme.reset();
            forme.addRoundRect(r, rayon, rayon, Path.Direction.CW);
            int sauve = c.save();
            c.clipPath(forme);
            remplissage.setColor(muet ? Color.argb(Math.round(0.35f * a), 255, 255, 255) : Color.argb(a, 255, 255, 255));
            float hauteurRemplie = Math.max(r.width(), r.height() * n);
            c.drawRoundRect(r.left, r.bottom - hauteurRemplie, r.right, r.bottom, rayon, rayon, remplissage);
            c.restoreToCount(sauve);
        }
        // FETES {
        r.set(x, haut, x + l, haut + h);
        Habillage.panneau(c, r, l / 2f, t, false);
        // FETES }

        if (bouge) postInvalidateOnAnimation();
        else arreter();
    }
}
