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
 * Deux autres affichages au choix (Réglages de l'accueil) : une étagère de cartes larges, façon Apple TV, et
 * « Horizon », où les applis sont posées sur une courbe et tournent en boucle, celle en focus toujours au milieu.
 */
final class VueDock extends VueAnimee {
    private static final float TUILE = 112, TUILE_FOCUS = 224, ECART = 28;
    private static final float RAYON = 26, RAYON_FOCUS = 48;
    private static final float MARGE_COTE = 96, MARGE_BAS = 54;
    private static final float NOM = 28, ECART_NOM = 16;

    static final int CLASSIQUE = 0, ETAGERE = 1, HORIZON = 2;
    /** Leurs noms dans les réglages, dans l'ordre des constantes. */
    static final String[] AFFICHAGES = {"Classique", "Style Apple TV", "Horizon"};

    /** L'étagère : des cartes 16:9 dans une barre ; celle en focus grandit sur place, son nom sous la barre. */
    private static final float CARTE = 240, CARTE_H = 135, CARTE_ECART = 36, CARTE_RAYON = 20, CARTE_FOCUS = 1.16f;
    private static final float ETAGERE_COTE = 72, ETAGERE_MARGE = 36, ETAGERE_HAUTEUR = 199, ETAGERE_RAYON = 44;
    private static final float ETAGERE_BAS = 106;
    /** L'horizon : le rayon de la courbe, et la hauteur de son sommet au-dessus du bas de l'écran. */
    private static final float COURBE = 2600, SOMMET = 130, SOUS_TUILES = 18;

    interface Ecouteur {
        void iconeManquante(Appli a);

        void banniereManquante(Appli a, int largeur, int hauteur, float rayon);

        /** Le focus vient d'arriver sur une autre tuile (sa place dans la vue). */
        void focusArrive(Rect tuile);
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
    private final RectF r = new RectF(), carre = new RectF();

    private final Paint image = new Paint(Paint.FILTER_BITMAP_FLAG);
    private int affichage = CLASSIQUE;
    /** Grandes icônes : tout le dock est dessiné plus grand (les marges de l'écran ne changent pas). */
    static final float GRAND = 1.25f;
    private float zoom = 1f;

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

    /** La taille de la vue et la marge des côtés, avant l'agrandissement. */
    private float largeur() {
        return getWidth() / zoom;
    }

    private float hauteur() {
        return getHeight() / zoom;
    }

    private float cote() {
        return Echelle.px(MARGE_COTE) / zoom;
    }

    float zoom() {
        return zoom;
    }

    void setAffichage(int a, float z) {
        if (a == affichage && z == zoom) return;
        affichage = a;
        zoom = z;
        // Les images larges ne servent qu'à l'étagère : on rend leur mémoire.
        if (a != ETAGERE) for (Appli p : applis) p.oublierBanniere();
        defilement.fixer(0);
        defilement.fixer(cibleDefilement());
        invalidate();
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
        if (affichage == HORIZON) defilement.cible = cibleDefilement();
        lancer();
    }

    Appli courante() {
        return focus >= 0 && focus < applis.size() ? applis.get(focus) : null;
    }

    /** Déplace le focus de sens (-1 ou +1). Au bout : petite résistance. */
    void deplacer(int sens) {
        int suivant = focus + sens;
        if (affichage == HORIZON && applis.size() > 1 && (suivant < 0 || suivant >= applis.size())) {
            // La boucle : on ajoute un tour, ce qui ne change rien à l'écran, et la courbe continue de tourner.
            defilement.valeur -= sens * tour();
            suivant = sens < 0 ? applis.size() - 1 : 0;
        }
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
        if (ecouteur != null) ecouteur.focusArrive(rectFocus());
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
        // La tuile soulevée reste au milieu, c'est sa voisine qui passe de l'autre côté.
        if (affichage == HORIZON) defilement.valeur += sens * Echelle.px(TUILE + ECART);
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
        if (affichage != CLASSIQUE) {
            if (affichage == ETAGERE) placerCarte(focus);
            else placerSurCourbe(focus, largeur() / 2f, 1f);
            return aLEcran(r.left, r.top, r.right, r.bottom);
        }
        float x = cote() - defilement.valeur - resistance.valeur;
        for (int i = 0; i < focus; i++) x += taille(i) + Echelle.px(ECART);
        float t = taille(focus);
        float bas = hauteur() - Echelle.px(MARGE_BAS) / zoom;
        return aLEcran(x, bas - t, x + t, bas);
    }

    private Rect aLEcran(float gauche, float haut, float droite, float bas) {
        return new Rect(Math.round(gauche * zoom), Math.round(haut * zoom), Math.round(droite * zoom),
                Math.round(bas * zoom));
    }

    private float taille(int i) {
        return Dessin.mix(Echelle.px(TUILE), Echelle.px(TUILE_FOCUS), tailles.get(i).valeur);
    }

    /** Le défilement qu'il faut pour voir la tuile en focus une fois à sa taille finale. */
    private float cibleDefilement() {
        if (applis.isEmpty() || getWidth() == 0) return 0;
        float vue = largeur() - 2 * cote();
        float petit = Echelle.px(TUILE), grand = Echelle.px(TUILE_FOCUS), ecart = Echelle.px(ECART);
        if (affichage == HORIZON) return focus * (petit + ecart) + (actif ? grand : petit) / 2f;
        if (affichage == ETAGERE) {
            vue = largeurEtagere() - 2 * Echelle.px(ETAGERE_MARGE);
            petit = grand = Echelle.px(CARTE);
            ecart = Echelle.px(CARTE_ECART);
        }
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

        c.save();
        c.scale(zoom, zoom);
        if (affichage == ETAGERE) dessinerEtagere(c);
        else if (affichage == HORIZON) dessinerHorizon(c);
        else dessinerRangee(c);
        c.restore();
        if (bouge) postInvalidateOnAnimation();
        else arreter();
        clignoter(animationsReduites);
    }

    private void dessinerRangee(Canvas c) {
        float bas = hauteur() - Echelle.px(MARGE_BAS) / zoom;
        float x = cote() - defilement.valeur - resistance.valeur;
        float ecart = Echelle.px(ECART);
        float largeur = largeur();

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
                Habillage.coiffer(c, r, t);
                if (t > 0.04f) dessinerNom(c, a, r, Math.min(1, t));
            }
            x += cote + ecart;
        }
    }

    // ---------------------------------------------------------------- l'étagère (style Apple TV)

    private float largeurEtagere() {
        float cartes = applis.size() * Echelle.px(CARTE + CARTE_ECART) - Echelle.px(CARTE_ECART);
        return Math.min(largeur() - 2 * Echelle.px(ETAGERE_COTE), cartes + 2 * Echelle.px(ETAGERE_MARGE));
    }

    /** Met dans r la carte i : elle grandit sur place, ses voisines ne bougent pas. */
    private void placerCarte(int i) {
        float x = (largeur() - largeurEtagere()) / 2f + Echelle.px(ETAGERE_MARGE) + i * Echelle.px(CARTE + CARTE_ECART)
                + Echelle.px(CARTE) / 2f - defilement.valeur - resistance.valeur;
        float y = hauteur() - Echelle.px(ETAGERE_BAS + ETAGERE_HAUTEUR / 2f);
        float k = Dessin.mix(1f, CARTE_FOCUS, tailles.get(i).valeur);
        if (i == focus) {
            k *= echellePresse();
            y -= Math.max(0, leveR.valeur) * Echelle.px(LEVE);
        }
        float l = Echelle.px(CARTE) * k / 2f, h = Echelle.px(CARTE_H) * k / 2f;
        r.set(x - l, y - h, x + l, y + h);
    }

    private void dessinerEtagere(Canvas c) {
        if (applis.isEmpty()) return;
        float largeur = largeurEtagere(), gauche = (largeur() - largeur) / 2f;
        float bas = hauteur() - Echelle.px(ETAGERE_BAS), rayon = Echelle.px(ETAGERE_RAYON);
        r.set(gauche, bas - Echelle.px(ETAGERE_HAUTEUR), gauche + largeur, bas);
        fond.setColor(android.graphics.Color.argb(150, 44, 48, 60));
        c.drawRoundRect(r, rayon, rayon, fond);
        bord.setStrokeWidth(Echelle.px(1.5f));
        bord.setColor(android.graphics.Color.argb(36, 255, 255, 255));
        c.drawRoundRect(r, rayon, rayon, bord);

        // Les cartes disparaissent au bout de l'étagère, mais celle qu'on soulève peut dépasser en haut.
        c.save();
        c.clipRect(gauche, 0, gauche + largeur, hauteur());
        for (int i = 0; i < applis.size(); i++) {
            if (i != focus) dessinerCarte(c, i);
        }
        dessinerCarte(c, focus);
        if (leveR.valeur > 0.01f) dessinerFleches(c, r, Math.min(1, leveR.valeur));
        c.restore();

        for (int i = 0; i < applis.size(); i++) {
            float t = tailles.get(i).valeur;
            if (t <= 0.04f) continue;
            placerCarte(i);
            ecrireNom(c, applis.get(i), r.centerX(), bas + Echelle.px(ECART_NOM) - nom.ascent(), Math.min(1, t));
        }
    }

    private void dessinerCarte(Canvas c, int i) {
        placerCarte(i);
        if (r.right < 0 || r.left > largeur()) return;
        Appli a = applis.get(i);
        float t = Math.max(0, Math.min(1, tailles.get(i).valeur));
        float k = r.width() / Echelle.px(CARTE), rayon = Echelle.px(CARTE_RAYON) * k;
        if (t > 0.01f) {
            ombre.setColor(android.graphics.Color.argb(Math.round(200 * t), 10, 12, 18));
            ombre.setShadowLayer(Echelle.px(30) * t + 0.01f, 0, Echelle.px(12) * t,
                    android.graphics.Color.argb(Math.round(130 * t), 0, 0, 0));
            c.drawRoundRect(r, rayon, rayon, ombre);
        }
        fond.setColor(android.graphics.Color.rgb(30, 33, 43));
        c.drawRoundRect(r, rayon, rayon, fond);
        android.graphics.Bitmap b = a.banniere;
        if (b != null) {
            c.drawBitmap(b, null, r, image);
        } else {
            if (!a.speciale() && ecouteur != null) {
                // La taille de la carte en focus : l'image n'est jamais agrandie.
                if (!a.sansBanniere) ecouteur.banniereManquante(a, Echelle.ipx(CARTE * CARTE_FOCUS * zoom),
                        Echelle.ipx(CARTE_H * CARTE_FOCUS * zoom), Echelle.px(CARTE_RAYON * CARTE_FOCUS * zoom));
                else if (a.icone == null) ecouteur.iconeManquante(a);
            }
            dessinerIcone(c, a);
        }
        float epaisseur = Echelle.px(Dessin.mix(1.5f, 4, t)), d = epaisseur / 2f;
        bord.setStrokeWidth(epaisseur);
        bord.setColor(android.graphics.Color.argb(Math.round(Dessin.mix(0.14f, 1f, t) * 255), 255, 255, 255));
        c.drawRoundRect(r.left + d, r.top + d, r.right - d, r.bottom - d, rayon - d, rayon - d, bord);
        Habillage.tuile(c, r, rayon, t, a.nom.hashCode());
        Habillage.coiffer(c, r, t);
    }

    /** Pas d'image large : l'icône (ou la grille de « Toutes les applis ») au milieu de la carte r. */
    private void dessinerIcone(Canvas c, Appli a) {
        float cote = r.height() * (a.toutes ? 1f : 0.66f);
        carre.set(r.centerX() - cote / 2f, r.centerY() - cote / 2f, r.centerX() + cote / 2f, r.centerY() + cote / 2f);
        if (a.toutes) {
            Dessin.dessinerGrille(c, carre, grille);
            return;
        }
        Paint p = a.peinture();
        if (p == null) return;
        a.placer(carre.left, carre.top, cote);
        c.drawRoundRect(carre, cote * 0.22f, cote * 0.22f, p);
    }

    // ---------------------------------------------------------------- l'horizon

    /** La longueur de la boucle : toutes les tuiles et leurs écarts. */
    private float tour() {
        float total = 0;
        for (int i = 0; i < applis.size(); i++) total += taille(i) + Echelle.px(ECART);
        return total;
    }

    /** Met dans r la tuile i, posée debout au sommet de la courbe ; x = son milieu, k = son échelle. */
    private void placerSurCourbe(int i, float x, float k) {
        float cote = taille(i) * k;
        float bas = hauteur() - Echelle.px(SOMMET);
        if (i == focus) bas -= Math.max(0, leveR.valeur) * Echelle.px(LEVE);
        r.set(x - cote / 2f, bas - cote, x + cote / 2f, bas);
        if (i == focus) {
            float creux = cote * (1f - echellePresse()) / 2f;
            r.inset(creux, creux);
        }
    }

    private void dessinerHorizon(Canvas c) {
        if (applis.isEmpty()) return;
        float milieu = largeur() / 2f, rayon = Echelle.px(COURBE);
        float centre = hauteur() - Echelle.px(SOMMET) + rayon;
        bord.setStrokeWidth(Echelle.px(2));
        bord.setColor(android.graphics.Color.argb(90, 255, 255, 255));
        c.drawCircle(milieu, centre, rayon - Echelle.px(SOUS_TUILES), bord);

        float ecart = Echelle.px(ECART), tour = tour(), demiPas = Echelle.px(TUILE + ECART) / 2f;
        // Nombre pair : la tuile d'en face serait à cheval sur les deux bouts ; elle va à droite.
        float decal = applis.size() % 2 == 0 ? demiPas : 0;
        float debut = 0;
        for (int i = 0; i < applis.size(); i++) {
            float cote = taille(i);
            float s = Dessin.surAnneau(debut + cote / 2f - defilement.valeur, tour, decal);
            debut += cote + ecart;
            // Au bout de la boucle, une tuile rapetisse d'un côté et revient de l'autre.
            float k = Math.min(1f, (tour / 2f - Math.abs(s - decal)) / demiPas);
            if (k <= 0.01f || Math.abs(s) > milieu + 2 * cote) continue;
            Appli a = applis.get(i);
            if (a.icone == null && !a.speciale() && ecouteur != null) ecouteur.iconeManquante(a);
            float t = tailles.get(i).valeur;
            c.save();
            c.rotate((float) Math.toDegrees((s - resistance.valeur) / rayon), milieu, centre);
            placerSurCourbe(i, milieu, k);
            if (i == focus && leveR.valeur > 0.01f) dessinerFleches(c, r, Math.min(1, leveR.valeur));
            float coins = Dessin.mix(Echelle.px(RAYON), Echelle.px(RAYON_FOCUS), t) * k;
            Dessin.tuile(c, a, r, coins, Math.max(0, Math.min(1, t)), fond, bord, ombre, grille);
            Habillage.coiffer(c, r, t);
            if (t > 0.04f) dessinerNom(c, a, r, Math.min(1, t));
            c.restore();
        }
    }

    /** Le nom au-dessus de la tuile en focus (28 px, semi-gras, 16 px d'écart), qui apparaît en fondu. */
    private void dessinerNom(Canvas c, Appli a, RectF tuile, float t) {
        ecrireNom(c, a, tuile.centerX(), tuile.top - Habillage.chapeau(tuile.width()) - Echelle.px(ECART_NOM)
                - nom.descent(), t);
    }

    private void ecrireNom(Canvas c, Appli a, float milieu, float y, float t) {
        float max = Echelle.px(560);
        CharSequence texte = TextUtils.ellipsize(a.nom, nom, max, TextUtils.TruncateAt.END);
        float w = nom.measureText(texte, 0, texte.length());
        float x = milieu - w / 2f;
        x = Math.max(cote() * 0.5f, Math.min(x, largeur() - cote() * 0.5f - w));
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
