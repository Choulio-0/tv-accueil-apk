package io.github.choulio0.tvaccueil;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.KeyEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * Le modèle commun des popups de la rangée du haut (Wi-Fi, Sources, Paramètres, Accès à distance, Casque).
 * De haut en bas : un petit sur-titre gris, un grand titre, un sous-titre gris, des cases d'infos, une liste de
 * lignes (une ou deux colonnes, qui défile si elle est longue), puis des boutons pilules.
 * Le panneau est aligné à droite sous la barre, d'où il sort. Le focus est un fond blanc sur la ligne choisie.
 */
abstract class PopupListe extends VuePopup {
    /** Une ligne qu'on peut choisir avec OK. detail (sous le titre) et valeur (à droite) peuvent être vides. */
    static final class Ligne {
        final String titre, detail, valeur;
        final boolean grise;
        final Runnable action;

        Ligne(String titre, String detail, String valeur, boolean grise, Runnable action) {
            this.titre = titre == null ? "" : titre;
            this.detail = detail == null ? "" : detail;
            this.valeur = valeur == null ? "" : valeur;
            this.grise = grise;
            this.action = action;
        }
    }

    /** Une case d'infos : un nom gris et une valeur en blanc. */
    static final class Info {
        final String nom, valeur;

        Info(String nom, String valeur) {
            this.nom = nom;
            this.valeur = valeur;
        }
    }

    // Mesures en pixels pour 1920×1080.
    private static final float MARGE = 44, HAUT = 196, BAS = 54, MARGE_COTE = 96;
    private static final float LIGNE = 76, LIGNE_DETAIL = 96, ECART = 10, ECART_COLONNES = 12;
    private static final float BOUTON = 68, ECART_BOUTONS = 16, CASE_INFO = 100, RAYON = 22;

    // ---------------------------------------------------------------- contenu (rempli par remplir())
    protected String surTitre = "", titre = "", sousTitre = "", titreListe = "", vide = "";
    protected final List<Info> infos = new ArrayList<>();
    protected final List<Ligne> lignes = new ArrayList<>();
    protected final List<String> boutons = new ArrayList<>();
    protected final List<Runnable> actionsBoutons = new ArrayList<>();
    protected int colonnes = 1, colonnesInfos = 2;
    protected float largeurPanneau = 720;

    private final TextPaint pSurTitre, pTitre, pSousTitre, pLigne, pDetail, pValeur, pNomInfo, pValeurInfo,
            pBouton, pTitreListe, pVide;
    private final Paint fondLigne = Dessin.remplissage();
    private final Paint fondBouton = Dessin.remplissage();
    private final Paint fondInfos = Dessin.remplissage();
    private final Paint separation = Dessin.remplissage();
    private final RectF r = new RectF();

    private final List<Ressort> focusR = new ArrayList<>();
    private int focus;
    private final Ressort defilement = new Ressort(0, 0.5f);

    // Mise en page (en pixels de la maquette, depuis le haut du panneau).
    private float oSurTitre, oTitre, oSousTitre, oLibre, oInfos, oTitreListe, oListe, oVide, oBoutons;
    private float hListeVisible, hLigne;
    private boolean boutonsEnColonne;

    PopupListe(Context c, Typeface normal, Typeface semiGras) {
        super(c);
        pSurTitre = texte(normal, 24, 150);
        pTitre = texte(semiGras, 40, 255);
        pSousTitre = texte(normal, 24, 150);
        pLigne = texte(semiGras, 26, 255);
        pDetail = texte(normal, 22, 255);
        pValeur = texte(normal, 24, 255);
        pValeur.setTextAlign(Paint.Align.RIGHT);
        pNomInfo = texte(normal, 22, 150);
        pValeurInfo = texte(semiGras, 30, 255);
        pBouton = texte(semiGras, 26, 255);
        pTitreListe = texte(semiGras, 22, 150);
        pVide = texte(normal, 24, 150);
        fondInfos.setColor(Color.argb(18, 255, 255, 255));
        separation.setColor(Color.argb(26, 255, 255, 255));
    }

    static TextPaint texte(Typeface police, float taille, int alpha) {
        TextPaint p = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        p.setTypeface(police);
        p.setTextSize(Echelle.px(taille));
        p.setColor(Color.argb(alpha, 255, 255, 255));
        return p;
    }

    // ---------------------------------------------------------------- à fournir par chaque popup

    /** Remplit titre, infos, lignes, boutons… (les listes sont vidées juste avant). */
    protected abstract void remplir();

    /** Juste avant l'ouverture (écouter les changements…). */
    protected void preparer() {
    }

    /** Juste après la fermeture (arrêter d'écouter…). */
    protected void liberer() {
    }

    /** Place à garder à droite du grand titre pour un pictogramme (0 : aucun). */
    protected float reserveTitre() {
        return 0;
    }

    /** Le pictogramme à droite du grand titre, dans le carré (x, y, côté). */
    protected void dessinerPictoTitre(Canvas c, float x, float y, float cote) {
    }

    /** Hauteur d'un dessin propre à la popup, sous le sous-titre (0 : aucun), et ce dessin. */
    protected float hauteurLibre() {
        return 0;
    }

    protected void dessinerLibre(Canvas c, float x, float haut, float droite) {
    }

    protected void ajouterBouton(String nom, Runnable action) {
        boutons.add(nom);
        actionsBoutons.add(action);
    }

    // ---------------------------------------------------------------- contenu et focus

    /** Relit le contenu (à appeler quand quelque chose change pendant que la popup est ouverte). */
    protected final void majContenu() {
        surTitre = titre = sousTitre = titreListe = vide = "";
        infos.clear();
        lignes.clear();
        boutons.clear();
        actionsBoutons.clear();
        remplir();
        int n = lignes.size() + boutons.size();
        while (focusR.size() > n) focusR.remove(focusR.size() - 1);
        while (focusR.size() < n) focusR.add(new Ressort(0, 0.001f));
        if (focus >= n) focus = Math.max(0, n - 1);
        for (int i = 0; i < n; i++) focusR.get(i).cible = i == focus ? 1 : 0;
        if (estOuverte()) {
            defilement.cible = cibleDefilement();
            lancer();
        }
    }

    @Override
    protected final void avantOuverture() {
        preparer();
        focus = 0;
        focusR.clear();
        majContenu();
        for (int i = 0; i < focusR.size(); i++) focusR.get(i).fixer(i == focus ? 1 : 0);
        mettreEnPage(1080);
        defilement.fixer(0);
        defilement.fixer(cibleDefilement());
    }

    @Override
    protected final void apresFermeture() {
        liberer();
    }

    private void allerA(int n) {
        if (n == focus || n < 0 || n >= focusR.size()) return;
        focusR.get(focus).cible = 0;
        focus = n;
        focusR.get(focus).cible = 1;
        defilement.cible = cibleDefilement();
        lancer();
    }

    // ---------------------------------------------------------------- mise en page

    /** Calcule les positions ; renvoie la hauteur du panneau (pixels de la maquette). */
    private float mettreEnPage(float hauteurEcran) {
        float y = MARGE;
        if (!surTitre.isEmpty()) {
            oSurTitre = y;
            y += 48;
        }
        oTitre = y;
        y += 58;
        if (!sousTitre.isEmpty()) {
            oSousTitre = y;
            y += 36;
        }
        if (hauteurLibre() > 0) {
            oLibre = y + 28;
            y = oLibre + hauteurLibre();
        }
        if (!infos.isEmpty()) {
            y += 18;
            oInfos = y;
            y += rangeesInfos() * CASE_INFO;
        }

        boolean liste = !lignes.isEmpty() || !vide.isEmpty() || !titreListe.isEmpty();
        float interieur = largeurPanneau - 2 * MARGE;
        boutonsEnColonne = false;
        if (!boutons.isEmpty()) {
            float l = (interieur - (boutons.size() - 1) * ECART_BOUTONS) / boutons.size();
            for (String b : boutons) {
                if (pBouton.measureText(b) + Echelle.px(48) > Echelle.px(l)) boutonsEnColonne = true;
            }
        }
        float hBoutons = boutons.isEmpty() ? 0
                : boutonsEnColonne ? boutons.size() * BOUTON + (boutons.size() - 1) * 12 : BOUTON;
        float reserve = (boutons.isEmpty() ? 0 : 28 + hBoutons) + MARGE;

        hListeVisible = 0;
        if (liste) {
            y += 28;
            if (!titreListe.isEmpty()) {
                oTitreListe = y;
                y += 40;
            }
            if (lignes.isEmpty()) {
                oVide = y;
                y += 40;
            } else {
                oListe = y;
                hLigne = LIGNE;
                for (Ligne l : lignes) if (!l.detail.isEmpty()) hLigne = LIGNE_DETAIL;
                int rangees = (lignes.size() + colonnes - 1) / colonnes;
                float total = rangees * hLigne + (rangees - 1) * ECART;
                float max = hauteurEcran - HAUT - BAS - y - reserve;
                hListeVisible = Math.max(hLigne, Math.min(total, max));
                y += hListeVisible;
            }
        }
        if (!boutons.isEmpty()) {
            oBoutons = y + 28;
            y = oBoutons + hBoutons;
        }
        return y + MARGE;
    }

    private int rangeesInfos() {
        int col = Math.max(1, Math.min(colonnesInfos, infos.size()));
        return (infos.size() + col - 1) / col;
    }

    private float hauteurListeTotale() {
        int rangees = (lignes.size() + colonnes - 1) / colonnes;
        return rangees * hLigne + Math.max(0, rangees - 1) * ECART;
    }

    private float cibleDefilement() {
        if (lignes.isEmpty() || focus >= lignes.size()) return defilement.cible;
        float haut = (focus / colonnes) * (hLigne + ECART), bas = haut + hLigne;
        float actuel = defilement.cible;
        if (bas > actuel + hListeVisible) actuel = bas - hListeVisible;
        if (haut < actuel) actuel = haut;
        float max = Math.max(0, hauteurListeTotale() - hListeVisible);
        return Math.max(0, Math.min(actuel, max));
    }

    @Override
    protected void placer(int largeur, int hauteur, RectF p) {
        float h = mettreEnPage(hauteur / Echelle.f);
        float droite = largeur - Echelle.px(MARGE_COTE);
        p.set(droite - Echelle.px(largeurPanneau), Echelle.px(HAUT), droite, Echelle.px(HAUT + h));
    }

    // ---------------------------------------------------------------- dessin

    private float y(float o) {
        return panneau.top + Echelle.px(o);
    }

    private static int encre(float focus, float alpha) {
        int v = Math.round(Dessin.mix(255, 18, focus));
        return Color.argb(Math.round(255 * alpha), v, v, Math.round(Dessin.mix(255, 28, focus)));
    }

    private void ecrire(Canvas c, String s, TextPaint p, float x, float haut, float largeurMax) {
        CharSequence t = TextUtils.ellipsize(s, p, Math.max(0, largeurMax), TextUtils.TruncateAt.END);
        c.drawText(t, 0, t.length(), x, haut - p.ascent(), p);
    }

    @Override
    protected boolean dessinerContenu(Canvas c, float dt) {
        boolean bouge = defilement.avancer(dt, animationsReduites);
        for (Ressort s : focusR) bouge |= s.avancer(dt, animationsReduites);
        float x = panneau.left + Echelle.px(MARGE), droite = panneau.right - Echelle.px(MARGE);
        float interieur = droite - x;

        if (!surTitre.isEmpty()) ecrire(c, surTitre, pSurTitre, x, y(oSurTitre), interieur);
        float reserve = Echelle.px(reserveTitre());
        ecrire(c, titre, pTitre, x, y(oTitre), interieur - (reserve > 0 ? reserve + Echelle.px(20) : 0));
        if (reserve > 0) dessinerPictoTitre(c, droite - reserve, y(oTitre) - Echelle.px(2), reserve);
        if (!sousTitre.isEmpty()) ecrire(c, sousTitre, pSousTitre, x, y(oSousTitre), interieur);

        if (hauteurLibre() > 0) dessinerLibre(c, x, y(oLibre), droite);
        if (!infos.isEmpty()) dessinerInfos(c, x, droite);

        if (!titreListe.isEmpty()) ecrire(c, titreListe, pTitreListe, x, y(oTitreListe), interieur);
        if (lignes.isEmpty() && !vide.isEmpty()) ecrire(c, vide, pVide, x, y(oVide), interieur);
        if (!lignes.isEmpty()) dessinerLignes(c, x, interieur);

        if (!boutons.isEmpty()) {
            int n = boutons.size();
            for (int i = 0; i < n; i++) {
                float f = Math.max(0, Math.min(1, focusR.get(lignes.size() + i).valeur));
                if (boutonsEnColonne) {
                    float by = y(oBoutons) + i * Echelle.px(BOUTON + 12);
                    r.set(x, by, droite, by + Echelle.px(BOUTON));
                } else {
                    float l = (interieur - (n - 1) * Echelle.px(ECART_BOUTONS)) / n;
                    float bx = x + i * (l + Echelle.px(ECART_BOUTONS));
                    r.set(bx, y(oBoutons), bx + l, y(oBoutons) + Echelle.px(BOUTON));
                }
                pilule(c, r, boutons.get(i), f, fondBouton, pBouton);
            }
        }
        return bouge;
    }

    private void dessinerInfos(Canvas c, float x, float droite) {
        int col = Math.max(1, Math.min(colonnesInfos, infos.size()));
        int rangees = rangeesInfos();
        float haut = y(oInfos), h = Echelle.px(CASE_INFO);
        r.set(x, haut, droite, haut + rangees * h);
        c.drawRoundRect(r, Echelle.px(RAYON), Echelle.px(RAYON), fondInfos);
        float lc = (droite - x) / col;
        float ep = Echelle.px(1.5f);
        for (int k = 1; k < col; k++) c.drawRect(x + k * lc - ep / 2f, haut + Echelle.px(16), x + k * lc + ep / 2f,
                haut + rangees * h - Echelle.px(16), separation);
        for (int k = 1; k < rangees; k++) c.drawRect(x + Echelle.px(16), haut + k * h - ep / 2f,
                droite - Echelle.px(16), haut + k * h + ep / 2f, separation);
        for (int i = 0; i < infos.size(); i++) {
            Info info = infos.get(i);
            float cx = x + (i % col) * lc + Echelle.px(22);
            float cy = haut + (i / col) * h + Echelle.px(18);
            float lmax = lc - Echelle.px(40);
            ecrire(c, info.nom, pNomInfo, cx, cy, lmax);
            ecrire(c, info.valeur, pValeurInfo, cx, cy + Echelle.px(30), lmax);
        }
    }

    private void dessinerLignes(Canvas c, float x, float interieur) {
        float haut = y(oListe), bas = haut + Echelle.px(hListeVisible);
        int sauve = c.save();
        c.clipRect(panneau.left, haut - Echelle.px(2), panneau.right, bas + Echelle.px(2));
        float ecartCol = Echelle.px(ECART_COLONNES);
        float lc = (interieur - (colonnes - 1) * ecartCol) / colonnes;
        float hl = Echelle.px(hLigne), pas = Echelle.px(hLigne + ECART);
        float y0 = haut - Echelle.px(defilement.valeur);
        for (int i = 0; i < lignes.size(); i++) {
            float ly = y0 + (i / colonnes) * pas;
            if (ly + hl < haut - 2 || ly > bas + 2) continue;
            float lx = x + (i % colonnes) * (lc + ecartCol);
            Ligne l = lignes.get(i);
            float f = Math.max(0, Math.min(1, focusR.get(i).valeur));
            r.set(lx, ly, lx + lc, ly + hl);
            fondLigne.setColor(Color.argb(Math.round(Dessin.mix(0.10f, 1f, f) * 255), 255, 255, 255));
            c.drawRoundRect(r, Echelle.px(RAYON), Echelle.px(RAYON), fondLigne);

            float a = l.grise ? Dessin.mix(0.45f, 0.75f, f) : 1f;
            pLigne.setColor(encre(f, a));
            pValeur.setColor(encre(f, a * 0.8f));
            pDetail.setColor(encre(f, a * 0.6f));
            float gauche = r.left + Echelle.px(28);
            float largeurValeur = l.valeur.isEmpty() ? 0 : pValeur.measureText(l.valeur) + Echelle.px(24);
            float lmax = r.width() - Echelle.px(56) - largeurValeur;
            if (l.detail.isEmpty()) {
                float yt = r.centerY() - (pLigne.ascent() + pLigne.descent()) / 2f;
                CharSequence t = TextUtils.ellipsize(l.titre, pLigne, lmax, TextUtils.TruncateAt.END);
                c.drawText(t, 0, t.length(), gauche, yt, pLigne);
            } else {
                ecrire(c, l.titre, pLigne, gauche, r.top + Echelle.px(18), lmax);
                ecrire(c, l.detail, pDetail, gauche, r.top + Echelle.px(54), lmax);
            }
            if (!l.valeur.isEmpty()) {
                float yv = r.centerY() - (pValeur.ascent() + pValeur.descent()) / 2f;
                c.drawText(l.valeur, r.right - Echelle.px(28), yv, pValeur);
            }
        }
        c.restoreToCount(sauve);
    }

    // ---------------------------------------------------------------- touches

    @Override
    boolean touche(KeyEvent e) {
        int code = e.getKeyCode();
        boolean appui = e.getAction() == KeyEvent.ACTION_DOWN;
        int nL = lignes.size(), nB = boutons.size();
        boolean surLigne = focus < nL;
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_DPAD_RIGHT: {
                if (!appui) return true;
                int sens = code == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1;
                if (surLigne) {
                    int col = focus % colonnes;
                    if (colonnes > 1 && col + sens >= 0 && col + sens < colonnes && focus + sens < nL) {
                        allerA(focus + sens);
                    }
                } else if (!boutonsEnColonne) {
                    int b = focus - nL + sens;
                    if (b >= 0 && b < nB) allerA(nL + b);
                }
                return true;
            }
            case KeyEvent.KEYCODE_DPAD_UP: {
                if (!appui) return true;
                if (surLigne) {
                    if (focus - colonnes >= 0) allerA(focus - colonnes);
                } else if (boutonsEnColonne && focus > nL) {
                    allerA(focus - 1);
                } else if (nL > 0) {
                    allerA(nL - 1);
                }
                return true;
            }
            case KeyEvent.KEYCODE_DPAD_DOWN: {
                if (!appui) return true;
                if (surLigne) {
                    if (focus + colonnes < nL) allerA(focus + colonnes);
                    else if (focus / colonnes < (nL - 1) / colonnes) allerA(nL - 1);
                    else if (nB > 0) allerA(nL);
                } else if (boutonsEnColonne && focus + 1 < nL + nB) {
                    allerA(focus + 1);
                }
                return true;
            }
            default:
                break;
        }
        if (Touches.estOk(code)) {
            if (appui && e.getRepeatCount() == 0) {
                Runnable action = surLigne ? (nL > 0 ? lignes.get(focus).action : null)
                        : focus - nL < actionsBoutons.size() ? actionsBoutons.get(focus - nL) : null;
                if (action != null) action.run();
            }
            return true;
        }
        return false;
    }
}
