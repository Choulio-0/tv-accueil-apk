package io.github.choulio0.tvaccueil;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.media.MediaPlayer;
import android.os.Bundle;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.widget.FrameLayout;

import java.io.File;
import java.io.IOException;

/**
 * La vidéo d'intro du démarrage de la TV : plein écran, avec le son, une fois par démarrage (l'accueil la lance
 * quand il voit un nouveau démarrage). N'importe quelle touche la saute ; à la fin l'accueil revient tout seul.
 * La vidéo est envoyée par l'appli Télécommande (onglet Réglages) ou par « tvac intro FICHIER », dans le dossier
 * « intro » de l'appli ; sans fichier, pas d'intro. Réglage « intro au démarrage » : voir Reglages.
 * « am start » sur cette activité (tvac) la joue tout de suite, pour la voir.
 */
public final class Intro extends Activity implements SurfaceHolder.Callback {
    private static final String PREFS = "intro", CLE_DEMARRAGE = "demarrage", CLE_HEURE = "heure";

    private SurfaceView surface;
    private FrameLayout racine;
    private MediaPlayer lecteur;
    private boolean surfacePrete, appuiVu;
    private File fichier;

    /** Le dossier de l'intro (créé au besoin), ou null si le stockage manque. */
    static File dossier(Context c) {
        File d = c.getExternalFilesDir("intro");
        if (d != null && !d.exists()) //noinspection ResultOfMethodCallIgnored
            d.mkdirs();
        return d;
    }

    /** Plus d'intro au démarrage (la vidéo est effacée). */
    static void supprimer(Context c) {
        File d = c.getExternalFilesDir("intro");
        File[] l = d == null ? null : d.listFiles();
        if (l != null) for (File f : l) //noinspection ResultOfMethodCallIgnored
            f.delete();
    }

    /** La vidéo d'intro envoyée par l'appli (ou par tvac), ou null. */
    static File fichier(Context c) {
        File d = c.getExternalFilesDir("intro");
        File[] l = d == null ? null : d.listFiles();
        if (l == null) return null;
        for (File f : l) if (f.isFile() && f.length() > 0 && Fonds.estVideo(f)) return f;
        return null;
    }

    /**
     * Vrai une seule fois par démarrage de la TV (l'intro, s'il y en a une, puis « Qui regarde ? »). Le tout premier
     * appel (installation) répond non : il retient seulement le démarrage en cours.
     */
    static boolean nouveauDemarrage(Context c) {
        SharedPreferences p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        int demarrage = Settings.Global.getInt(c.getContentResolver(), "boot_count", -1);
        // Sans compteur de démarrages : l'heure du dernier démarrage (à 2 minutes près).
        long heure = System.currentTimeMillis() - SystemClock.elapsedRealtime();
        boolean connu = p.contains(CLE_DEMARRAGE);
        boolean nouveau = demarrage >= 0 ? p.getInt(CLE_DEMARRAGE, -2) != demarrage
                : Math.abs(p.getLong(CLE_HEURE, 0) - heure) > 120_000L;
        if (!connu || nouveau) {
            p.edit().putInt(CLE_DEMARRAGE, demarrage).putLong(CLE_HEURE, heure).apply();
        }
        return connu && nouveau;
    }

    @Override
    protected void onCreate(Bundle etat) {
        super.onCreate(etat);
        fichier = fichier(this);
        if (fichier == null) {
            finish();
            return;
        }
        racine = new FrameLayout(this);
        racine.setBackgroundColor(Color.BLACK);
        surface = new SurfaceView(this);
        racine.addView(surface, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        setContentView(racine);
        PleinEcran.mettre(getWindow());
        surface.getHolder().addCallback(this);
    }

    private void lire(SurfaceHolder h) {
        if (lecteur != null || fichier == null) return;
        MediaPlayer mp = new MediaPlayer();
        lecteur = mp;
        try {
            mp.setDataSource(fichier.getAbsolutePath());
            mp.setDisplay(h);
            mp.setOnPreparedListener(p -> {
                if (lecteur == p) p.start();
            });
            mp.setOnVideoSizeChangedListener((p, w, hh) -> ajuster(w, hh));
            mp.setOnCompletionListener(p -> finish());
            mp.setOnErrorListener((p, quoi, extra) -> {
                finish();
                return true;
            });
            mp.prepareAsync();
        } catch (IOException | RuntimeException e) {
            finish();
        }
    }

    /** Toute la vidéo visible, sans la déformer (bandes noires si besoin). */
    private void ajuster(int w, int h) {
        int ew = racine.getWidth(), eh = racine.getHeight();
        if (w <= 0 || h <= 0 || ew == 0 || eh == 0) return;
        float k = Math.min((float) ew / w, (float) eh / h);
        surface.setLayoutParams(new FrameLayout.LayoutParams(Math.round(w * k), Math.round(h * k), Gravity.CENTER));
    }

    private void liberer() {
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
        lire(h);
    }

    @Override
    public void surfaceChanged(SurfaceHolder h, int format, int w, int hh) {
    }

    @Override
    public void surfaceDestroyed(SurfaceHolder h) {
        surfacePrete = false;
        liberer();
    }

    @Override
    protected void onStop() {
        super.onStop();
        liberer();
        finish();
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        // Le volume reste le volume ; toute autre touche saute l'intro (à son relâchement).
        if (Volume.estTouche(e.getKeyCode())) return super.dispatchKeyEvent(e);
        if (e.getAction() == KeyEvent.ACTION_DOWN) appuiVu = true;
        else if (e.getAction() == KeyEvent.ACTION_UP && appuiVu) finish();
        return true;
    }
}
