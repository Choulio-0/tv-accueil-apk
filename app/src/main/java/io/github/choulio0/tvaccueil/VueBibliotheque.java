package io.github.choulio0.tvaccueil;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.text.TextPaint;
import android.text.TextUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * « Toutes les applis » : plein écran, voile sombre, titre en 56 px, grille de 6 colonnes de tuiles de 180 px
 * avec le nom dessous (24 px). Le focus grandit un peu (ressort), la grille défile quand il sort de l'écran.
 */
final class VueBibliotheque extends VueAnimee {
    private static final int COLONNES = 6;
    private static final float TUILE = 180, ECART_X = 64, RAYON = 40;
    private static final float TITRE = 56, NOM = 24, ECART_NOM = 14, ECART_RANGEE = 52;
    private static final float MARGE_HAUT = 54, MARGE_BAS = 54;
    private static final float GROSSISSEMENT = 0.12f;

    interface Ecouteur {
        void iconeManquante(Appli a);

        void fermee();
    }

    private final List<Appli> applis = new ArrayList<>();
    private final List<Ressort> focusRessorts = new ArrayList<>();
    private int focus;
    private final Ressort ouverture = new Ressort(0, 0.002f);
    private final Ressort defilement = new Ressort(0, 0.5f);
    private boolean ouverte;

    private final Paint voile = Dessin.remplissage();
    private final Paint fond = Dessin.remplissage();
    private final Paint ombre = Dessin.remplissage();
    private final Paint bord = Dessin.trait();
    private final Paint grille = Dessin.peintureGrille();
    private final TextPaint titre, nom;
    private final RectF r = new RectF();

    boolean animationsReduites;
    private Ecouteur ecouteur;

    VueBibliotheque(Context c, Typeface normal, Typeface semiGras) {
        super(c);
        titre = Dessin.texte(semiGras, TITRE);
        nom = Dessin.texte(normal, NOM);
        nom.setTextAlign(Paint.Align.CENTER);
        voile.setColor(Color.argb(Math.round(0.88f * 255), 10, 12, 18));
        setFocusable(false);
        setVisibility(GONE);
    }

    void setEcouteur(Ecouteur e) {
        ecouteur = e;
    }

    void setApplis(List<Appli> liste) {
        Appli avant = courante();
        applis.clear();
        applis.addAll(liste);
        focusRessorts.clear();
        focus = 0;
        for (int i = 0; i < applis.size(); i++) {
            Appli a = applis.get(i);
            if (avant != null && (a == avant || (a.composant != null && a.composant.equals(avant.composant))
                    || (a.reglages && avant.reglages))) {
                focus = i;
            }
        }
        for (int i = 0; i < applis.size(); i++) focusRessorts.add(new Ressort(i == focus ? 1 : 0, 0.001f));
        defilement.fixer(cibleDefilement());
        invalidate();
    }

    boolean estOuverte() {
        return ouverte;
    }

    void ouvrir() {
        if (ouverte) return;
        ouverte = true;
        setVisibility(VISIBLE);
        ouverture.cible = 1;
        defilement.fixer(cibleDefilement());
        lancer();
    }

    void fermer(boolean sansAnimation) {
        if (!ouverte) return;
        ouverte = false;
        ouverture.cible = 0;
        if (sansAnimation) {
            ouverture.fixer(0);
            setVisibility(GONE);
            if (ecouteur != null) ecouteur.fermee();
        } else {
            lancer();
        }
    }

    Appli courante() {
        return focus >= 0 && focus < applis.size() ? applis.get(focus) : null;
    }

    /** dx, dy : -1, 0 ou +1. */
    void deplacer(int dx, int dy) {
        if (applis.isEmpty()) return;
        int suivant = focus;
        if (dx != 0) {
            int col = focus % COLONNES + dx;
            if (col >= 0 && col < COLONNES && focus + dx < applis.size()) suivant = focus + dx;
        } else if (dy != 0) {
            suivant = focus + dy * COLONNES;
            if (suivant >= applis.size()) {
                // Dernière rangée incomplète : on va sur la dernière appli.
                int rangees = (applis.size() + COLONNES - 1) / COLONNES;
                suivant = focus / COLONNES < rangees - 1 ? applis.size() - 1 : focus;
            }
            if (suivant < 0) suivant = focus;
        }
        if (suivant == focus) return;
        focusRessorts.get(focus).cible = 0;
        focus = suivant;
        focusRessorts.get(focus).cible = 1;
        defilement.cible = cibleDefilement();
        lancer();
    }

    private float pasRangee() {
        return Echelle.px(TUILE + ECART_NOM + NOM * 1.3f + ECART_RANGEE);
    }

    private float hautGrille() {
        return Echelle.px(MARGE_HAUT + TITRE * 1.25f + 48);
    }

    private float cibleDefilement() {
        if (getHeight() == 0 || applis.isEmpty()) return 0;
        float pas = pasRangee();
        float visible = getHeight() - hautGrille() - Echelle.px(MARGE_BAS);
        int rangee = focus / COLONNES;
        int rangees = (applis.size() + COLONNES - 1) / COLONNES;
        float total = rangees * pas;
        float haut = rangee * pas, bas = haut + pas;
        float actuel = defilement.cible;
        if (bas > actuel + visible) actuel = bas - visible;
        if (haut < actuel) actuel = haut;
        return Math.max(0, Math.min(actuel, Math.max(0, total - visible)));
    }

    Rect rectFocus() {
        float[] p = position(focus);
        float cote = Echelle.px(TUILE);
        return new Rect(Math.round(p[0]), Math.round(p[1]), Math.round(p[0] + cote), Math.round(p[1] + cote));
    }

    /** Coin haut-gauche de la tuile i (sans le grossissement du focus). */
    private float[] position(int i) {
        float cote = Echelle.px(TUILE), ecart = Echelle.px(ECART_X);
        float largeur = COLONNES * cote + (COLONNES - 1) * ecart;
        float x0 = (getWidth() - largeur) / 2f;
        float monte = animationsReduites ? 0 : (1 - ouverture.valeur) * Echelle.px(28);
        float y = hautGrille() + (i / COLONNES) * pasRangee() - defilement.valeur + monte;
        return new float[]{x0 + (i % COLONNES) * (cote + ecart), y};
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        defilement.fixer(cibleDefilement());
    }

    @Override
    protected void onDraw(Canvas c) {
        float dt = pas();
        // Le fondu d'ouverture reste, même en animations réduites (seule la petite montée disparaît).
        boolean bouge = ouverture.avancer(dt, false);
        bouge |= defilement.avancer(dt, animationsReduites);
        for (Ressort s : focusRessorts) bouge |= s.avancer(dt, animationsReduites);
        bouge |= presse.avancer(dt, animationsReduites);

        float a = Math.max(0, Math.min(1, ouverture.valeur));
        if (!ouverte && a <= 0.001f) {
            setVisibility(GONE);
            arreter();
            if (ecouteur != null) ecouteur.fermee();
            return;
        }
        // Calque transparent seulement pendant le fondu (coûteux pour la puce graphique de la TV).
        int calque = a < 0.999f ? c.saveLayerAlpha(0, 0, getWidth(), getHeight(), Math.round(255 * a)) : c.save();
        c.drawRect(0, 0, getWidth(), getHeight(), voile);

        float cote = Echelle.px(TUILE);
        float hautVisible = hautGrille() - Echelle.px(24);
        int sauve = c.save();
        c.clipRect(0, hautVisible, getWidth(), getHeight());
        for (int i = 0; i < applis.size(); i++) {
            float[] p = position(i);
            if (p[1] + cote * 1.6f < hautVisible || p[1] - cote > getHeight()) continue;
            Appli app = applis.get(i);
            if (app.icone == null && !app.speciale() && ecouteur != null) ecouteur.iconeManquante(app);
            float t = Math.max(0, Math.min(1, focusRessorts.get(i).valeur));
            float k = 1 + GROSSISSEMENT * focusRessorts.get(i).valeur;
            if (i == focus) k *= echellePresse();
            float cx = p[0] + cote / 2f, cy = p[1] + cote / 2f, demi = cote * k / 2f;
            r.set(cx - demi, cy - demi, cx + demi, cy + demi);
            Dessin.tuile(c, app, r, Echelle.px(RAYON) * k, t, fond, bord, ombre, grille);
            CharSequence texte = TextUtils.ellipsize(app.nom, nom, cote + Echelle.px(ECART_X) * 0.8f,
                    TextUtils.TruncateAt.END);
            float y = r.bottom + Echelle.px(ECART_NOM) - nom.ascent();
            nom.setAlpha(Math.round(Dessin.mix(0.72f, 1f, t) * 255));
            c.drawText(texte, 0, texte.length(), cx, y, nom);
        }
        nom.setAlpha(255);
        c.restoreToCount(sauve);

        float yTitre = Echelle.px(MARGE_HAUT) - titre.ascent();
        c.drawText("Toutes les applis", position(0)[0], yTitre, titre);
        c.restoreToCount(calque);

        if (bouge) postInvalidateOnAnimation();
        else arreter();
        clignoter(animationsReduites); // FETES
    }
}
