package io.github.choulio0.tvaccueil;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.KeyEvent;

/**
 * Base des popups : léger voile sombre derrière (8,10,16 à 40 %), panneau rgba(18,20,28) à 95 % aux coins de
 * 32 px. Le panneau sort du bouton qui l'a ouvert et y retourne en se refermant (simple fondu en animations
 * réduites).
 */
abstract class VuePopup extends VueAnimee {
    interface Fermeture {
        void fermee(VuePopup p);
    }

    private final Ressort ouverture = new Ressort(0, 0.002f);
    private boolean ouverte;
    private float origineX, origineY;
    protected final RectF panneau = new RectF();
    private final Paint voile = Dessin.remplissage();
    private final Paint fond = Dessin.remplissage();
    boolean animationsReduites;
    private Fermeture fermeture;

    VuePopup(Context c) {
        super(c);
        setFocusable(false);
        setVisibility(GONE);
        voile.setColor(Color.argb(Math.round(0.40f * 255), 8, 10, 16));
        fond.setColor(Color.argb(Math.round(0.95f * 255), 18, 20, 28));
    }

    void setFermeture(Fermeture f) {
        fermeture = f;
    }

    boolean estOuverte() {
        return ouverte;
    }

    /** Ouvre depuis le point (x, y) : le centre du bouton. */
    void ouvrir(float x, float y) {
        origineX = x;
        origineY = y;
        ouverte = true;
        setVisibility(VISIBLE);
        avantOuverture();
        ouverture.cible = 1;
        lancer();
    }

    void fermer() {
        if (!ouverte) return;
        ouverte = false;
        ouverture.cible = 0;
        lancer();
    }

    /** Prépare le contenu juste avant l'ouverture. */
    protected void avantOuverture() {
    }

    /** Le contenu a fini de disparaître. */
    protected void apresFermeture() {
    }

    /** Place le panneau (en pixels de la vue). */
    protected abstract void placer(int largeur, int hauteur, RectF p);

    /** Dessine le contenu dans le panneau. Renvoie vrai si une animation du contenu continue. */
    protected abstract boolean dessinerContenu(Canvas c, float dt);

    /** Une touche pendant que la popup est ouverte. Renvoie vrai si elle est prise. */
    abstract boolean touche(KeyEvent e);

    /** Retour pendant que la popup est ouverte : vrai si elle s'en sert (sinon elle se ferme). */
    boolean retour() {
        return false;
    }

    @Override
    protected void onDraw(Canvas c) {
        float dt = pas();
        // En animations réduites, le panneau apparaît en simple fondu, sans sortir du bouton.
        boolean bouge = ouverture.avancer(dt, false);
        float t = Math.max(0, Math.min(1, ouverture.valeur));
        if (!ouverte && t <= 0.002f) {
            setVisibility(GONE);
            arreter();
            apresFermeture();
            if (fermeture != null) fermeture.fermee(this);
            return;
        }
        placer(getWidth(), getHeight(), panneau);

        voile.setAlpha(Math.round(0.40f * 255 * t));
        c.drawRect(0, 0, getWidth(), getHeight(), voile);

        // Le panneau glisse du bouton vers sa place en grandissant.
        float s = animationsReduites ? 1f : Dessin.mix(0.12f, 1f, t);
        float cx = animationsReduites ? panneau.centerX() : Dessin.mix(origineX, panneau.centerX(), t);
        float cy = animationsReduites ? panneau.centerY() : Dessin.mix(origineY, panneau.centerY(), t);
        int sauve = c.save();
        c.translate(cx, cy);
        c.scale(s, s);
        c.translate(-panneau.centerX(), -panneau.centerY());
        if (t < 0.999f) {
            c.saveLayerAlpha(panneau.left - Echelle.px(40), panneau.top - Echelle.px(40),
                    panneau.right + Echelle.px(40), panneau.bottom + Echelle.px(40), Math.round(255 * t));
        }
        float r = Echelle.px(32);
        c.drawRoundRect(panneau, r, r, fond);
        Habillage.panneau(c, panneau, r, 1, true); // FETES
        c.clipRect(panneau);
        bouge |= dessinerContenu(c, dt);
        c.restoreToCount(sauve);

        if (bouge) postInvalidateOnAnimation();
        else arreter();
        clignoter(animationsReduites); // FETES
    }

    // ---------------------------------------------------------------- aides de dessin communes

    /** Un bouton pilule : blanc plein avec texte foncé quand il a le focus, sinon blanc à 12 %. */
    static void pilule(Canvas c, RectF r, String texte, float focus, Paint fond, Paint texteP) {
        fond.setColor(Color.argb(Math.round(Dessin.mix(0.12f, 1f, focus) * 255), 255, 255, 255));
        c.drawRoundRect(r, r.height() / 2f, r.height() / 2f, fond);
        int v = Math.round(Dessin.mix(255, 18, focus));
        texteP.setColor(Color.rgb(v, v, Math.round(Dessin.mix(255, 28, focus))));
        texteP.setTextAlign(Paint.Align.CENTER);
        float y = r.centerY() - (texteP.ascent() + texteP.descent()) / 2f;
        c.drawText(texte, r.centerX(), y, texteP);
    }
}
