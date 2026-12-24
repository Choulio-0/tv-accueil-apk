package io.github.choulio0.tvaccueil;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Typeface;
import android.graphics.drawable.AnimatedImageDrawable;
import android.graphics.drawable.Drawable;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;

/**
 * L'écran de veille : diaporama de mes fonds d'écran (images, GIF, vidéos sans son), un toutes les 20 s (réglable dans
 * l'appli Télécommande) en fondu, avec l'heure énorme (280 px) en bas à gauche et la date et la température dessous (32 px).
 * Sert à la fois à l'économiseur d'écran de la TV (Veille) et à l'aperçu (ApercuVeille).
 * Par profil : le diaporama ne montre que les fonds du profil de la TV (relus à chaque mise en veille).
 */
final class VueVeille extends FrameLayout implements SurfaceHolder.Callback {
    private static final long FONDU = 1200, FONDU_REDUIT = 500;

    private final Handler principal = new Handler(Looper.getMainLooper());
    private final SurfaceView video;
    private final ImageView[] images = new ImageView[2];
    private final TexteOmbre heure;
    private final TextView dessous;
    private final Meteo meteo;
    private final VueFete decor; // FETES
    private String temperature = "";

    private final List<File> liste = new ArrayList<>();
    private int position = -1;
    private int dessus = -1;
    private boolean enMarche;
    private boolean animationsReduites;
    private int generation;

    private MediaPlayer lecteur;
    private File videoEnAttente;
    private boolean surfacePrete;

    private final Runnable suivant = new Runnable() {
        @Override
        public void run() {
            if (!enMarche || liste.size() < 2) return;
            position = (position + 1) % liste.size();
            afficher(liste.get(position));
            principal.postDelayed(this, duree());
        }
    };

    private final BroadcastReceiver horloge = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            majTextes();
        }
    };

    VueVeille(Context c) {
        super(c);
        Echelle.initialiser(c);
        // Le même fond uni que l'accueil quand le profil n'a encore aucun fond (diaporama vide).
        setBackgroundColor(0xFF141826);
        setClipChildren(false);

        video = new SurfaceView(c);
        video.setVisibility(GONE);
        video.getHolder().addCallback(this);
        addView(video, new LayoutParams(-1, -1, Gravity.CENTER));
        for (int i = 0; i < 2; i++) {
            ImageView im = new ImageView(c);
            im.setScaleType(ImageView.ScaleType.CENTER_CROP);
            im.setAlpha(0f);
            addView(im, new LayoutParams(-1, -1));
            images[i] = im;
        }

        Typeface normal = police(c, R.font.inter_regular, Typeface.DEFAULT);
        Typeface semiGras = police(c, R.font.inter_semibold, Typeface.DEFAULT_BOLD);
        // FETES {
        decor = new VueFete(c, normal, semiGras);
        // Devant les images (1 et 2), derrière l'heure (10).
        decor.setTranslationZ(5);
        addView(decor, new LayoutParams(-1, -1));
        // FETES }
        LinearLayout colonne = new LinearLayout(c);
        colonne.setOrientation(LinearLayout.VERTICAL);
        colonne.setClipChildren(false);
        colonne.setClipToPadding(false);
        heure = new TexteOmbre(c, semiGras, 280);
        heure.coiffe = true; // FETES
        heure.setLetterSpacing(-0.03f);
        heure.setFontFeatureSettings("tnum");
        // Largeur « selon le texte » : sinon l'heure prend la largeur de la ligne du dessous et se coupe.
        colonne.addView(heure, new LinearLayout.LayoutParams(-2, -2));
        dessous = new TexteOmbre(c, normal, 32);
        dessous.setFontFeatureSettings("tnum");
        LinearLayout.LayoutParams ld = new LinearLayout.LayoutParams(-2, -2);
        ld.leftMargin = Echelle.ipx(10);
        ld.topMargin = -Echelle.ipx(8);
        colonne.addView(dessous, ld);
        LayoutParams lc = new LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.START);
        lc.leftMargin = Echelle.ipx(96);
        lc.bottomMargin = Echelle.ipx(54);
        // FETES {
        // Gardée en image pendant les fêtes (voir majTextes) : il faut y loger les ombres et le chapeau.
        int bordure = Echelle.ipx(40);
        colonne.setPadding(bordure, 2 * bordure, 2 * bordure, bordure);
        lc.leftMargin -= bordure;
        lc.bottomMargin -= bordure;
        // FETES }
        colonne.setTranslationZ(10);
        addView(colonne, lc);

        meteo = new Meteo(c, principal, (texte, icone) -> {
            temperature = texte;
            if (enMarche) majTextes();
        });
    }

    private static Typeface police(Context c, int id, Typeface secours) {
        try {
            Typeface t = c.getResources().getFont(id);
            return t != null ? t : secours;
        } catch (RuntimeException e) {
            return secours;
        }
    }

    void demarrer() {
        if (enMarche) return;
        enMarche = true;
        animationsReduites = Reglages.animationsReduites(getContext());
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_TIME_TICK);
        f.addAction(Intent.ACTION_TIME_CHANGED);
        f.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        getContext().registerReceiver(horloge, f);
        majTextes();
        meteo.demarrer();

        // Le fond choisi d'abord (on passe de l'accueil à la veille sans saut), puis les autres au hasard.
        liste.clear();
        List<File> tous = Fonds.tous(getContext());
        File choisi = Fonds.choisi(getContext());
        for (File fi : tous) if (!fi.equals(choisi)) liste.add(fi);
        Collections.shuffle(liste);
        if (choisi != null) liste.add(0, choisi);
        if (liste.isEmpty()) return;
        position = 0;
        afficher(liste.get(0));
        principal.postDelayed(suivant, duree());
    }

    /** Combien de temps chaque fond reste (réglage commun à la TV). */
    private long duree() {
        return Reglages.diaporama(getContext()) * 1000L;
    }

    void arreter() {
        if (!enMarche) return;
        enMarche = false;
        generation++;
        decor.arreterDecor(); // FETES
        principal.removeCallbacks(suivant);
        try {
            getContext().unregisterReceiver(horloge);
        } catch (IllegalArgumentException ignore) {
            // Pas inscrit.
        }
        meteo.arreter();
        libererLecteur();
        for (ImageView im : images) {
            im.animate().cancel();
            arreterAnimation(im);
            im.setImageDrawable(null);
        }
    }

    private void majTextes() {
        Calendar c = Calendar.getInstance();
        heure.setText(Textes.heure(c));
        String d = Textes.date(c);
        // FETES {
        int fete = Fete.active(getContext());
        Habillage.fete = fete;
        decor.demarrer(fete, animationsReduites);
        heure.invalidate();
        ((android.view.View) heure.getParent()).setLayerType(
                fete == Fete.AUCUNE || animationsReduites ? LAYER_TYPE_NONE : LAYER_TYPE_HARDWARE, null);
        d += Fete.attente(fete, c.getTimeInMillis());
        // FETES }
        dessous.setText(temperature.isEmpty() ? d : d + "  ·  " + temperature);
    }

    // ---------------------------------------------------------------- diaporama

    private void afficher(File f) {
        if (Fonds.estVideo(f)) montrerVideo(f);
        else montrerImage(f);
    }

    private long fondu() {
        return animationsReduites ? FONDU_REDUIT : FONDU;
    }

    private void montrerImage(File f) {
        final int g = ++generation;
        final int largeur = Math.max(1, getResources().getDisplayMetrics().widthPixels);
        final int hauteur = Math.max(1, getResources().getDisplayMetrics().heightPixels);
        new Thread(() -> {
            Drawable d = Fond.decoder(f, largeur, hauteur, Fonds.estGif(f));
            principal.post(() -> {
                if (g != generation || !enMarche) return;
                if (d == null) return;
                int nouvelle = dessus == 0 ? 1 : 0;
                ImageView entrante = images[nouvelle];
                ImageView sortante = dessus < 0 ? null : images[dessus];
                entrante.animate().cancel();
                entrante.setImageDrawable(d);
                if (d instanceof AnimatedImageDrawable) {
                    ((AnimatedImageDrawable) d).setRepeatCount(AnimatedImageDrawable.REPEAT_INFINITE);
                    ((AnimatedImageDrawable) d).start();
                }
                entrante.setTranslationZ(2);
                if (sortante != null) sortante.setTranslationZ(1);
                entrante.setAlpha(0f);
                dessus = nouvelle;
                entrante.animate().alpha(1f).setDuration(fondu()).withEndAction(() -> {
                    if (g != generation) return;
                    if (sortante != null) {
                        arreterAnimation(sortante);
                        sortante.setImageDrawable(null);
                        sortante.setAlpha(0f);
                    }
                    libererLecteur();
                    videoEnAttente = null;
                    video.setVisibility(GONE);
                }).start();
            });
        }, "veille").start();
    }

    private void montrerVideo(File f) {
        ++generation;
        libererLecteur();
        videoEnAttente = f;
        video.setLayoutParams(new LayoutParams(-1, -1, Gravity.CENTER));
        video.setVisibility(VISIBLE);
        if (surfacePrete) creerLecteur();
    }

    private void creerLecteur() {
        File f = videoEnAttente;
        if (f == null || !enMarche || lecteur != null) return;
        final int g = generation;
        MediaPlayer mp = new MediaPlayer();
        lecteur = mp;
        try {
            mp.setDataSource(f.getAbsolutePath());
            mp.setDisplay(video.getHolder());
            mp.setLooping(true);
            mp.setVolume(0f, 0f);
            mp.setOnPreparedListener(p -> {
                if (lecteur == p) p.start();
            });
            mp.setOnVideoSizeChangedListener((p, w, h) -> recadrer(w, h));
            // La vidéo est à l'écran : l'image du dessus s'efface pour la laisser voir.
            mp.setOnInfoListener((p, quoi, extra) -> {
                if (quoi == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START && g == generation) effacerImages(g);
                return false;
            });
            mp.setOnErrorListener((p, quoi, extra) -> {
                libererLecteur();
                return true;
            });
            mp.prepareAsync();
        } catch (java.io.IOException | RuntimeException e) {
            libererLecteur();
        }
    }

    private void effacerImages(int g) {
        for (ImageView im : images) {
            if (im.getDrawable() == null) continue;
            im.animate().cancel();
            im.animate().alpha(0f).setDuration(fondu()).withEndAction(() -> {
                if (g != generation) return;
                arreterAnimation(im);
                im.setImageDrawable(null);
            }).start();
        }
        dessus = -1;
    }

    private static void arreterAnimation(ImageView im) {
        Drawable d = im.getDrawable();
        if (d instanceof AnimatedImageDrawable) ((AnimatedImageDrawable) d).stop();
    }

    /** Remplit l'écran sans déformer : la surface déborde, centrée. */
    private void recadrer(int w, int h) {
        if (w <= 0 || h <= 0 || getWidth() == 0 || getHeight() == 0) return;
        float k = Math.max((float) getWidth() / w, (float) getHeight() / h);
        video.setLayoutParams(new LayoutParams(Math.round(w * k), Math.round(h * k), Gravity.CENTER));
    }

    private void libererLecteur() {
        MediaPlayer mp = lecteur;
        lecteur = null;
        if (mp != null) {
            try {
                mp.release();
            } catch (RuntimeException ignore) {
                // Déjà libéré.
            }
        }
    }

    @Override
    public void surfaceCreated(SurfaceHolder h) {
        surfacePrete = true;
        creerLecteur();
    }

    @Override
    public void surfaceChanged(SurfaceHolder h, int format, int w, int hh) {
    }

    @Override
    public void surfaceDestroyed(SurfaceHolder h) {
        surfacePrete = false;
        MediaPlayer mp = lecteur;
        lecteur = null;
        if (mp != null) {
            try {
                mp.release();
            } catch (RuntimeException ignore) {
                // Déjà libéré.
            }
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        arreter();
    }
}
