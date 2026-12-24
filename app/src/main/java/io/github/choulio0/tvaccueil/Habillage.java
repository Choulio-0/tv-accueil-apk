package io.github.choulio0.tvaccueil;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.SystemClock;
import android.util.SparseArray;

/**
 * L'habit des fêtes. Les tuiles des applis, dessinées par-dessus l'icône : Noël : neige sur le dessus, guirlande en bas,
 * et pour celle en focus un bord en sucre d'orge et un bonnet. Nouvel An : bord doré, étoiles, et un chapeau de fête.
 * Le même habit va sur le reste de l'accueil : popups, rangée du haut, « Qui regarde ? », heure, barre de volume.
 * Ce qui grandit avec le focus est dessiné une seule fois, puis posé comme une image : recalculer ces formes à chaque
 * image de l'animation faisait saccader la navigation.
 */
final class Habillage {
    /** La fête en cours (donnée par l'accueil, l'écran de veille et la barre de volume), Fete.AUCUNE le reste de l'année. */
    static int fete = Fete.AUCUNE;
    /** Les lumières changent à ce rythme (ms) : lent, pour ne pas redessiner sans arrêt. */
    static final long CLIGNOTE = 700;

    static final int OR = 0xFFFFD27A;
    private static final int ROUGE = 0xFFD6263A, VERT = 0xFF38B26B, BLEU = 0xFF5AA9FF, NEIGE = 0xFFF6FAFF;
    private static final int[] AMPOULES = {ROUGE, OR, VERT, BLEU};
    private static final int[] COULEURS_AN = {OR, Color.WHITE, 0xFFFFB347};

    private static final Paint plein = Dessin.remplissage();
    private static final Paint trait = Dessin.trait();
    private static final Path chemin = new Path();
    private static final RectF o = new RectF();
    /** Les morceaux déjà dessinés (voir poser). */
    private static final int GUIRLANDE = 0, NEIGE_POSEE = 1, SUCRE = 2, ETOILE = 3;
    private static final SparseArray<Bitmap> images = new SparseArray<>();
    private static final Paint image = new Paint(Paint.FILTER_BITMAP_FLAG);
    private static final RectF place = new RectF();
    /** La taille à laquelle ils sont dessinés : une tuile en focus. */
    private static final float MODELE = 240;

    private Habillage() {
    }

    /** La place que prend le chapeau au-dessus d'une tuile de ce côté : le nom et le menu montent d'autant. */
    static float chapeau(float cote) {
        return fete == Fete.AUCUNE ? 0 : cote * 0.34f;
    }

    /** La couleur des carrés de « Toutes les applis ». */
    static int carre(int i) {
        return fete == Fete.NOEL ? AMPOULES[i % 4] : COULEURS_AN[i % 3];
    }

    /** Une tuile déjà dessinée dans r. t : 0 (normale) à 1 (en focus). graine : pour varier d'une tuile à l'autre. */
    static void tuile(Canvas c, RectF r, float rayon, float t, int graine) {
        if (fete == Fete.AUCUNE) return;
        float u = Math.min(r.width(), r.height());
        if (u < 1) return;
        int temps = (int) (SystemClock.uptimeMillis() / CLIGNOTE);
        graine &= 0xFFFF;
        if (fete == Fete.NOEL) {
            // 8 px sur une tuile ou une carte en focus.
            if (t > 0.01f) sucreDorge(c, r, rayon, t, r.width() > 1.2f * r.height() ? 0.05f : 0.036f);
            poser(c, r, rayon, u, GUIRLANDE, (temps + graine) % 2, 255);
            poser(c, r, rayon, u, NEIGE_POSEE, graine % 4, 255);
        } else {
            bordDore(c, r, rayon, t);
            etoiles(c, r, u, temps + graine);
        }
    }

    // ---------------------------------------------------------------- Noël

    /** Le bord rayé, qui apparaît avec t. epaisseur : sa part de la tuile. */
    private static void sucreDorge(Canvas c, RectF r, float rayon, float t, float epaisseur) {
        poser(c, r, rayon, Math.min(r.width(), r.height()), SUCRE, Math.round(250 * epaisseur),
                Math.round(255 * Math.min(1, t)));
    }

    private static void peindreSucre(Canvas c, RectF r, float rayon, float e) {
        float d = e / 2f, raie = 0.09f * Math.min(r.width(), r.height());
        trait.setStrokeWidth(e);
        trait.setColor(Color.WHITE);
        c.drawRoundRect(r.left + d, r.top + d, r.right - d, r.bottom - d, rayon - d, rayon - d, trait);
        trait.setColor(ROUGE);
        trait.setPathEffect(new DashPathEffect(new float[]{raie, raie}, 0));
        c.drawRoundRect(r.left + d, r.top + d, r.right - d, r.bottom - d, rayon - d, rayon - d, trait);
        trait.setPathEffect(null);
    }

    /**
     * Pose un morceau de l'habit sur la tuile r, comme une image. Il est dessiné la première fois, en grand (MODELE),
     * pour chaque forme de tuile (proportions, coins) et chaque variante.
     */
    private static void poser(Canvas c, RectF r, float rayon, float u, int genre, int variante, int opacite) {
        final float marge = 0.12f;
        float l = r.width() / u, h = r.height() / u;
        // Les coins au cinquantième près : ils changent un peu pendant que la tuile grandit.
        int coins = genre == NEIGE_POSEE || genre == SUCRE ? Math.round(50 * rayon / u) : 0;
        float haut = genre == GUIRLANDE ? h - 0.2f : -marge;
        float bas = genre == NEIGE_POSEE ? 0.55f : h + marge;
        int cle = (((fete * 8 + genre) * 64 + variante) * 64 + coins) * 256 + Math.min(255, Math.round(20 * l / h));
        Bitmap b = images.get(cle);
        if (b == null) {
            float m = Echelle.px(MODELE);
            b = Bitmap.createBitmap(Math.max(1, Math.round((l + 2 * marge) * m)), Math.max(1, Math.round((bas - haut) * m)),
                    Bitmap.Config.ARGB_8888);
            Canvas k = new Canvas(b);
            k.translate(marge * m, -haut * m);
            place.set(0, 0, l * m, h * m);
            float coin = coins / 50f * m;
            if (genre == GUIRLANDE) guirlande(k, place, m, variante);
            else if (genre == NEIGE_POSEE) neige(k, place, coin, m, variante);
            else if (genre == SUCRE) peindreSucre(k, place, coin, variante / 250f * m);
            else if (genre == ETOILE) {
                plein.setColor(COULEURS_AN[variante]);
                etoile(k, m / 2f, m / 2f, m / 2f, plein);
            }
            // Pour rester net sur les petites tuiles.
            b.setHasMipMap(true);
            images.put(cle, b);
        }
        place.set(r.left - marge * u, r.top + haut * u, r.right + marge * u, r.top + bas * u);
        image.setAlpha(opacite);
        c.drawBitmap(b, null, place, image);
    }

    /** Un fil le long du bas de la tuile. */
    private static void guirlande(Canvas c, RectF r, float u, int temps) {
        fil(c, r.left + 0.1f * u, r.right - 0.1f * u, r.bottom - 0.07f * u, 0.07f * u, 0.038f * u, temps);
    }

    /** Un fil qui pend entre deux points, et des ampoules (rayon donné) qui s'allument une sur deux. */
    private static void fil(Canvas c, float g, float d, float y, float creux, float ampoule, int temps) {
        int[] couleurs = fete == Fete.NOEL ? AMPOULES : COULEURS_AN;
        trait.setStrokeWidth(Math.max(1, 0.37f * ampoule));
        trait.setColor(fete == Fete.NOEL ? 0xFF1E3B2C : 0xFF6B5530);
        chemin.reset();
        chemin.moveTo(g, y);
        chemin.quadTo((g + d) / 2f, y + 2 * creux, d, y);
        c.drawPath(chemin, trait);
        int n = Math.max(3, Math.round((d - g) / (5.3f * ampoule)));
        for (int i = 0; i <= n; i++) {
            float k = i / (float) n, x = Dessin.mix(g, d, k), ya = y + 4 * creux * k * (1 - k) + 0.65f * ampoule;
            int couleur = couleurs[i % couleurs.length];
            boolean allumee = (i + temps) % 2 == 0;
            if (allumee) {
                plein.setColor(couleur & 0x00FFFFFF | 0x60000000);
                c.drawCircle(x, ya, 2 * ampoule, plein);
            }
            plein.setColor(allumee ? couleur : assombrir(couleur));
            c.drawCircle(x, ya, ampoule, plein);
        }
    }

    /** La grande guirlande tout en haut de l'écran. */
    static void guirlandeDuHaut(Canvas c, float largeur, int temps) {
        int boucles = 6;
        for (int i = 0; i < boucles; i++) {
            fil(c, largeur * i / boucles, largeur * (i + 1) / boucles, -Echelle.px(2), Echelle.px(24), Echelle.px(6),
                    temps + i);
        }
    }

    /** Un panneau (popup, menu, rangée du haut, barre de volume) : neige ou bord doré, et une guirlande en bas. */
    static void panneau(Canvas c, RectF r, float rayon, float opacite, boolean guirlande) {
        if (fete == Fete.AUCUNE || opacite < 0.02f) return;
        float u = Math.min(Echelle.px(110), Math.min(r.width(), r.height()));
        int sauve = opacite > 0.99f ? c.save() : c.saveLayerAlpha(r.left - u, r.top - u, r.right + u, r.bottom + u,
                Math.round(255 * opacite));
        int temps = (int) (SystemClock.uptimeMillis() / CLIGNOTE);
        if (fete == Fete.NOEL) neige(c, r, rayon, u, 5);
        else bordDore(c, r, rayon, 0);
        if (guirlande) fil(c, r.left + rayon * 0.8f, r.right - rayon * 0.8f, r.bottom - 0.02f * u, 0.05f * u,
                0.045f * u, temps);
        if (fete == Fete.NOUVEL_AN) etoiles(c, r, u * 1.4f, temps);
        c.restoreToCount(sauve);
    }

    /** Le bord de ce qui a le focus : sucre d'orge ou doré. */
    static void bord(Canvas c, RectF r, float rayon, float t) {
        if (fete == Fete.AUCUNE || t <= 0.01f) return;
        if (fete == Fete.NOEL) sucreDorge(c, r, rayon, t, Echelle.px(8) / Math.min(r.width(), r.height()));
        else bordDore(c, r, rayon, t);
    }

    private static int assombrir(int c) {
        return Color.rgb(Color.red(c) * 5 / 10, Color.green(c) * 5 / 10, Color.blue(c) * 5 / 10);
    }

    /** La neige posée sur le dessus, qui suit les coins et coule un peu, jamais pareil d'une tuile à l'autre. */
    private static void neige(Canvas c, RectF r, float rayon, float u, int graine) {
        plein.setColor(0xFFBFD2EC);
        calotte(r, rayon, u, graine, 0.018f * u);
        c.drawPath(chemin, plein);
        plein.setColor(NEIGE);
        calotte(r, rayon, u, graine, 0);
        c.drawPath(chemin, plein);
    }

    private static void calotte(RectF r, float rayon, float u, int graine, float plus) {
        float e = 0.02f * u, haut = r.top - 0.055f * u, coin = rayon + e;
        float bas = r.top + rayon * 0.75f + plus;
        chemin.reset();
        chemin.moveTo(r.left - e, bas);
        o.set(r.left - e, haut, r.left - e + 2 * coin, haut + 2 * coin);
        chemin.arcTo(o, 180, 90);
        o.set(r.right + e - 2 * coin, haut, r.right + e, haut + 2 * coin);
        chemin.arcTo(o, 270, 90);
        chemin.lineTo(r.right + e, bas);
        int n = Math.max(4, Math.round(r.width() / (0.2f * u)));
        float pas = (r.width() + 2 * e) / n, x = r.right + e, y = bas;
        for (int i = 0; i < n; i++) {
            // Des coulures longues ou courtes ; entre deux, la neige remonte vers le bord du haut.
            float coule = (0.05f + 0.045f * ((graine + i * 7) % 4)) * u + plus;
            float ySuite = i == n - 1 ? bas : r.top + 0.055f * u + plus;
            chemin.cubicTo(x, y + coule, x - pas, ySuite + coule, x - pas, ySuite);
            x -= pas;
            y = ySuite;
        }
        chemin.close();
    }

    // ---------------------------------------------------------------- Nouvel An

    private static void bordDore(Canvas c, RectF r, float rayon, float t) {
        float e = Echelle.px(Dessin.mix(2.5f, 6, t)), d = e / 2f;
        trait.setStrokeWidth(e);
        trait.setColor(OR);
        c.drawRoundRect(r.left + d, r.top + d, r.right - d, r.bottom - d, rayon - d, rayon - d, trait);
    }

    /** Trois étoiles aux coins, qui brillent chacune à leur tour. */
    private static void etoiles(Canvas c, RectF r, float u, int temps) {
        for (int i = 0; i < 3; i++) {
            float taille = u * ((i + temps) % 3 == 0 ? 0.17f : 0.09f);
            float x = i == 0 ? r.right - 0.06f * u : i == 1 ? r.left + 0.08f * u : r.right - 0.16f * u;
            float y = i == 0 ? r.top + 0.08f * u : r.bottom - (i == 1 ? 0.1f : 0.02f) * u;
            o.set(x - taille, y - taille, x + taille, y + taille);
            poser(c, o, 0, 2 * taille, ETOILE, i, 255);
        }
    }

    /** Une étoile à quatre branches. */
    static void etoile(Canvas c, float x, float y, float rayon, Paint p) {
        chemin.reset();
        chemin.moveTo(x, y - rayon);
        chemin.quadTo(x, y, x + rayon, y);
        chemin.quadTo(x, y, x, y + rayon);
        chemin.quadTo(x, y, x - rayon, y);
        chemin.quadTo(x, y, x, y - rayon);
        chemin.close();
        c.drawPath(chemin, p);
    }

    // ---------------------------------------------------------------- les chapeaux

    /**
     * Le bonnet ou le chapeau, penché sur le coin en haut à gauche ; il pousse avec la tuile.
     * Pas sur « Toutes les applis » : il n'y a pas la place au-dessus.
     */
    static void coiffer(Canvas c, RectF r, float t) {
        if (fete == Fete.AUCUNE || t <= 0.05f) return;
        float u = Math.min(r.width(), r.height());
        c.save();
        c.translate(r.left + 0.16f * u, r.top + 0.05f * u);
        c.rotate(-24);
        float k = 0.46f * u * t;
        // Le bout du bonnet retombe vers l'extérieur, pour ne pas cacher l'icône.
        c.scale(fete == Fete.NOEL ? -k : k, k);
        int cle = -fete;
        Bitmap b = images.get(cle);
        if (b == null) {
            float m = Echelle.px(140);
            b = Bitmap.createBitmap(Math.round(1.6f * m), Math.round(1.5f * m), Bitmap.Config.ARGB_8888);
            Canvas dessin = new Canvas(b);
            dessin.scale(m, m);
            dessin.translate(0.6f, 1.3f);
            if (fete == Fete.NOEL) bonnet(dessin);
            else cone(dessin);
            b.setHasMipMap(true);
            images.put(cle, b);
        }
        place.set(-0.6f, -1.3f, 1, 0.2f);
        image.setAlpha(255);
        c.drawBitmap(b, null, place, image);
        c.restore();
    }

    /** Le même, sur le coin en haut à droite (l'heure : le bonjour est au-dessus de l'autre coin). */
    static void coifferADroite(Canvas c, RectF r) {
        c.save();
        c.scale(-1, 1, r.centerX(), 0);
        coiffer(c, r, 1);
        c.restore();
    }

    /** Dessiné dans un repère où la largeur du chapeau vaut environ 1. */
    static void bonnet(Canvas c) {
        chemin.reset();
        chemin.moveTo(-0.44f, -0.08f);
        chemin.cubicTo(-0.4f, -0.5f, -0.12f, -0.88f, 0.2f, -0.86f);
        chemin.cubicTo(0.5f, -0.84f, 0.74f, -0.6f, 0.78f, -0.3f);
        chemin.cubicTo(0.66f, -0.46f, 0.54f, -0.52f, 0.4f, -0.48f);
        chemin.cubicTo(0.46f, -0.34f, 0.46f, -0.2f, 0.44f, -0.08f);
        chemin.close();
        plein.setColor(ROUGE);
        c.drawPath(chemin, plein);
        plein.setColor(NEIGE);
        c.drawRoundRect(-0.54f, -0.18f, 0.54f, 0.1f, 0.14f, 0.14f, plein);
        c.drawCircle(0.78f, -0.26f, 0.14f, plein);
    }

    private static void cone(Canvas c) {
        int bandes = 5;
        for (int i = 0; i < bandes; i++) {
            float a = i / (float) bandes, b = (i + 1) / (float) bandes;
            chemin.reset();
            chemin.moveTo(-0.38f * (1 - a), -a);
            chemin.lineTo(0.38f * (1 - a), -a);
            chemin.lineTo(0.38f * (1 - b), -b);
            chemin.lineTo(-0.38f * (1 - b), -b);
            chemin.close();
            plein.setColor(i % 2 == 0 ? 0xFF6C5CE7 : OR);
            c.drawPath(chemin, plein);
        }
        plein.setColor(Color.WHITE);
        etoile(c, 0, -1f, 0.24f, plein);
    }
}
