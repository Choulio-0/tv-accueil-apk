package io.github.choulio0.tvaccueil;

import android.content.Context;
import android.graphics.ImageDecoder;
import android.graphics.drawable.AnimatedImageDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.widget.FrameLayout;
import android.widget.ImageView;

import java.io.File;
import java.io.IOException;

/**
 * Le fond d'écran en plein écran, sans dégradé : celui choisi dans la popup Fond d'écran (voir Fonds).
 * Image, GIF animé ou vidéo (en boucle, sans son).
 * La vidéo passe par une SurfaceView (le plus léger pour la TV) et le lecteur est libéré dès qu'on quitte l'accueil.
 * Changement de fond : l'ancien reste affiché par-dessus (« couverture ») jusqu'à ce que le nouveau soit prêt
 * (image décodée, ou première image de la vidéo), puis il s'efface en fondu. Plus d'écran noir entre les deux.
 */
final class Fond implements SurfaceHolder.Callback {
    /** Largeur maximale de décodage d'un GIF : décodé sans la puce vidéo, il doit rester léger. */
    private static final int GIF_MAX = 960;

    private final Context ctx;
    private final ImageView image;
    private final SurfaceView video;
    /** L'ancien fond, par-dessus le nouveau le temps qu'il soit prêt, puis effacé en fondu. */
    private final ImageView couverture;
    /** Secours : si la vidéo ne dit jamais qu'elle affiche sa première image, on efface quand même. */
    private final Runnable devoiler = this::devoiler;
    private final Handler principal = new Handler(Looper.getMainLooper());

    private File fichier;
    private long modifie;
    private boolean estVideo;
    private MediaPlayer lecteur;
    private boolean surfacePrete;
    private boolean actif;
    private int generation;
    /** Pendant « Qui regarde ? » : le profil en focus, dont on montre le fond (null = le profil de la TV). */
    private String apercu;

    Fond(Context ctx, ImageView image, SurfaceView video) {
        this.ctx = ctx;
        this.image = image;
        this.video = video;
        image.setScaleType(ImageView.ScaleType.CENTER_CROP);
        video.getHolder().addCallback(this);
        couverture = new ImageView(ctx);
        couverture.setScaleType(ImageView.ScaleType.CENTER_CROP);
        couverture.setVisibility(ImageView.GONE);
        android.view.ViewGroup parent = (android.view.ViewGroup) image.getParent();
        parent.addView(couverture, parent.indexOfChild(image) + 1,
                new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
    }

    /** L'accueil revient au premier plan : on (re)lit le dossier et on démarre l'animation ou la vidéo. */
    void demarrer() {
        actif = true;
        Profils.Profil p = apercu == null ? null : Profils.profil(ctx, apercu);
        File choisi = p != null ? Fonds.choisi(ctx, p) : Fonds.choisi(ctx);
        long date = choisi == null ? 0 : choisi.lastModified();
        boolean change = choisi == null ? fichier != null : !choisi.equals(fichier) || date != modifie;
        if (change) {
            fichier = choisi;
            modifie = date;
            afficher();
        } else if (estVideo) {
            video.setVisibility(SurfaceView.VISIBLE);
            if (surfacePrete && lecteur == null) creerLecteur(video.getHolder());
        } else {
            Drawable d = image.getDrawable();
            if (d instanceof AnimatedImageDrawable) ((AnimatedImageDrawable) d).start();
        }
    }

    /**
     * « Qui regarde ? » : montre le fond du profil en focus (sans changer de profil) ; null = revenir au fond du
     * profil de la TV.
     */
    void apercu(String idProfil) {
        boolean pareil = idProfil == null ? apercu == null : idProfil.equals(apercu);
        apercu = idProfil;
        if (!pareil && actif) demarrer();
    }

    /** Le choix a changé (popup) : on affiche le nouveau fond tout de suite. */
    void recharger() {
        if (actif) demarrer();
    }

    /** L'accueil passe derrière une appli : on arrête tout ce qui consomme. */
    void arreter() {
        actif = false;
        Drawable d = image.getDrawable();
        if (d instanceof AnimatedImageDrawable) ((AnimatedImageDrawable) d).stop();
        libererLecteur();
        if (estVideo) video.setVisibility(SurfaceView.GONE);
        // Pas de fondu en cours quand l'accueil est caché.
        principal.removeCallbacks(devoiler);
        couverture.animate().cancel();
        couverture.setImageDrawable(null);
        couverture.setVisibility(ImageView.GONE);
    }

    /**
     * Change de fond : l'image actuelle passe sur la couverture (pour une vidéo, une copie de l'image affichée,
     * prise avec PixelCopy), puis le nouveau fond se prépare dessous.
     */
    private void afficher() {
        int g = ++generation;
        principal.removeCallbacks(devoiler);
        couverture.animate().cancel();
        boolean enCours = couverture.getVisibility() == ImageView.VISIBLE && couverture.getDrawable() != null;
        if (enCours && couverture.getAlpha() > 0.5f) {
            // Un fondu déjà en cours, encore surtout l'ancien : on le garde.
            couverture.setAlpha(1f);
            preparer(g);
        } else if (!actif || !image.isAttachedToWindow()) {
            couvrir(null);
            preparer(g);
        } else if (estVideo && lecteur != null && surfacePrete && video.getWidth() > 0) {
            // La vidéo affichée : une copie réduite de son image, puis on change.
            android.graphics.Bitmap copie;
            try {
                copie = android.graphics.Bitmap.createBitmap(Math.max(1, video.getWidth() / 2),
                        Math.max(1, video.getHeight() / 2), android.graphics.Bitmap.Config.ARGB_8888);
            } catch (OutOfMemoryError e) {
                copie = null;
            }
            if (copie == null) {
                couvrir(new ColorDrawable(FOND_UNI));
                preparer(g);
                return;
            }
            android.graphics.Bitmap b = copie;
            try {
                android.view.PixelCopy.request(video, b, resultat -> {
                    if (g != generation) return;
                    couvrir(resultat == android.view.PixelCopy.SUCCESS
                            ? new android.graphics.drawable.BitmapDrawable(ctx.getResources(), b)
                            : new ColorDrawable(FOND_UNI));
                    preparer(g);
                }, principal);
            } catch (RuntimeException e) {
                couvrir(new ColorDrawable(FOND_UNI));
                preparer(g);
            }
        } else {
            Drawable d = image.getVisibility() == ImageView.VISIBLE ? image.getDrawable() : null;
            if (d instanceof AnimatedImageDrawable) ((AnimatedImageDrawable) d).stop();
            // L'image passe d'une vue à l'autre (une image ne se dessine bien que dans une seule vue).
            image.setImageDrawable(null);
            couvrir(d != null ? d : new ColorDrawable(FOND_UNI));
            preparer(g);
        }
    }

    /** Le fond uni de l'accueil (profil sans fond d'écran). */
    private static final int FOND_UNI = 0xFF141826;

    /** Met cette image par-dessus (null = pas de couverture : le nouveau fond apparaît directement). */
    private void couvrir(Drawable d) {
        if (d == null) {
            couverture.setImageDrawable(null);
            couverture.setVisibility(ImageView.GONE);
            return;
        }
        couverture.setImageDrawable(d);
        couverture.setAlpha(1f);
        couverture.setVisibility(ImageView.VISIBLE);
    }

    /** Le nouveau fond est prêt (ou n'arrivera pas) : la couverture s'efface en fondu. */
    private void devoiler() {
        principal.removeCallbacks(devoiler);
        if (couverture.getVisibility() != ImageView.VISIBLE) return;
        long duree = Reglages.animationsReduites(ctx) ? 250 : 450;
        couverture.animate().alpha(0f).setDuration(duree)
                .setInterpolator(new android.view.animation.DecelerateInterpolator(1.2f))
                .withEndAction(() -> {
                    couverture.setVisibility(ImageView.GONE);
                    couverture.setImageDrawable(null);
                }).start();
    }

    private void preparer(int g) {
        if (g != generation) return;
        libererLecteur();
        image.setImageDrawable(null);
        if (fichier == null) {
            estVideo = false;
            video.setVisibility(SurfaceView.GONE);
            image.setVisibility(ImageView.VISIBLE);
            devoiler();
            return;
        }
        estVideo = Fonds.estVideo(fichier);
        if (estVideo) {
            image.setVisibility(ImageView.GONE);
            video.setLayoutParams(new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT, Gravity.CENTER));
            video.setVisibility(SurfaceView.VISIBLE);
            if (surfacePrete) creerLecteur(video.getHolder());
            // Si la vidéo ne s'affiche pas (fichier abîmé…), on n'attend pas plus de 2,5 s.
            principal.postDelayed(devoiler, 2500);
            return;
        }
        video.setVisibility(SurfaceView.GONE);
        image.setVisibility(ImageView.VISIBLE);
        final File f = fichier;
        final int largeur = Math.max(1, ctx.getResources().getDisplayMetrics().widthPixels);
        final int hauteur = Math.max(1, ctx.getResources().getDisplayMetrics().heightPixels);
        new Thread(() -> {
            Drawable d = decoder(f, largeur, hauteur, Fonds.estGif(f));
            principal.post(() -> {
                if (g != generation) return;
                image.setImageDrawable(d);
                if (d instanceof AnimatedImageDrawable) {
                    AnimatedImageDrawable anim = (AnimatedImageDrawable) d;
                    anim.setRepeatCount(AnimatedImageDrawable.REPEAT_INFINITE);
                    if (actif) anim.start();
                }
                devoiler();
            });
        }, "fond").start();
    }

    /** Décode à peu près à la taille de l'écran (pas plus), pour ménager la mémoire. */
    static Drawable decoder(File f, int largeur, int hauteur, boolean gif) {
        try {
            return ImageDecoder.decodeDrawable(ImageDecoder.createSource(f), (decodeur, info, source) -> {
                int w = info.getSize().getWidth(), h = info.getSize().getHeight();
                if (gif && w > GIF_MAX) {
                    decodeur.setTargetSize(GIF_MAX, Math.max(1, Math.round(h * (float) GIF_MAX / w)));
                    return;
                }
                int echantillon = 1;
                while (w / (echantillon * 2) >= largeur && h / (echantillon * 2) >= hauteur) echantillon *= 2;
                decodeur.setTargetSampleSize(echantillon);
            });
        } catch (IOException | RuntimeException | OutOfMemoryError e) {
            return null;
        }
    }

    private void creerLecteur(SurfaceHolder h) {
        if (!actif || fichier == null || !estVideo || lecteur != null) return;
        MediaPlayer mp = new MediaPlayer();
        lecteur = mp;
        try {
            mp.setDataSource(fichier.getAbsolutePath());
            mp.setDisplay(h);
            mp.setLooping(true);
            mp.setVolume(0f, 0f);
            mp.setOnPreparedListener(p -> {
                if (lecteur == p) p.start();
            });
            mp.setOnVideoSizeChangedListener((p, w, hh) -> recadrer(w, hh));
            mp.setOnInfoListener((p, quoi, extra) -> {
                // La première image de la vidéo est à l'écran : l'ancien fond peut s'effacer.
                if (quoi == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START && lecteur == p) devoiler();
                return false;
            });
            mp.setOnErrorListener((p, quoi, extra) -> {
                libererLecteur();
                devoiler();
                return true;
            });
            mp.prepareAsync();
        } catch (IOException | RuntimeException e) {
            libererLecteur();
        }
    }

    /** Remplit l'écran sans déformer (comme CENTER_CROP) : la surface déborde, centrée. */
    private void recadrer(int w, int h) {
        if (w <= 0 || h <= 0) return;
        int ew = ((android.view.View) video.getParent()).getWidth();
        int eh = ((android.view.View) video.getParent()).getHeight();
        if (ew == 0 || eh == 0) return;
        float k = Math.max((float) ew / w, (float) eh / h);
        video.setLayoutParams(new FrameLayout.LayoutParams(Math.round(w * k), Math.round(h * k), Gravity.CENTER));
    }

    private void libererLecteur() {
        MediaPlayer mp = lecteur;
        lecteur = null;
        if (mp != null) {
            try {
                mp.release();
            } catch (RuntimeException ignore) {
                // Rien à faire : il est déjà libéré.
            }
        }
    }

    @Override
    public void surfaceCreated(SurfaceHolder h) {
        surfacePrete = true;
        creerLecteur(h);
    }

    @Override
    public void surfaceChanged(SurfaceHolder h, int format, int w, int hh) {
    }

    @Override
    public void surfaceDestroyed(SurfaceHolder h) {
        surfacePrete = false;
        libererLecteur();
    }
}
