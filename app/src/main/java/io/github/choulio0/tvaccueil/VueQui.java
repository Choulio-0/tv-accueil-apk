package io.github.choulio0.tvaccueil;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.text.TextPaint;

import java.util.ArrayList;
import java.util.List;

/**
 * « Qui regarde ? » : après l'intro au démarrage de la TV, à chaque sortie de veille, et par le bouton
 * « Changer de profil » de la rangée du haut. Sur le fond d'écran voilé : titre de 56 px centré, les profils en
 * grands ronds (photo, sinon initiale sur une couleur douce) avec le prénom dessous. Le profil en focus est plus
 * grand (296 px, bord blanc de 6 px) que les autres (220 px). Le focus démarre sur le profil de la TV ;
 * Retour garde ce profil. En bas : où les profils se créent et se modifient.
 */
final class VueQui extends VueAnimee {
    interface Choix {
        void choisi(Profils.Profil p);

        /** Le focus passe sur ce profil (sans OK) : l'accueil montre son fond derrière. */
        void focus(Profils.Profil p);

        void fermee();
    }

    private static final float GRAND = 296, PETIT = 220, ECART = 120, ECART_TITRE = 88, ECART_NOM = 28;

    private final List<Profils.Profil> profils = new ArrayList<>();
    private final List<Bitmap> photos = new ArrayList<>();
    private final List<Ressort> tailles = new ArrayList<>();
    private final Ressort ouverture = new Ressort(0, 0.002f);
    private final Ressort resistance = new Ressort(0, 0.5f);
    private int focus;
    private boolean ouverte;
    boolean animationsReduites;
    private Choix choix;

    private final TextPaint titre, nomNormal, nomGras, bas;
    private final Paint rond = Dessin.remplissage();
    private final Paint initiale = Dessin.remplissage();
    private final Paint bord = Dessin.trait();
    private final Paint ombre = Dessin.remplissage();
    private final Paint voile = Dessin.remplissage();
    private final android.graphics.RectF habit = new android.graphics.RectF(); // FETES

    VueQui(Context c, Typeface normal, Typeface semiGras) {
        super(c);
        setFocusable(false);
        setVisibility(GONE);
        titre = Dessin.texte(semiGras, 56);
        titre.setTextAlign(Paint.Align.CENTER);
        titre.setLetterSpacing(-0.02f);
        nomNormal = Dessin.texte(normal, 32);
        nomNormal.setTextAlign(Paint.Align.CENTER);
        nomGras = Dessin.texte(semiGras, 40);
        nomGras.setTextAlign(Paint.Align.CENTER);
        bas = Dessin.texte(normal, 24);
        bas.setTextAlign(Paint.Align.CENTER);
        bas.setColor(0xFFC3C7D2);
        initiale.setTypeface(semiGras);
    }

    void setChoix(Choix c) {
        choix = c;
    }

    boolean estOuverte() {
        return ouverte;
    }

    /** Ouvre l'écran, le focus sur le profil de la TV. */
    void ouvrir() {
        Context c = getContext();
        profils.clear();
        photos.clear();
        tailles.clear();
        profils.addAll(Profils.liste(c));
        Profils.Profil courant = Profils.courant(c);
        focus = 0;
        for (int i = 0; i < profils.size(); i++) {
            Profils.Profil p = profils.get(i);
            if (courant != null && p.id.equals(courant.id)) focus = i;
            photos.add(Profils.photo(c, p, Echelle.ipx(268)));
        }
        for (int i = 0; i < profils.size(); i++) tailles.add(new Ressort(i == focus ? 1 : 0, 0.001f));
        ouverte = true;
        setVisibility(VISIBLE);
        ouverture.cible = 1;
        lancer();
    }

    /** Ferme sans changer de profil (Retour). */
    void fermer() {
        if (!ouverte) return;
        ouverte = false;
        ouverture.cible = 0;
        lancer();
        if (choix != null) choix.fermee();
    }

    void deplacer(int sens) {
        int suivant = focus + sens;
        if (suivant < 0 || suivant >= profils.size()) {
            resistance.vitesse += Echelle.px(700) * sens;
            resistance.cible = 0;
            lancer();
            return;
        }
        tailles.get(focus).cible = 0;
        focus = suivant;
        tailles.get(focus).cible = 1;
        lancer();
        if (choix != null) choix.focus(profils.get(focus));
    }

    /** OK : la TV passe sur le profil en focus, et l'écran se ferme. */
    void valider() {
        if (!ouverte || profils.isEmpty()) return;
        Profils.Profil p = profils.get(focus);
        ouverte = false;
        ouverture.cible = 0;
        lancer();
        if (choix != null) {
            choix.choisi(p);
            choix.fermee();
        }
    }

    @Override
    protected void onDraw(Canvas c) {
        float dt = pas();
        boolean bouge = ouverture.avancer(dt, animationsReduites);
        bouge |= resistance.avancer(dt, animationsReduites);
        for (Ressort r : tailles) bouge |= r.avancer(dt, animationsReduites);

        float t = Math.max(0, Math.min(1, ouverture.valeur));
        if (t <= 0.005f && !ouverte) {
            setVisibility(GONE);
            arreter();
            // Libère les photos (gardées dans le cache de Profils).
            photos.clear();
            return;
        }
        int a = Math.round(255 * t);
        int w = getWidth(), h = getHeight();

        // Le voile sur le fond d'écran (maquette : noir bleuté à 62 %).
        voile.setColor(Color.argb(Math.round(0.62f * a), 10, 12, 18));
        c.drawRect(0, 0, w, h, voile);

        // Hauteurs : titre, 88 px, ronds (296), 28 px, prénom.
        Paint.FontMetrics ft = titre.getFontMetrics();
        float hTitre = ft.descent - ft.ascent;
        float hNom = Echelle.px(40) * 1.2f;
        float total = hTitre + Echelle.px(ECART_TITRE) + Echelle.px(GRAND) + Echelle.px(ECART_NOM) + hNom;
        // Un léger glissement vers le haut à l'ouverture.
        float y0 = (h - total) / 2f + (1 - t) * Echelle.px(24);

        titre.setAlpha(a);
        Ombre.serree(titre, t);
        c.drawText("Qui regarde ?", w / 2f, y0 - ft.ascent, titre);

        float cy = y0 + hTitre + Echelle.px(ECART_TITRE) + Echelle.px(GRAND) / 2f;
        float largeur = Echelle.px(ECART) * Math.max(0, profils.size() - 1);
        for (Ressort r : tailles) largeur += taille(r);
        float x = (w - largeur) / 2f + resistance.valeur * 0.35f;
        for (int i = 0; i < profils.size(); i++) {
            float d = taille(tailles.get(i));
            float f = Math.max(0, Math.min(1, tailles.get(i).valeur));
            dessinerProfil(c, i, x + d / 2f, cy, d, f, a);
            x += d + Echelle.px(ECART);
        }

        bas.setAlpha(Math.round(a * 0.95f));
        Ombre.serree(bas, t);
        c.drawText("Les profils se créent et se modifient dans l'appli Télécommande ou depuis un téléphone", w / 2f,
                h - Echelle.px(54) - bas.getFontMetrics().descent, bas);

        if (bouge) postInvalidateOnAnimation();
        else arreter();
    }

    private static float taille(Ressort r) {
        return Dessin.mix(Echelle.px(PETIT), Echelle.px(GRAND), Math.max(0, Math.min(1, r.valeur)));
    }

    private void dessinerProfil(Canvas c, int i, float cx, float cy, float d, float f, int a) {
        Profils.Profil p = profils.get(i);
        float rayon = d / 2f;
        // L'ombre douce sous le profil en focus (0 24px 48px, noir à 45 %).
        if (f > 0.01f) {
            ombre.setColor(Color.argb(Math.round(a * f), 14, 16, 22));
            ombre.setShadowLayer(Echelle.px(48) * f + 0.01f, 0, Echelle.px(24) * f,
                    Color.argb(Math.round(115 * f * a / 255f), 0, 0, 0));
            c.drawCircle(cx, cy, rayon - Echelle.px(4), ombre);
        }
        // Le rond : la photo laisse 8 px de marge à l'intérieur du bord blanc de 6 px (en focus).
        float ep = Dessin.mix(Echelle.px(2), Echelle.px(6), f);
        float marge = Echelle.px(8) * f;
        Profils.dessinerRond(c, p, i < photos.size() ? photos.get(i) : null, cx, cy, rayon - ep - marge, a, rond,
                initiale);
        bord.setStrokeWidth(ep);
        bord.setColor(Color.argb(Math.round(a * Dessin.mix(0.18f, 1f, f)), 255, 255, 255));
        c.drawCircle(cx, cy, rayon - ep / 2f, bord);
        // FETES {
        habit.set(cx - rayon, cy - rayon, cx + rayon, cy + rayon);
        Habillage.bord(c, habit, rayon, f * a / 255f);
        // Un peu rentré, pour que le chapeau touche le rond.
        habit.inset(0.12f * d, 0.12f * d);
        Habillage.coiffer(c, habit, f * a / 255f);
        // FETES }

        // Le prénom : 40 px semi-gras en focus, 32 px gris clair sinon.
        TextPaint n = f > 0.5f ? nomGras : nomNormal;
        n.setTextSize(Dessin.mix(Echelle.px(32), Echelle.px(40), f));
        int gris = Math.round(Dessin.mix(0xD6, 0xFF, f));
        n.setColor(Color.argb(a, gris, Math.round(Dessin.mix(0xD9, 0xFF, f)), Math.round(Dessin.mix(0xE1, 0xFF, f))));
        Ombre.serree(n, a / 255f);
        float yNom = cy + Echelle.px(GRAND) / 2f + Echelle.px(ECART_NOM) - n.ascent();
        // Le prénom suit le bas du rond (les petits ronds sont centrés sur la même ligne).
        yNom -= (Echelle.px(GRAND) - d) / 2f;
        c.drawText(p.prenom, cx, yNom, n);
    }
}
