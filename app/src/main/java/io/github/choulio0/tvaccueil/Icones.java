package io.github.choulio0.tvaccueil;

import android.content.Context;
import android.content.pm.PackageManager;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Dessine les vraies icônes des applis en carrés, sur un fil à part (jamais sur le fil de l'écran).
 * Icône adaptative : elle remplit la tuile. Icône classique : centrée, sauf si elle est déjà carrée et opaque.
 */
final class Icones {
    private final Context ctx;
    private final ExecutorService fil = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "icones");
        t.setPriority(Thread.NORM_PRIORITY - 1);
        return t;
    });
    private final Handler principal = new Handler(Looper.getMainLooper());
    private volatile int taille;

    Icones(Context ctx) {
        // La plus grande taille d'affichage : la tuile du dock en focus (224 px).
        this(ctx, 0);
        setZoom(1f);
    }

    /** Grandes icônes : les prochaines sont dessinées plus grandes, pour rester nettes. */
    void setZoom(float zoom) {
        taille = Math.max(64, Echelle.ipx(224 * zoom));
    }

    private Icones(Context ctx, int taille) {
        this.ctx = ctx.getApplicationContext();
        this.taille = taille;
    }

    /** Pour l'appli Télécommande : l'icône carrée tout de suite, sur le fil de l'appelant (null si illisible). */
    static Bitmap dessinerMaintenant(Context c, Appli a, int taille) {
        Icones i = new Icones(c, taille);
        try {
            Drawable d = i.charger(a);
            if (d == null) return null;
            boolean pleine = d instanceof AdaptiveIconDrawable;
            Bitmap b = i.dessiner(d, pleine);
            if (pleine || carreeEtOpaque(b)) return b;
            b.recycle();
            return i.dessinerCentree(d);
        } catch (RuntimeException | OutOfMemoryError e) {
            return null;
        } finally {
            i.fil.shutdown();
        }
    }

    /** Demande l'icône si elle manque. prete est appelé sur le fil de l'écran quand elle est là. */
    void demander(Appli a, Runnable prete) {
        if (a.speciale() || a.icone != null || a.enCours || a.echec) return;
        a.enCours = true;
        fil.execute(() -> {
            Bitmap b = null;
            boolean pleine = false;
            try {
                Drawable d = charger(a);
                if (d != null) {
                    pleine = d instanceof AdaptiveIconDrawable;
                    b = dessiner(d, pleine);
                    if (!pleine && carreeEtOpaque(b)) pleine = true;
                    else if (!pleine) b = dessinerCentree(d);
                }
            } catch (RuntimeException | OutOfMemoryError e) {
                b = null;
            }
            final Bitmap fini = b;
            final boolean estPleine = pleine;
            principal.post(() -> {
                a.enCours = false;
                a.pleine = estPleine;
                a.icone = fini;
                a.echec = fini == null;
                prete.run();
            });
        });
    }

    /** Pareil pour l'image large (bannière Android TV), dessinée aux coins arrondis dans largeur × hauteur. */
    void demanderBanniere(Appli a, int largeur, int hauteur, float rayon, Runnable prete) {
        if (a.speciale() || a.banniere != null || a.banniereEnCours || a.sansBanniere) return;
        a.banniereEnCours = true;
        fil.execute(() -> {
            Bitmap b = null;
            try {
                Drawable d = a.info.loadBanner(ctx.getPackageManager());
                if (d != null) {
                    b = Bitmap.createBitmap(largeur, hauteur, Bitmap.Config.ARGB_8888);
                    Canvas c = new Canvas(b);
                    d.setBounds(0, 0, largeur, hauteur);
                    d.draw(c);
                    b = arrondir(b, rayon);
                }
            } catch (RuntimeException | OutOfMemoryError e) {
                b = null;
            }
            final Bitmap fini = b;
            principal.post(() -> {
                a.banniereEnCours = false;
                a.banniere = fini;
                a.sansBanniere = fini == null;
                prete.run();
            });
        });
    }

    private static Bitmap arrondir(Bitmap b, float rayon) {
        Bitmap rond = Bitmap.createBitmap(b.getWidth(), b.getHeight(), Bitmap.Config.ARGB_8888);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
        new Canvas(rond).drawRoundRect(0, 0, b.getWidth(), b.getHeight(), rayon, rayon, p);
        b.recycle();
        return rond;
    }

    private Drawable charger(Appli a) {
        PackageManager pm = ctx.getPackageManager();
        int res = a.info.getIconResource();
        if (res != 0) {
            try {
                Resources r = pm.getResourcesForApplication(a.info.applicationInfo);
                Drawable d = r.getDrawableForDensity(res, DisplayMetrics.DENSITY_XXXHIGH, null);
                if (d != null) return d;
            } catch (PackageManager.NameNotFoundException | Resources.NotFoundException e) {
                // On essaie autrement juste en dessous.
            }
        }
        return a.info.loadIcon(pm);
    }

    private Bitmap dessiner(Drawable d, boolean adaptative) {
        Bitmap b = Bitmap.createBitmap(taille, taille, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        if (adaptative) {
            // Les calques font 108 unités, la partie visible les 72 du milieu : on agrandit de 50 %.
            AdaptiveIconDrawable ad = (AdaptiveIconDrawable) d;
            int marge = taille / 4;
            Drawable fond = ad.getBackground();
            Drawable devant = ad.getForeground();
            if (fond != null) {
                fond.setBounds(-marge, -marge, taille + marge, taille + marge);
                fond.draw(c);
            }
            if (devant != null) {
                devant.setBounds(-marge, -marge, taille + marge, taille + marge);
                devant.draw(c);
            }
        } else {
            d.setBounds(0, 0, taille, taille);
            d.draw(c);
        }
        return b;
    }

    private Bitmap dessinerCentree(Drawable d) {
        Bitmap b = Bitmap.createBitmap(taille, taille, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        int cote = Math.round(taille * 0.64f);
        int iw = d.getIntrinsicWidth(), ih = d.getIntrinsicHeight();
        int w = cote, h = cote;
        if (iw > 0 && ih > 0) {
            if (iw > ih) h = Math.round(cote * (float) ih / iw);
            else w = Math.round(cote * (float) iw / ih);
        }
        int x = (taille - w) / 2, y = (taille - h) / 2;
        d.setBounds(x, y, x + w, y + h);
        d.draw(c);
        return b;
    }

    /** Une icône classique qui couvre déjà tout le carré (coins opaques) peut remplir la tuile. */
    private static boolean carreeEtOpaque(Bitmap b) {
        int n = b.getWidth();
        int m = Math.max(1, n / 14);
        int[][] points = {{m, m}, {n - 1 - m, m}, {m, n - 1 - m}, {n - 1 - m, n - 1 - m}};
        for (int[] p : points) {
            if (Color.alpha(b.getPixel(p[0], p[1])) < 250) return false;
        }
        return true;
    }

    void fermer() {
        fil.shutdownNow();
    }
}
