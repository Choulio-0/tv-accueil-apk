package io.github.choulio0.tvaccueil;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.media.AudioManager;
import android.util.Log;
import android.view.KeyEvent;

/**
 * Le son reste réglé par la TV elle-même (touches, maintien, sa propre barre) : sur cette Hisense, c'est elle qui
 * gère les touches de volume. On écoute seulement l'annonce « le volume a changé » d'Android pour montrer notre
 * barre, qu'on peut placer sur celle de la TV (réglage « Ajuster la barre de volume »).
 */
final class Volume {
    interface Affichage {
        void montrer(int pourcent, boolean muet);
    }

    static final String JOURNAL = "TVAccueil";
    private static final String CHANGEMENT = "android.media.VOLUME_CHANGED_ACTION";
    private static final String CHANGEMENT_MUET = "android.media.STREAM_MUTE_CHANGED_ACTION";

    private final AudioManager audio;
    private final Affichage affichage;
    private Context ecoute;

    private final BroadcastReceiver changement = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            int flux = i.getIntExtra("android.media.EXTRA_VOLUME_STREAM_TYPE", -1);
            if (flux != AudioManager.STREAM_MUSIC) return;
            if (CHANGEMENT.equals(i.getAction())) {
                int v = i.getIntExtra("android.media.EXTRA_VOLUME_STREAM_VALUE", -1);
                int avant = i.getIntExtra("android.media.EXTRA_PREV_VOLUME_STREAM_VALUE", -2);
                if (v == avant) return;
            }
            montrer();
        }
    };

    Volume(Context c, Affichage affichage) {
        this.audio = c.getApplicationContext().getSystemService(AudioManager.class);
        this.affichage = affichage;
        if (audio != null) {
            Log.i(JOURNAL, "volume : niveau " + niveau() + "/" + audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                    + ", fixe=" + audio.isVolumeFixed());
        }
    }

    static boolean estTouche(int code) {
        return code == KeyEvent.KEYCODE_VOLUME_UP || code == KeyEvent.KEYCODE_VOLUME_DOWN
                || code == KeyEvent.KEYCODE_VOLUME_MUTE;
    }

    /** Montre la barre à chaque changement du son. */
    void ecouter(Context c) {
        if (ecoute != null || audio == null) return;
        ecoute = c;
        IntentFilter f = new IntentFilter(CHANGEMENT);
        f.addAction(CHANGEMENT_MUET);
        c.registerReceiver(changement, f);
    }

    void plusEcouter() {
        if (ecoute == null) return;
        try {
            ecoute.unregisterReceiver(changement);
        } catch (IllegalArgumentException ignore) {
            // Pas inscrit.
        }
        ecoute = null;
    }

    /** Demande à la TV d'afficher sa barre sans changer le son (pour régler la nôtre dessus). */
    void montrerBarreTv() {
        if (audio == null) return;
        try {
            audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_SAME, AudioManager.FLAG_SHOW_UI);
        } catch (RuntimeException ignore) {
            // Refusé : on montre juste la nôtre.
        }
    }

    void montrer() {
        if (audio == null) return;
        int max = Math.max(1, audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
        affichage.montrer(Math.round(100f * niveau() / max), audio.isStreamMute(AudioManager.STREAM_MUSIC));
    }

    private int niveau() {
        return audio.getStreamVolume(AudioManager.STREAM_MUSIC);
    }
}
