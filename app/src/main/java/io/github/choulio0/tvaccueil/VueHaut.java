package io.github.choulio0.tvaccueil;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.text.TextPaint;

import java.util.HashMap;
import java.util.Map;

/**
 * Le haut à droite. Fermée : les icônes d'état, rangées depuis la droite dans l'ordre Accès à distance, Casque,
 * Wi-Fi (le Wi-Fi toujours tout à droite ; une icône cachée laisse sa place à celle de gauche).
 * Ouverte (on monte depuis le dock) : un dock, une seule barre arrondie gris foncé qui se déplie depuis la droite,
 * avec 10 icônes rapprochées (tout à gauche, le rond du profil : « Changer de profil » ; puis Fond d'écran,
 * Mes liens, Sources…), moins celles qu'on a retirées (rester appuyé sur OK).
 * Celle en focus grandit dans un carré arrondi de 96 px au bord blanc de 3 px,
 * comme les tuiles du dock du bas, et son nom s'affiche sous la barre (24 px).
 */
final class VueHaut extends VueAnimee {
    static final int PROFIL = 0, FOND = 1, LIENS = 2, SOURCES = 3, METEO = 4, STORE = 5, REGLAGES = 6, DISTANCE = 7,
            CASQUE = 8, WIFI = 9;
    private static final String[] NOMS = {
            "Changer de profil", "Fond d'écran", "Mes liens", "Sources", "Météo", "Play Store", "Paramètres",
            "Accès à distance", "Casque", "Wi-Fi"
    };
    private static final int N = NOMS.length;
    private static final float PAS = 84, BARRE = 88, MARGE_BARRE = 8, CASE_FOCUS = 96, RAYON_FOCUS = 28;
    private static final float ICONE = 36, ICONE_FOCUS = 46, ICONE_ETAT = 44;
    private static final float MARGE_COTE = 96, MARGE_HAUT = 54, NOM = 24, ECART_NOM = 14;

    private final Ressort ouverture = new Ressort(0, 0.002f);
    private final Ressort[] focusR = new Ressort[N];
    private final Ressort resistance = new Ressort(0, 0.5f);
    private int focus = FOND;
    private boolean[] retires = new boolean[N];
    private boolean ouverte;

    private final Drawable[] pictos = new Drawable[N];
    private Drawable pictoMeteo;
    private int idMeteo;
    private Profils.Profil profil;
    private android.graphics.Bitmap photoProfil;
    private final Paint rond = Dessin.remplissage();
    private final Paint initiale = Dessin.remplissage();

    private boolean distance, casque, wifiConnecte;
    private int wifiBarres;
    private Ombre.Cuite cuiteDistance, cuiteCasque;
    private final Map<Integer, Ombre.Cuite> cuitesWifi = new HashMap<>();

    private final Paint fond = Dessin.remplissage();
    private final Paint bord = Dessin.trait();
    private final Paint barre = Dessin.remplissage();
    private final Paint bordBarre = Dessin.trait();
    private final android.graphics.RectF r = new android.graphics.RectF();
    private final Paint image = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final TextPaint nom;

    boolean animationsReduites;

    VueHaut(Context c, Typeface normal) {
        super(c);
        setFocusable(false);
        nom = Dessin.texte(normal, NOM);
        initiale.setTypeface(normal);
        nom.setTextAlign(Paint.Align.CENTER);
        for (int i = 0; i < N; i++) focusR[i] = new Ressort(0, 0.001f);
        int[] ids = {0, R.drawable.picto_fond, R.drawable.picto_liens, R.drawable.picto_sources, 0,
                R.drawable.picto_store, R.drawable.picto_reglages, R.drawable.picto_distance, R.drawable.picto_casque, 0};
        for (int i = 0; i < N; i++) if (ids[i] != 0) pictos[i] = mute(c.getDrawable(ids[i]));
        setMeteo(0);
    }

    // ------------------------------------------------------------------ états

    void setEtat(boolean casque, boolean distance) {
        this.casque = casque;
        this.distance = distance;
        invalidate();
    }

    void setWifi(boolean connecte, int barres) {
        wifiConnecte = connecte;
        wifiBarres = barres;
        invalidate();
    }

    /** Le profil de la TV (le rond tout à gauche de la rangée) et sa photo (ou null). */
    void setProfil(Profils.Profil p, android.graphics.Bitmap photo, Typeface semiGras) {
        profil = p;
        photoProfil = photo;
        initiale.setTypeface(semiGras);
        invalidate();
    }

    /** L'icône météo du moment (0 si inconnue : un soleil par défaut sur le bouton). */
    void setMeteo(int id) {
        int vrai = id == 0 ? R.drawable.meteo_soleil : id;
        if (vrai == idMeteo) return;
        idMeteo = vrai;
        pictoMeteo = mute(getContext().getDrawable(vrai));
        invalidate();
    }

    /** Copie indépendante : changer sa transparence ne touche pas les autres usages du même dessin. */
    private static Drawable mute(Drawable d) {
        return d == null ? null : d.mutate();
    }

    // ------------------------------------------------------------------ rangée

    boolean estOuverte() {
        return ouverte;
    }

    void ouvrir() {
        if (ouverte) return;
        ouverte = true;
        for (int i = 0; i < N; i++) focusR[i].fixer(i == focus ? 1 : 0);
        ouverture.cible = 1;
        lancer();
    }

    void fermer() {
        if (!ouverte) return;
        ouverte = false;
        ouverture.cible = 0;
        focusR[focus].cible = 0;
        lancer();
    }

    int courant() {
        return focus;
    }

    /** Les boutons retirés de la rangée. Si celui en focus l'est, son voisin de droite (sinon de gauche) le prend. */
    void setRetires(boolean[] r) {
        retires = r;
        if (r[focus]) {
            int voisin = BoutonsHaut.suivant(r, focus, 1);
            focusR[focus].fixer(0);
            focus = voisin >= 0 ? voisin : BoutonsHaut.suivant(r, focus, -1);
            focusR[focus].cible = ouverte ? 1 : 0;
        }
        lancer();
    }

    /** Met le focus sur un bouton (pour l'ouvrir depuis l'appli Télécommande), s'il n'est pas retiré. */
    void placer(int i) {
        if (i < 0 || i >= N || i == focus || retires[i]) return;
        if (ouverte) {
            focusR[focus].cible = 0;
            focusR[i].cible = 1;
            focus = i;
            lancer();
        } else {
            focus = i;
        }
    }

    String nom(int i) {
        return NOMS[i];
    }

    void deplacer(int sens) {
        int suivant = BoutonsHaut.suivant(retires, focus, sens);
        if (suivant < 0) {
            resistance.vitesse += Echelle.px(700) * sens;
            resistance.cible = 0;
            lancer();
            return;
        }
        focusR[focus].cible = 0;
        focus = suivant;
        focusR[focus].cible = 1;
        lancer();
    }

    /** Centre de l'icône i dans la barre (en pixels de la vue) : d'où sortent les popups. */
    float centreX(int i) {
        return centrePlace(BoutonsHaut.aDroite(retires, i));
    }

    /** Centre d'une place, comptée depuis la droite (0 = tout à droite). */
    private float centrePlace(int place) {
        return droiteBarre() - Echelle.px(MARGE_BARRE) - Echelle.px(PAS) / 2f - place * Echelle.px(PAS);
    }

    /** La place du bouton i dans la barre : le menu de l'appui long s'ouvre dessous. */
    android.graphics.Rect rectBouton(int i) {
        int x = Math.round(centreX(i)), demi = Echelle.ipx(PAS) / 2;
        return new android.graphics.Rect(x - demi, Echelle.ipx(MARGE_HAUT), x + demi, Echelle.ipx(MARGE_HAUT + BARRE));
    }

    float centreY() {
        return Echelle.px(MARGE_HAUT) + Echelle.px(BARRE) / 2f;
    }

    private float droiteBarre() {
        return getWidth() - Echelle.px(MARGE_COTE);
    }

    private float gaucheBarre() {
        return droiteBarre() - BoutonsHaut.aDroite(retires, -1) * Echelle.px(PAS) - 2 * Echelle.px(MARGE_BARRE);
    }

    // ------------------------------------------------------------------ dessin

    @Override
    protected void onDraw(Canvas c) {
        float dt = pas();
        boolean bouge = ouverture.avancer(dt, animationsReduites);
        bouge |= resistance.avancer(dt, animationsReduites);
        for (Ressort r : focusR) bouge |= r.avancer(dt, animationsReduites);
        bouge |= presse.avancer(dt, animationsReduites);

        float t = Math.max(0, Math.min(1, ouverture.valeur));
        float cy = centreY();

        // Les icônes d'état s'effacent pendant que le dock se déplie. Rangées depuis la droite.
        float etat = 1 - Math.min(1, t * 2.5f);
        if (etat > 0.01f) {
            image.setAlpha(Math.round(255 * etat));
            float cote = Echelle.px(ICONE_ETAT);
            int place = 0;
            dessinerEtat(c, cuiteWifi(), centrePlace(place++), cy, cote);
            if (casque) dessinerEtat(c, cuiteCasque(), centrePlace(place++), cy, cote);
            if (distance) dessinerEtat(c, cuiteDistance(), centrePlace(place), cy, cote);
            image.setAlpha(255);
        }

        if (t > 0.005f) dessinerDock(c, t, cy);

        if (bouge) postInvalidateOnAnimation();
        else arreter();
        // FETES {
        // Rangée fermée : rien ne clignote ici.
        clignoter(animationsReduites || !ouverte);
        // FETES }
    }

    private void dessinerEtat(Canvas c, Ombre.Cuite cuite, float cx, float cy, float cote) {
        cuite.dessiner(c, cx - cote / 2f, cy - cote / 2f, image);
    }

    /** La barre qui se déplie depuis la droite, ses icônes, la case du focus et son nom. */
    private void dessinerDock(Canvas c, float t, float cy) {
        float h = Echelle.px(BARRE);
        float droite = droiteBarre() + resistance.valeur * 0.35f;
        float gaucheFermee = centrePlace(2) - Echelle.px(PAS) / 2f - Echelle.px(MARGE_BARRE);
        float gauche = Dessin.mix(gaucheFermee, gaucheBarre(), t) + resistance.valeur * 0.35f;
        int a = Math.round(255 * Math.min(1, t * 1.6f));

        r.set(gauche, cy - h / 2f, droite, cy + h / 2f);
        barre.setColor(Color.argb(Math.round(0.62f * a), 16, 18, 26));
        c.drawRoundRect(r, h / 2f, h / 2f, barre);
        bordBarre.setStrokeWidth(Echelle.px(1.5f));
        bordBarre.setColor(Color.argb(Math.round(0.14f * a), 255, 255, 255));
        float d = Echelle.px(0.75f);
        c.drawRoundRect(r.left + d, r.top + d, r.right - d, r.bottom - d, h / 2f - d, h / 2f - d, bordBarre);
        Habillage.panneau(c, r, h / 2f, a / 255f, true); // FETES

        int sauve = c.save();
        c.clipRect(gauche, 0, getWidth(), getHeight());
        // La case du focus d'abord (dessous), puis les icônes.
        for (int i = 0; i < N; i++) {
            float f = Math.max(0, Math.min(1, focusR[i].valeur));
            if (f <= 0.01f) continue;
            float cx = centreX(i) + resistance.valeur * f;
            float cote = Dessin.mix(Echelle.px(PAS) - Echelle.px(12), Echelle.px(CASE_FOCUS), f);
            if (i == focus) cote *= echellePresse();
            float rr = Echelle.px(RAYON_FOCUS);
            r.set(cx - cote / 2f, cy - cote / 2f, cx + cote / 2f, cy + cote / 2f);
            fond.setColor(Color.argb(Math.round(0.92f * f * a), 16, 18, 26));
            c.drawRoundRect(r, rr, rr, fond);
            float ep = Echelle.px(3);
            bord.setStrokeWidth(ep);
            bord.setColor(Color.argb(Math.round(f * a), 255, 255, 255));
            c.drawRoundRect(r.left + ep / 2f, r.top + ep / 2f, r.right - ep / 2f, r.bottom - ep / 2f,
                    rr - ep / 2f, rr - ep / 2f, bord);
            Habillage.bord(c, r, rr, f * t); // FETES
        }
        for (int i = 0; i < N; i++) if (!retires[i]) dessinerIcone(c, i, t, cy, a);
        c.restoreToCount(sauve);

        for (int i = 0; i < N; i++) {
            float f = Math.max(0, Math.min(1, focusR[i].valeur));
            // FETES {
            if (f > 0.04f) {
                float demi = Echelle.px(CASE_FOCUS) / 2f, cx = centreX(i) + resistance.valeur * f;
                r.set(cx - demi, cy - demi, cx + demi, cy + demi);
                Habillage.coiffer(c, r, f * t);
            }
            // FETES }
            if (f > 0.04f && t > 0.5f) dessinerNom(c, i, f * f * t, centreX(i) + resistance.valeur * f, cy + h / 2f);
        }
    }

    private void dessinerIcone(Canvas c, int i, float t, float cy, int aBarre) {
        float f = Math.max(0, Math.min(1, focusR[i].valeur));
        // Les icônes arrivent de droite à gauche pendant que la barre se déplie.
        float retard = BoutonsHaut.aDroite(retires, i) * 0.06f;
        float ti = Math.max(0, Math.min(1, (t - retard) / (1 - retard)));
        if (ti <= 0.005f) return;
        int a = Math.round(Math.min(aBarre, 255 * ti));
        float cote = Dessin.mix(Echelle.px(ICONE), Echelle.px(ICONE_FOCUS), f);
        if (i == focus) cote *= echellePresse();
        float cx = centreX(i) + resistance.valeur * f;
        float x = cx - cote / 2f, y = cy - cote / 2f;
        if (i == WIFI) {
            Pictos.wifi(c, x, y, cote, wifiConnecte, wifiBarres, a);
        } else if (i == PROFIL) {
            // Un petit rond : 40 px, 56 px en focus (maquette).
            float r = Dessin.mix(Echelle.px(40), Echelle.px(56), f) / 2f;
            Profils.dessinerRond(c, profil, photoProfil, cx, cy, r, a, rond, initiale);
        } else {
            Drawable dr = i == METEO ? pictoMeteo : pictos[i];
            if (dr != null) {
                dr.setBounds(Math.round(x), Math.round(y), Math.round(x + cote), Math.round(y + cote));
                dr.setAlpha(a);
                dr.draw(c);
                dr.setAlpha(255);
            }
        }
    }

    private void dessinerNom(Canvas c, int i, float op, float cx, float basBarre) {
        float yNom = basBarre + Echelle.px(ECART_NOM) - nom.ascent();
        float demi = nom.measureText(NOMS[i]) / 2f;
        float xNom = Math.min(cx, getWidth() - Echelle.px(MARGE_COTE) * 0.5f - demi);
        nom.setAlpha(Math.round(255 * op));
        Ombre.large(nom, NOM, op);
        c.drawText(NOMS[i], xNom, yNom, nom);
        Ombre.serree(nom, op);
        c.drawText(NOMS[i], xNom, yNom, nom);
        nom.setAlpha(255);
    }

    // ------------------------------------------------------------------ icônes d'état cuites (une fois)

    private Ombre.Cuite cuiteDistance() {
        if (cuiteDistance == null) cuiteDistance = cuire(R.drawable.picto_distance);
        return cuiteDistance;
    }

    private Ombre.Cuite cuiteCasque() {
        if (cuiteCasque == null) cuiteCasque = cuire(R.drawable.picto_casque);
        return cuiteCasque;
    }

    private Ombre.Cuite cuire(int id) {
        final Drawable d = getContext().getDrawable(id);
        int cote = Echelle.ipx(ICONE_ETAT);
        return Ombre.cuire(cote, ICONE_ETAT, (cv, n) -> {
            if (d == null) return;
            int m = Math.round(n * 0.04f);
            d.setBounds(m, m, n - m, n - m);
            d.draw(cv);
        });
    }

    private Ombre.Cuite cuiteWifi() {
        int cle = wifiConnecte ? wifiBarres : -1;
        Ombre.Cuite cuite = cuitesWifi.get(cle);
        if (cuite == null) {
            final boolean co = wifiConnecte;
            final int b = wifiBarres;
            cuite = Ombre.cuire(Echelle.ipx(ICONE_ETAT), ICONE_ETAT, (cv, n) -> Pictos.wifi(cv, 0, 0, n, co, b, 255));
            cuitesWifi.put(cle, cuite);
        }
        return cuite;
    }
}
