package io.github.choulio0.tvaccueil;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.text.TextPaint;
import android.text.TextUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * Le dock en bas : une rangée qui défile. Le focus passe d'appli en appli tout de suite ; la tuile en focus
 * grandit (112 → 224 px) avec un ressort, l'ancienne rétrécit. La rangée ne glisse que quand le focus
 * arrive au bord. Une petite résistance quand on pousse au bout.
 */
final class VueDock extends VueAnimee {
    private static final float TUILE = 112, TUILE_FOCUS = 224, ECART = 28;
    private static final float RAYON = 26, RAYON_FOCUS = 48;
    private static final float MARGE_COTE = 96, MARGE_BAS = 54;
    private static final float NOM = 28, ECART_NOM = 16;

    interface Ecouteur {
        void iconeManquante(Appli a);
    }

    private final List<Appli> applis = new ArrayList<>();
    private final List<Ressort> tailles = new ArrayList<>();
    private int focus;
    private final Ressort defilement = new Ressort(0, 0.5f);
    private final Ressort resistance = new Ressort(0, 0.5f);
    /** Le mode « Déplacer » : la tuile se soulève (LEVE px) et des flèches montrent qu'on peut la bouger. */
    private static final float LEVE = 28;
    private final Ressort leveR = new Ressort(0, 0.002f);
    private boolean deplacement;
    private List<Appli> avantDeplacement;
    private final Paint fleche = Dessin.trait();
    private final android.graphics.Path chemin = new android.graphics.Path();

    private final Paint fond = Dessin.remplissage();
    private final Paint ombre = Dessin.remplissage();
    private final Paint bord = Dessin.trait();
    private final Paint grille = Dessin.peintureGrille();
    private final TextPaint nom;
    private final RectF r = new RectF();

    boolean animationsReduites;
    private Ecouteur ecouteur;

    VueDock(Context c, Typeface semiGras) {
        super(c);
        nom = Dessin.texte(semiGras, NOM);
        nom.setTextAlign(Paint.Align.LEFT);
        setFocusable(false);
    }

    void setEcouteur(Ecouteur e) {
        ecouteur = e;
    }

    /** Remplace les applis du dock en gardant, si possible, l'appli qui avait le focus. */
    void setApplis(List<Appli> nouvelles) {
        Appli avant = courante();
        applis.clear();
        applis.addAll(nouvelles);
        tailles.clear();
        int nouveauFocus = 0;
        for (int i = 0; i < applis.size(); i++) {
            Appli a = applis.get(i);
            if (avant != null && (a == avant || (a.composant != null && a.composant.equals(avant.composant))
                    || (a.speciale() && a.toutes == avant.toutes))) {
                nouveauFocus = i;
            }
        }
        focus = nouveauFocus;
        for (int i = 0; i < applis.size(); i++) tailles.add(new Ressort(i == focus && actif ? 1 : 0, 0.001f));
        defilement.fixer(cibleDefilement());
        invalidate();
    }

    private boolean actif = true;

    /** Faux quand le focus est ailleurs (rangée du haut) : la tuile en focus reprend sa taille normale. */
    void setActif(boolean a) {
        if (a == actif) return;
        actif = a;
        if (focus < tailles.size()) tailles.get(focus).cible = a ? 1 : 0;
        lancer();
    }

    Appli courante() {
        return focus >= 0 && focus < applis.size() ? applis.get(focus) : null;
    }

    /** Déplace le focus de sens (-1 ou +1). Au bout : petite résistance. */
    void deplacer(int sens) {
        int suivant = focus + sens;
        if (suivant < 0 || suivant >= applis.size()) {
            resistance.vitesse += Echelle.px(900) * sens;
            resistance.cible = 0;
            lancer();
            return;
        }
        tailles.get(focus).cible = 0;
        focus = suivant;
        tailles.get(focus).cible = 1;
        defilement.cible = cibleDefilement();
        lancer();
    }

    /** Le focus sur la tuile i (après avoir retiré une appli, par exemple). */
    void focusSur(int i) {
        if (applis.isEmpty()) return;
        i = Math.max(0, Math.min(i, applis.size() - 1));
        if (i == focus) return;
        tailles.get(focus).cible = 0;
        focus = i;
        tailles.get(focus).cible = actif ? 1 : 0;
        defilement.cible = cibleDefilement();
        lancer();
    }

    List<Appli> applis() {
        return new ArrayList<>(applis);
    }

    boolean enDeplacement() {
        return deplacement;
    }

    /** « Déplacer » : la tuile en focus se soulève ; gauche/droite la bougent. Pas pour « Toutes les applis ». */
    void commencerDeplacement() {
        Appli a = courante();
        if (a == null || a.speciale()) return;
        deplacement = true;
        avantDeplacement = new ArrayList<>(applis);
        leveR.cible = 1;
        lancer();
    }

    /** Échange la tuile soulevée avec sa voisine. « Toutes les applis » reste toujours au bout. */
    void deplacerTuile(int sens) {
        int j = focus + sens;
        if (j < 0 || j >= applis.size() || applis.get(j).speciale()) {
            resistance.vitesse += Echelle.px(900) * sens;
            resistance.cible = 0;
            lancer();
            return;
        }
        java.util.Collections.swap(applis, focus, j);
        java.util.Collections.swap(tailles, focus, j);
        focus = j;
        defilement.cible = cibleDefilement();
        lancer();
    }

    /** OK (garder = vrai) pose la tuile à sa nouvelle place ; Retour la remet où elle était. */
    void finirDeplacement(boolean garder) {
        if (!deplacement) return;
        deplacement = false;
        leveR.cible = 0;
        if (!garder && avantDeplacement != null) setApplis(avantDeplacement);
        avantDeplacement = null;
        lancer();
    }

    /** Les flèches ‹ › de chaque côté de la tuile soulevée. */
    private void dessinerFleches(Canvas c, RectF tuile, float t) {
        float h = Echelle.px(22), l = Echelle.px(12), ecart = Echelle.px(20);
        float cy = tuile.centerY();
        fleche.setStrokeWidth(Echelle.px(4));
        fleche.setStrokeCap(Paint.Cap.ROUND);
        fleche.setStrokeJoin(Paint.Join.ROUND);
        fleche.setColor(android.graphics.Color.argb(Math.round(255 * t), 255, 255, 255));
        Ombre.serree(fleche, t);
        chemin.reset();
        float g = tuile.left - ecart;
        chemin.moveTo(g, cy - h / 2f);
        chemin.lineTo(g - l, cy);
        chemin.lineTo(g, cy + h / 2f);
        float d = tuile.right + ecart;
        chemin.moveTo(d, cy - h / 2f);
        chemin.lineTo(d + l, cy);
        chemin.lineTo(d, cy + h / 2f);
        c.drawPath(chemin, fleche);
    }

    /** Le rectangle de la tuile en focus, en coordonnées de la vue (pour l'animation d'ouverture). */
    Rect rectFocus() {
        if (applis.isEmpty()) return new Rect();
        float x = Echelle.px(MARGE_COTE) - defilement.valeur - resistance.valeur;
        for (int i = 0; i < focus; i++) x += taille(i) + Echelle.px(ECART);
        float t = taille(focus);
        float bas = getHeight() - Echelle.px(MARGE_BAS);
        return new Rect(Math.round(x), Math.round(bas - t), Math.round(x + t), Math.round(bas));
    }

    private float taille(int i) {
        return Dessin.mix(Echelle.px(TUILE), Echelle.px(TUILE_FOCUS), tailles.get(i).valeur);
    }

    /** Le défilement qu'il faut pour voir la tuile en focus une fois à sa taille finale. */
    private float cibleDefilement() {
        if (applis.isEmpty() || getWidth() == 0) return 0;
        float vue = getWidth() - 2 * Echelle.px(MARGE_COTE);
        float petit = Echelle.px(TUILE), grand = Echelle.px(TUILE_FOCUS), ecart = Echelle.px(ECART);
        float gauche = focus * (petit + ecart);
        float droite = gauche + grand;
        float total = (applis.size() - 1) * (petit + ecart) + grand;
        // On laisse voir un bout de la tuile suivante, pour montrer qu'il y en a d'autres.
        float apercu = petit * 0.5f;
        float actuel = defilement.cible;
        if (focus < applis.size() - 1 && droite + apercu > actuel + vue) actuel = droite + apercu - vue;
        else if (droite > actuel + vue) actuel = droite - vue;
        if (focus > 0 && gauche - apercu < actuel) actuel = gauche - apercu;
        else if (gauche < actuel) actuel = gauche;
        return Math.max(0, Math.min(actuel, Math.max(0, total - vue)));
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        defilement.fixer(cibleDefilement());
    }

    @Override
    protected void onDraw(Canvas c) {
        float dt = pas();

        boolean bouge = false;
        for (Ressort s : tailles) bouge |= s.avancer(dt, animationsReduites);
        bouge |= defilement.avancer(dt, animationsReduites);
        bouge |= resistance.avancer(dt, animationsReduites);
        bouge |= leveR.avancer(dt, animationsReduites);
        bouge |= presse.avancer(dt, animationsReduites);

        float bas = getHeight() - Echelle.px(MARGE_BAS);
        float x = Echelle.px(MARGE_COTE) - defilement.valeur - resistance.valeur;
        float ecart = Echelle.px(ECART);
        int largeur = getWidth();

        for (int i = 0; i < applis.size(); i++) {
            Appli a = applis.get(i);
            float t = tailles.get(i).valeur;
            float cote = taille(i);
            if (x + cote > -cote && x < largeur + cote) {
                if (a.icone == null && !a.speciale() && ecouteur != null) ecouteur.iconeManquante(a);
                float leve = i == focus ? Math.max(0, leveR.valeur) * Echelle.px(LEVE) : 0;
                r.set(x, bas - cote - leve, x + cote, bas - leve);
                if (i == focus) {
                    float creux = cote * (1f - echellePresse()) / 2f;
                    r.inset(creux, creux);
                }
                if (i == focus && leveR.valeur > 0.01f) dessinerFleches(c, r, Math.min(1, leveR.valeur));
                float rayon = Dessin.mix(Echelle.px(RAYON), Echelle.px(RAYON_FOCUS), t);
                Dessin.tuile(c, a, r, rayon, Math.max(0, Math.min(1, t)), fond, bord, ombre, grille);
                if (t > 0.04f) dessinerNom(c, a, r, Math.min(1, t));
            }
            x += cote + ecart;
        }
        if (bouge) postInvalidateOnAnimation();
        else arreter();
    }

    /** Le nom au-dessus de la tuile en focus (28 px, semi-gras, 16 px d'écart), qui apparaît en fondu. */
    private void dessinerNom(Canvas c, Appli a, RectF tuile, float t) {
        float max = Echelle.px(560);
        CharSequence texte = TextUtils.ellipsize(a.nom, nom, max, TextUtils.TruncateAt.END);
        float w = nom.measureText(texte, 0, texte.length());
        float x = tuile.centerX() - w / 2f;
        x = Math.max(Echelle.px(MARGE_COTE) * 0.5f, Math.min(x, getWidth() - Echelle.px(MARGE_COTE) * 0.5f - w));
        float y = tuile.top - Echelle.px(ECART_NOM) - nom.descent();
        float opacite = t * t;
        nom.setAlpha(Math.round(255 * opacite));
        // Deux passages : ombre large puis serrée. Elles s'effacent avec le texte.
        Ombre.large(nom, NOM, opacite);
        c.drawText(texte, 0, texte.length(), x, y, nom);
        Ombre.serree(nom, opacite);
        c.drawText(texte, 0, texte.length(), x, y, nom);
        nom.setAlpha(255);
    }
}
