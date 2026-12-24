package io.github.choulio0.tvaccueil;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.text.TextPaint;
import android.view.animation.AnimationUtils;

import java.util.Random;

/**
 * Le décor des fêtes, entre le fond d'écran et le reste (accueil et écran de veille). Noël : la neige tombe et le
 * traîneau passe de temps en temps. Nouvel An : paillettes, feux d'artifice, compte à rebours de la dernière minute.
 * Léger, car chaque image redessine tout l'écran : 30 images par seconde, 20 si la TV ne suit pas ; peu de points, rien de
 * créé pendant l'animation ; rien du tout hors des fêtes. En animations réduites, seuls la guirlande du haut et le compte
 * à rebours restent.
 */
final class VueFete extends VueAnimee {
    private static final int FLOCONS = 20, ETINCELLES = 160, GERBE = 28;
    private static final float TRAINEAU_L = 560, TRAINEAU_H = 170, TRAINEAU_DUREE = 12, TRAINEAU_TOUTES_LES = 40;
    private static final int[] FEUX = {Habillage.OR, 0xFFFF6B81, 0xFF7FD1FF, 0xFFB79CFF, 0xFF8CF0B4, Color.WHITE};

    /** Quand dessiner l'image suivante, et de combien de temps le décor avance à chaque image. */
    static final class Rythme {
        /**
         * L'attente (ms) avant l'image suivante. Choisie pour tomber entre deux rafraîchissements de l'écran (60 ou
         * 50 Hz), jamais dessus : les images sont alors toutes espacées pareil (2 ou 3), sinon ça saccade.
         */
        static final long NORMALE = 24, LENTE = 40;
        long attente = NORMALE;
        private long derniere;
        private int images;
        private float moyenne = 1f / 30f;

        /** Le temps (s) depuis l'image précédente. maintenant : l'heure de l'écran (ms), pas celle du dessin. */
        float image(long maintenant) {
            float dt = Math.min(0.1f, (maintenant - derniere) / 1000f);
            derniere = maintenant;
            // Les premières secondes ne comptent pas : l'accueil charge encore ses icônes.
            if (++images > 90) moyenne += (dt - moyenne) * 0.03f;
            // La TV ne suit pas : mieux vaut 20 images régulières.
            if (moyenne > 0.045f) attente = LENTE;
            return dt;
        }
    }

    private final Random hasard = new Random();
    private final Paint image = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint trait = Dessin.trait();
    private final TextPaint grand, moyen;
    private final RectF r = new RectF();
    private final Runnable suite = this::invalidate;

    private int fete = Fete.AUCUNE;
    private boolean reduites, enMarche, pause;
    private float temps;
    private final Rythme rythme = new Rythme();

    /** La neige ou les paillettes : place (0 à 1 en largeur, px en hauteur), taille, phase du balancement. */
    private final float[] fx = new float[FLOCONS], fy = new float[FLOCONS], ft = new float[FLOCONS],
            fp = new float[FLOCONS];
    private Bitmap flocon, traineau;
    /** La guirlande du haut : une image pour chaque moitié de ses lumières. */
    private final Bitmap[] guirlandes = new Bitmap[2];

    /** Les étincelles : un anneau, la plus vieille laisse sa place. */
    private final float[] ex = new float[ETINCELLES], ey = new float[ETINCELLES], evx = new float[ETINCELLES],
            evy = new float[ETINCELLES], reste = new float[ETINCELLES], vie = new float[ETINCELLES];
    private final int[] couleur = new int[ETINCELLES];
    private int prochaine;
    /** La fusée qui monte (vitesse 0 = aucune), et le temps avant la suivante. */
    private float fuseeX, fuseeY, fuseeV, attente;

    VueFete(Context c, Typeface normal, Typeface semiGras) {
        super(c);
        grand = Dessin.texte(semiGras, 300);
        moyen = Dessin.texte(normal, 84);
        grand.setTextAlign(Paint.Align.CENTER);
        moyen.setTextAlign(Paint.Align.CENTER);
        grand.setFontFeatureSettings("tnum");
        grand.setLetterSpacing(-0.03f);
        Ombre.large(grand, 300, 1f);
        Ombre.large(moyen, 84, 1f);
        trait.setStrokeCap(Paint.Cap.ROUND);
    }

    /** 20 images par seconde dès le départ, devant une vue longue à redessiner. */
    VueFete lente() {
        rythme.attente = Rythme.LENTE;
        return this;
    }

    /** Lance le décor de cette fête, ou l'enlève. Sans effet s'il tourne déjà. */
    void demarrer(int f, boolean animationsReduites) {
        if (enMarche && f == fete && animationsReduites == reduites) {
            // Le compte à rebours commence peut-être, alors que rien ne bougeait (animations réduites).
            if (reduites) invalidate();
            return;
        }
        reduites = animationsReduites;
        enMarche = f != Fete.AUCUNE;
        if (f != fete) {
            fete = f;
            guirlandes[0] = guirlandes[1] = null;
            temps = 0;
            attente = 0.5f;
            fuseeV = 0;
            java.util.Arrays.fill(reste, 0);
            flocon = f == Fete.NOEL ? dessinerFlocon() : f == Fete.NOUVEL_AN ? dessinerPaillette() : null;
            traineau = f == Fete.NOEL ? dessinerTraineau() : null;
            for (int i = 0; i < FLOCONS; i++) {
                fx[i] = hasard.nextFloat();
                fy[i] = hasard.nextFloat() * Echelle.px(1080);
                ft[i] = 0.3f + 0.7f * hasard.nextFloat() * hasard.nextFloat();
                fp[i] = hasard.nextFloat() * 6.28f;
            }
        }
        lancer();
    }

    /** L'accueil n'est plus à l'écran. */
    void arreterDecor() {
        enMarche = false;
        removeCallbacks(suite);
        arreter();
    }

    /** Sous « Toutes les applis », on ne voit presque rien : le décor s'arrête pour laisser la place. */
    void setPause(boolean p) {
        if (p == pause) return;
        pause = p;
        lancer();
    }

    @Override
    protected void onDraw(Canvas c) {
        if (fete == Fete.AUCUNE) return;
        float dt = rythme.image(AnimationUtils.currentAnimationTimeMillis());
        long minuit = Fete.avantMinuit(System.currentTimeMillis());
        boolean compte = fete == Fete.NOUVEL_AN && minuit <= 60_000 && minuit > -Fete.BONNE_ANNEE;
        if (!reduites) {
            temps += dt;
            tomber(c, dt);
            if (fete == Fete.NOEL) passerTraineau(c, dt);
            else tirerFeux(c, dt, minuit <= 0 && minuit > -60_000);
            etincelles(c, dt);
        }
        dessinerGuirlande(c);
        if (compte) compteARebours(c, minuit);
        removeCallbacks(suite);
        if (!enMarche || pause) return;
        if (!reduites) postDelayed(suite, rythme.attente);
        else if (compte) postDelayed(suite, Math.floorMod(minuit, 1000L) + 1);
    }

    private void dessinerGuirlande(Canvas c) {
        int i = (int) (SystemClock.uptimeMillis() / Habillage.CLIGNOTE % 2);
        Bitmap b = guirlandes[i];
        if (b == null || b.getWidth() != getWidth()) {
            b = guirlandes[i] = Bitmap.createBitmap(getWidth(), Echelle.ipx(44), Bitmap.Config.ARGB_8888);
            Habillage.guirlandeDuHaut(new Canvas(b), getWidth(), i);
        }
        c.drawBitmap(b, 0, 0, null);
    }


    // ---------------------------------------------------------------- la neige, les paillettes

    private void tomber(Canvas c, float dt) {
        float hauteur = getHeight(), largeur = getWidth(), marge = Echelle.px(40);
        boolean or = fete == Fete.NOUVEL_AN;
        for (int i = 0; i < FLOCONS; i += or ? 2 : 1) {
            fy[i] += Echelle.px(or ? 60 : 85) * (0.35f + ft[i]) * dt;
            if (fy[i] > hauteur + marge) {
                fy[i] = -marge;
                fx[i] = hasard.nextFloat();
            }
            float x = fx[i] * largeur + Echelle.px(38) * (float) Math.sin(temps * 0.8f + fp[i]);
            float demi = Echelle.px(or ? 11 : 20) * ft[i];
            // Une paillette tourne sur elle-même.
            float l = or ? demi * Math.abs((float) Math.cos(temps * 2.4f + fp[i])) : demi;
            r.set(x - l, fy[i] - demi, x + l, fy[i] + demi);
            image.setAlpha(Math.round(255 * (0.45f + 0.5f * ft[i])));
            c.drawBitmap(flocon, null, r, image);
        }
        image.setAlpha(255);
    }

    private static Bitmap dessinerFlocon() {
        int cote = Math.max(8, Echelle.ipx(40));
        Bitmap b = Bitmap.createBitmap(cote, cote, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        c.scale(cote / 40f, cote / 40f, 0, 0);
        c.translate(20, 20);
        Paint p = Dessin.trait();
        p.setColor(Color.WHITE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(2.8f);
        for (int i = 0; i < 6; i++) {
            c.drawLine(0, 0, 0, -17, p);
            c.drawLine(0, -10, -5, -15, p);
            c.drawLine(0, -10, 5, -15, p);
            c.rotate(60);
        }
        return b;
    }

    private static Bitmap dessinerPaillette() {
        int cote = Math.max(8, Echelle.ipx(22));
        Bitmap b = Bitmap.createBitmap(cote, cote, Bitmap.Config.ARGB_8888);
        Paint p = Dessin.remplissage();
        p.setColor(Habillage.OR);
        new Canvas(b).drawRoundRect(cote * 0.15f, cote * 0.05f, cote * 0.85f, cote * 0.95f, cote * 0.2f, cote * 0.2f, p);
        return b;
    }

    // ---------------------------------------------------------------- le traîneau

    /** Il traverse le milieu de l'écran, de gauche à droite, en laissant une traînée d'étincelles. */
    private void passerTraineau(Canvas c, float dt) {
        float t = ((temps + TRAINEAU_TOUTES_LES - 4) % TRAINEAU_TOUTES_LES) / TRAINEAU_DUREE;
        if (t > 1) return;
        float l = Echelle.px(TRAINEAU_L), h = Echelle.px(TRAINEAU_H);
        float x = Dessin.mix(-l, getWidth(), t);
        float y = getHeight() * 0.36f - Echelle.px(70) * (float) Math.sin(t * Math.PI)
                + Echelle.px(12) * (float) Math.sin(temps * 2.2f);
        c.save();
        c.rotate(-6 * (float) Math.cos(t * Math.PI), x + l / 2f, y + h / 2f);
        r.set(x, y, x + l, y + h);
        c.drawBitmap(traineau, null, r, image);
        c.restore();
        if (hasard.nextFloat() < 20 * dt) etincelle(x + Echelle.px(20), y + h * (0.7f + 0.2f * hasard.nextFloat()),
                -Echelle.px(30 + 60 * hasard.nextFloat()), Echelle.px(20 * hasard.nextFloat()),
                0.8f + 0.7f * hasard.nextFloat(), hasard.nextBoolean() ? Habillage.OR : Color.WHITE);
    }

    /** Dessiné une seule fois : le Père Noël, son traîneau, et trois rennes (le premier a le nez rouge). */
    static Bitmap dessinerTraineau() {
        Bitmap b = Bitmap.createBitmap(Echelle.ipx(TRAINEAU_L), Echelle.ipx(TRAINEAU_H), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        c.scale(b.getWidth() / TRAINEAU_L, b.getHeight() / TRAINEAU_H);
        Paint p = Dessin.remplissage(), s = Dessin.trait();
        s.setStrokeCap(Paint.Cap.ROUND);
        s.setStrokeJoin(Paint.Join.ROUND);
        Path q = new Path();

        // Les rênes, du traîneau au premier renne.
        s.setColor(Habillage.OR);
        s.setStrokeWidth(2.5f);
        q.moveTo(128, 84);
        q.quadTo(320, 116, 478, 82);
        c.drawPath(q, s);

        // Le sac et le Père Noël, assis dans le traîneau.
        p.setColor(0xFF9A6A3C);
        c.drawOval(28, 48, 86, 116, p);
        p.setColor(0xFFD6263A);
        c.drawOval(78, 58, 126, 118, p);
        s.setColor(0xFFD6263A);
        s.setStrokeWidth(13);
        c.drawLine(106, 78, 130, 86, s);
        p.setColor(0xFFF3C9A5);
        c.drawCircle(106, 50, 13, p);
        p.setColor(Color.WHITE);
        c.drawOval(94, 50, 122, 76, p);
        c.save();
        c.translate(103, 43);
        c.rotate(-10);
        c.scale(-30, 30);
        Habillage.bonnet(c);
        c.restore();

        // Le traîneau.
        q.reset();
        q.moveTo(14, 66);
        q.cubicTo(20, 86, 40, 92, 70, 92);
        q.lineTo(118, 92);
        q.cubicTo(134, 92, 142, 84, 146, 72);
        q.cubicTo(156, 100, 142, 130, 116, 130);
        q.lineTo(48, 130);
        q.cubicTo(20, 130, 8, 100, 14, 66);
        q.close();
        p.setColor(0xFFB51D30);
        c.drawPath(q, p);
        s.setColor(Habillage.OR);
        s.setStrokeWidth(5);
        q.reset();
        q.moveTo(20, 148);
        q.lineTo(140, 148);
        q.cubicTo(164, 148, 168, 126, 152, 122);
        q.moveTo(50, 130);
        q.lineTo(46, 148);
        q.moveTo(112, 130);
        q.lineTo(116, 148);
        c.drawPath(q, s);

        for (int i = 0; i < 3; i++) renne(c, 214 + i * 118, 92 - i * 4, i == 2, p, s, q);
        return b;
    }

    private static void renne(Canvas c, float x, float y, boolean nezRouge, Paint p, Paint s, Path q) {
        final int poil = 0xFFC79A6B, bois = 0xFFEBD9C0;
        c.save();
        c.translate(x, y);
        // Les pattes, au galop.
        s.setColor(poil);
        s.setStrokeWidth(6);
        q.reset();
        q.moveTo(-24, 10);
        q.lineTo(-38, 26);
        q.lineTo(-54, 30);
        q.moveTo(-18, 12);
        q.lineTo(-24, 34);
        q.lineTo(-38, 44);
        q.moveTo(20, 10);
        q.lineTo(38, 20);
        q.lineTo(34, 38);
        q.moveTo(16, 12);
        q.lineTo(26, 32);
        q.lineTo(16, 46);
        c.drawPath(q, s);
        p.setColor(poil);
        c.drawOval(-32, -12, 30, 18, p);
        // Le cou, la tête, la queue.
        s.setStrokeWidth(14);
        c.drawLine(22, -2, 36, -26, s);
        c.save();
        c.rotate(22, 44, -32);
        c.drawOval(28, -41, 64, -23, p);
        c.restore();
        s.setStrokeWidth(5);
        c.drawLine(32, -36, 24, -42, s);
        p.setColor(Color.WHITE);
        c.drawCircle(-32, -4, 6, p);
        // Les bois.
        s.setColor(bois);
        s.setStrokeWidth(3.5f);
        q.reset();
        q.moveTo(38, -38);
        q.quadTo(26, -54, 34, -72);
        q.moveTo(31, -54);
        q.lineTo(18, -62);
        q.moveTo(42, -38);
        q.quadTo(44, -54, 56, -66);
        q.moveTo(46, -54);
        q.lineTo(46, -70);
        c.drawPath(q, s);
        // Le collier, l'œil et le nez.
        s.setColor(0xFFD6263A);
        s.setStrokeWidth(5);
        c.drawLine(20, -14, 36, -8, s);
        p.setColor(0xFF2A1C12);
        c.drawCircle(45, -34, 2.4f, p);
        if (nezRouge) {
            p.setColor(0x66FF3B3B);
            c.drawCircle(61, -25, 11, p);
        }
        p.setColor(nezRouge ? 0xFFFF3B3B : 0xFF2A1C12);
        c.drawCircle(61, -25, nezRouge ? 6 : 4, p);
        c.restore();
    }

    // ---------------------------------------------------------------- les feux d'artifice

    private void tirerFeux(Canvas c, float dt, boolean bouquet) {
        attente -= dt;
        if (fuseeV == 0 && attente <= 0) {
            fuseeX = getWidth() * (0.12f + 0.8f * hasard.nextFloat());
            fuseeY = getHeight() * 0.75f;
            fuseeV = Echelle.px(bouquet ? 1500 : 1000);
        }
        if (fuseeV == 0) return;
        fuseeV -= Echelle.px(bouquet ? 1500 : 760) * dt;
        fuseeY -= fuseeV * dt;
        if (fuseeV > Echelle.px(90)) {
            if (hasard.nextFloat() < 20 * dt) etincelle(fuseeX, fuseeY, 0, Echelle.px(40), 0.35f, Habillage.OR);
            trait.setColor(Color.WHITE);
            trait.setStrokeWidth(Echelle.px(5));
            c.drawLine(fuseeX, fuseeY, fuseeX, fuseeY + Echelle.px(16), trait);
            return;
        }
        fuseeV = 0;
        attente = bouquet ? 0.05f : 0.8f + 2f * hasard.nextFloat();
        int a = FEUX[hasard.nextInt(FEUX.length)], b = FEUX[hasard.nextInt(FEUX.length)];
        float force = 380 + 200 * hasard.nextFloat();
        for (int i = 0; i < GERBE; i++) {
            double angle = i * 2 * Math.PI / GERBE;
            // Deux couronnes, un peu irrégulières.
            float v = Echelle.px(force) * (i % 2 == 0 ? 1f : 0.55f) * (0.85f + 0.3f * hasard.nextFloat());
            etincelle(fuseeX, fuseeY, v * (float) Math.cos(angle), v * (float) Math.sin(angle),
                    1.2f + 0.8f * hasard.nextFloat(), i % 2 == 0 ? a : b);
        }
    }

    private void etincelle(float x, float y, float vx, float vy, float duree, int c) {
        int i = prochaine;
        prochaine = (i + 1) % ETINCELLES;
        ex[i] = x;
        ey[i] = y;
        evx[i] = vx;
        evy[i] = vy;
        vie[i] = reste[i] = duree;
        couleur[i] = c;
    }

    private void etincelles(Canvas c, float dt) {
        float frein = (float) Math.exp(-1.7f * dt), poids = Echelle.px(190) * dt;
        for (int i = 0; i < ETINCELLES; i++) {
            if (reste[i] <= 0) continue;
            reste[i] -= dt;
            if (reste[i] <= 0) continue;
            evx[i] *= frein;
            evy[i] = evy[i] * frein + poids;
            ex[i] += evx[i] * dt;
            ey[i] += evy[i] * dt;
            float k = reste[i] / vie[i];
            trait.setColor(couleur[i] & 0x00FFFFFF | Math.round(255 * Math.min(1, k * 1.6f)) << 24);
            trait.setStrokeWidth(Echelle.px(2 + 4 * k));
            c.drawLine(ex[i], ey[i], ex[i] - evx[i] * 0.12f, ey[i] - evy[i] * 0.12f + 0.1f, trait);
        }
    }

    // ---------------------------------------------------------------- le compte à rebours

    /** La dernière minute au milieu de l'écran (les dix dernières secondes en très grand), puis « Bonne année ». */
    private void compteARebours(Canvas c, long minuit) {
        float x = getWidth() / 2f, y = getHeight() * 0.44f;
        c.save();
        if (minuit > 0) {
            long secondes = (minuit + 999) / 1000;
            float age = reduites ? 1 : (secondes * 1000 - minuit) / 1000f;
            float k = (secondes <= 10 ? 1.3f : 0.7f) * (1 + 0.22f * (float) Math.exp(-9 * age));
            c.scale(k, k, x, y);
            grand.setColor(Color.WHITE);
            c.drawText(Long.toString(secondes), x, y - (grand.ascent() + grand.descent()) / 2f, grand);
        } else {
            float t = -minuit / 1000f;
            float a = Math.min(1, (Fete.BONNE_ANNEE / 1000f - t) / 1.5f);
            float k = reduites ? 1 : 1 + 0.35f * (float) Math.exp(-6 * t);
            c.scale(k, k, x, y);
            grand.setColor(Habillage.OR);
            grand.setAlpha(Math.round(255 * a));
            moyen.setAlpha(Math.round(255 * a));
            c.drawText("Bonne année", x, y - Echelle.px(110), moyen);
            c.drawText(Integer.toString(Fete.ANNEE + 1), x, y + Echelle.px(150), grand);
        }
        c.restore();
    }
}
