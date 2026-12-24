package io.github.choulio0.tvaccueil;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.KeyEvent;

import org.json.JSONObject;

import java.util.HashMap;
import java.util.Map;

/**
 * Popup Météo : le temps maintenant, puis une ligne par jour (ciel, risque de pluie, plus chaud, plus froid).
 * La ville se choisit depuis un téléphone. Sans ville : comment la choisir, et l'appli Weather comme avant.
 */
final class PopupMeteo extends PopupListe {
    interface Actions {
        void choisirVille();

        void ouvrirWeather();
    }

    private static final float JOUR = 68, SOURCE = 48, PICTO = 40;

    private final TextPaint nom, ciel, pluie, max, min, source;
    private final Paint trait = Dessin.remplissage();
    private final Map<Integer, Drawable> pictos = new HashMap<>();
    private Actions actions;
    private Previsions previsions;

    PopupMeteo(Context c, Typeface normal, Typeface semiGras) {
        super(c, normal, semiGras);
        largeurPanneau = 820;
        nom = texte(semiGras, 26, 255);
        ciel = texte(normal, 26, 204);
        pluie = aDroite(texte(normal, 22, 150));
        max = aDroite(texte(semiGras, 26, 255));
        min = aDroite(texte(normal, 26, 150));
        source = texte(normal, 20, 150);
        trait.setColor(Color.argb(26, 255, 255, 255));
    }

    private static TextPaint aDroite(TextPaint p) {
        p.setTextAlign(Paint.Align.RIGHT);
        p.setFontFeatureSettings("tnum");
        return p;
    }

    void setActions(Actions a) {
        actions = a;
    }

    /** La météo vient d'être relue. */
    void meteoLue() {
        if (estOuverte()) majContenu();
    }

    @Override
    protected void remplir() {
        JSONObject ville = Reglages.ville(getContext());
        previsions = Meteo.previsions(getContext());
        surTitre = ville == null ? "Météo" : ville.optString("ville");
        if (previsions != null) {
            titre = previsions.degres + "° · " + Previsions.ciel(previsions.code);
            sousTitre = "Ressenti " + previsions.ressenti + "° · Vent " + previsions.vent + " km/h";
            return;
        }
        titre = ville == null ? "Aucune ville choisie" : "Météo indisponible";
        sousTitre = ville == null ? "Choisis-la depuis un téléphone pour voir les prévisions ici."
                : "Pas de réponse d'Internet. La TV réessaie toute seule.";
        if (ville == null) ajouterBouton("Choisir ma ville", () -> actions.choisirVille());
        if (getContext().getPackageManager().getLeanbackLaunchIntentForPackage(Meteo.PAQUET) != null
                || getContext().getPackageManager().getLaunchIntentForPackage(Meteo.PAQUET) != null) {
            ajouterBouton("Ouvrir Weather", () -> actions.ouvrirWeather());
        }
    }

    @Override
    protected float hauteurLibre() {
        return previsions == null ? 0 : previsions.jours.size() * JOUR + SOURCE;
    }

    @Override
    protected void dessinerLibre(Canvas c, float x, float haut, float droite) {
        float h = Echelle.px(JOUR), cote = Echelle.px(PICTO);
        for (Previsions.Jour j : previsions.jours) {
            c.drawRect(x, haut, droite, haut + Echelle.px(1.5f), trait);
            float milieu = haut + h / 2f;
            ecrire(c, j.nom, nom, x, milieu);
            Drawable d = pictos.computeIfAbsent(Meteo.icone(j.code, true), id -> getContext().getDrawable(id));
            float xi = x + Echelle.px(170), yi = milieu - cote / 2f;
            d.setBounds(Math.round(xi), Math.round(yi), Math.round(xi + cote), Math.round(yi + cote));
            d.draw(c);
            float xc = x + Echelle.px(230), xp = droite - Echelle.px(152);
            String p = j.pluie < 0 ? "" : "Pluie " + j.pluie + " %";
            float place = xp - pluie.measureText(p) - Echelle.px(16) - xc;
            ecrire(c, TextUtils.ellipsize(Previsions.ciel(j.code), ciel, place, TextUtils.TruncateAt.END).toString(),
                    ciel, xc, milieu);
            ecrire(c, p, pluie, xp, milieu);
            ecrire(c, j.max + "°", max, droite - Echelle.px(76), milieu);
            ecrire(c, j.min + "°", min, droite, milieu);
            haut += h;
        }
        ecrire(c, "Données : Open-Meteo", source, x, haut + Echelle.px(SOURCE - 14));
    }

    private static void ecrire(Canvas c, String s, TextPaint p, float x, float milieu) {
        c.drawText(s, x, milieu - (p.ascent() + p.descent()) / 2f, p);
    }

    @Override
    boolean touche(KeyEvent e) {
        // Rien à choisir dans les prévisions : OK referme.
        if (previsions != null && Touches.estOk(e.getKeyCode())) {
            if (e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) fermer();
            return true;
        }
        return super.touche(e);
    }
}
