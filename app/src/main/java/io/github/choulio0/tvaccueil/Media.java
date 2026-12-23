package io.github.choulio0.tvaccueil;

import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.Context;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.SystemClock;
import android.util.Log;
import android.view.KeyEvent;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Précédent, Suivant et Lecture/Pause de l'appli Télécommande.
 * Les touches 87/88 envoyées par le protocole Google arrivent d'abord à l'appli à l'écran ; Android ne les
 * passe à son lecteur que si elle les laisse filer. YouTube et Netflix les comprennent. Disney+ et Spotify
 * les gardent sans rien en faire (essayé sur une vraie TV), et Spotify garde même Lecture/Pause. Pour ces applis, l'accueil
 * commande directement leur lecteur (MediaSession) : titre ou épisode suivant s'il sait le faire, sinon avance ou
 * recul de 10 s ; dans Spotify, lecture ou pause selon ce qu'il fait.
 * Il faut pour ça « l'accès aux notifications » ({@link EcouteMedia}, donné par tvac). Sans lui, la touche
 * est donnée à Android, qui la passe au lecteur qui a joué en dernier.
 */
final class Media {
    static final String JOURNAL = "TvAccueilMedia";
    /** Le saut quand le lecteur ne sait pas passer au titre suivant (Disney+ pendant un film…). */
    static final long SAUT = 10_000;
    /**
     * Les applis où les touches Précédent / Suivant de la télécommande Google marchent déjà (même liste dans
     * Tv.java de l'appli Télécommande, à garder pareille).
     */
    private static final Set<String> TOUCHES = new HashSet<>(Arrays.asList(
            "com.google.android.youtube.tv", "com.google.android.youtube.tvunplugged", "com.netflix.ninja"));
    /**
     * Lecture/Pause marche partout avec la touche Google, sauf dans Spotify (essayé sur une vraie TV) : seul Spotify passe
     * par son lecteur.
     */
    static final String SPOTIFY = "com.spotify.tv.android";
    /** Les applis qui gardent Précédent / Suivant sans rien en faire (essayé sur une vraie TV). */
    private static final Set<String> IGNORENT = new HashSet<>(Arrays.asList("com.disney.disneyplus", SPOTIFY));

    private Media() {
    }

    /** L'accueil a-t-il le droit de commander les lecteurs des autres applis ? */
    static boolean acces(Context c) {
        try {
            NotificationManager nm = c.getSystemService(NotificationManager.class);
            return nm != null && nm.isNotificationListenerAccessGranted(new ComponentName(c, EcouteMedia.class));
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** Ce que l'appli Télécommande demande : POST /media {sens}. */
    enum Sens {
        SUIVANT(KeyEvent.KEYCODE_MEDIA_NEXT), PRECEDENT(KeyEvent.KEYCODE_MEDIA_PREVIOUS),
        LECTURE(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE);

        final int touche;

        Sens(int touche) {
            this.touche = touche;
        }

        /** "suivant", "precedent" ou "lecture" ; null sinon. */
        static Sens de(String s) {
            if ("suivant".equals(s)) return SUIVANT;
            if ("precedent".equals(s)) return PRECEDENT;
            if ("lecture".equals(s)) return LECTURE;
            return null;
        }
    }

    /**
     * {@code affichee} = paquet de l'appli à l'écran (ou null).
     * Réponse : "touche" (l'appli Télécommande envoie la touche Google, comme avant), "suivant" / "precedent"
     * (le lecteur a changé de titre), "avance" / "recul" (10 s), "lecture" / "pause", "bouton" (touche donnée
     * au lecteur lui-même), "systeme" (touche donnée à Android, qui la passe au lecteur qui a joué en dernier).
     */
    static String commander(Context c, String affichee, Sens sens) {
        // Une fenêtre du système (barre de son de la TV…) : on ne sait pas quelle appli est dessous.
        if ("com.android.systemui".equals(affichee)) affichee = null;
        if (sens == Sens.LECTURE ? !SPOTIFY.equals(affichee) : affichee != null && TOUCHES.contains(affichee)) {
            return "touche";
        }
        boolean accueil = affichee == null || affichee.equals(c.getPackageName());
        MediaController m = acces(c) ? lecteur(c, affichee, accueil) : null;
        String r;
        if (m != null) {
            r = commander(m, sens);
        } else if (affichee != null && IGNORENT.contains(affichee)) {
            // Pas d'accès aux lecteurs (tvac pas relancé) : la touche Google n'y fait rien, Android la donne
            // au lecteur qui a joué en dernier (sans doute celui de l'appli à l'écran).
            r = toucheSysteme(c, sens.touche);
        } else {
            // Une autre appli sans lecteur visible : la touche Google, comme avant.
            r = "touche";
        }
        Log.i(JOURNAL, sens + " : écran " + affichee + ", lecteur "
                + (m == null ? "aucun" : m.getPackageName() + " (actions " + actions(m) + ")") + " → " + r);
        return r;
    }

    /**
     * Le lecteur à commander : celui de l'appli à l'écran. Sur l'accueil (ou si on ne sait pas ce qui est à
     * l'écran) : celui qui joue, sinon le dernier mis en pause. Null s'il n'y en a pas (jamais celui d'une autre
     * appli que celle à l'écran).
     */
    private static MediaController lecteur(Context c, String affichee, boolean accueil) {
        List<MediaController> liste;
        try {
            MediaSessionManager msm = c.getSystemService(MediaSessionManager.class);
            if (msm == null) return null;
            liste = msm.getActiveSessions(new ComponentName(c, EcouteMedia.class));
        } catch (RuntimeException e) {
            Log.w(JOURNAL, "lecteurs illisibles", e);
            return null;
        }
        MediaController joue = null, pause = null;
        for (MediaController m : liste) {
            if (m.getPackageName().equals(affichee)) return m;
            PlaybackState s = m.getPlaybackState();
            int etat = s == null ? PlaybackState.STATE_NONE : s.getState();
            if (joue == null && etat == PlaybackState.STATE_PLAYING) joue = m;
            if (pause == null && etat == PlaybackState.STATE_PAUSED) pause = m;
        }
        if (!accueil) return null;
        return joue != null ? joue : pause;
    }

    private static String commander(MediaController m, Sens sens) {
        PlaybackState s = m.getPlaybackState();
        long a = actions(m);
        MediaController.TransportControls t = m.getTransportControls();
        if (sens == Sens.LECTURE) {
            if ((a & (PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_PLAY_PAUSE)) != 0) {
                int etat = s == null ? PlaybackState.STATE_NONE : s.getState();
                if (etat == PlaybackState.STATE_PLAYING || etat == PlaybackState.STATE_BUFFERING) {
                    t.pause();
                    return "pause";
                }
                t.play();
                return "lecture";
            }
            return bouton(m, sens.touche);
        }
        boolean suivant = sens == Sens.SUIVANT;
        // 1. Titre ou épisode suivant / précédent, si le lecteur le propose.
        if ((a & (suivant ? PlaybackState.ACTION_SKIP_TO_NEXT : PlaybackState.ACTION_SKIP_TO_PREVIOUS)) != 0) {
            if (suivant) t.skipToNext();
            else t.skipToPrevious();
            return suivant ? "suivant" : "precedent";
        }
        // 2. Sinon 10 s plus loin ou plus tôt.
        long pos = position(s);
        if ((a & PlaybackState.ACTION_SEEK_TO) != 0 && pos >= 0) {
            long cible = pos + (suivant ? SAUT : -SAUT);
            MediaMetadata md = m.getMetadata();
            long duree = md == null ? 0 : md.getLong(MediaMetadata.METADATA_KEY_DURATION);
            if (duree > 0) cible = Math.min(cible, duree);
            t.seekTo(Math.max(0, cible));
            return suivant ? "avance" : "recul";
        }
        if ((a & (suivant ? PlaybackState.ACTION_FAST_FORWARD : PlaybackState.ACTION_REWIND)) != 0) {
            if (suivant) t.fastForward();
            else t.rewind();
            return suivant ? "avance" : "recul";
        }
        // 3. Le lecteur ne dit pas ce qu'il sait faire : on lui donne la touche à lui directement.
        return bouton(m, sens.touche);
    }

    private static String bouton(MediaController m, int k) {
        m.dispatchMediaButtonEvent(new KeyEvent(KeyEvent.ACTION_DOWN, k));
        m.dispatchMediaButtonEvent(new KeyEvent(KeyEvent.ACTION_UP, k));
        return "bouton";
    }

    private static long actions(MediaController m) {
        PlaybackState s = m.getPlaybackState();
        return s == null ? 0 : s.getActions();
    }

    /** Position actuelle du lecteur (ms), ou -1 si inconnue. */
    private static long position(PlaybackState s) {
        if (s == null || s.getPosition() < 0) return -1;
        long pos = s.getPosition();
        long maj = s.getLastPositionUpdateTime();
        if (s.getState() == PlaybackState.STATE_PLAYING && maj > 0) {
            pos += (long) ((SystemClock.elapsedRealtime() - maj) * s.getPlaybackSpeed());
        }
        return pos;
    }

    /** Sans accès aux lecteurs : la touche va au lecteur qui a joué en dernier (choisi par Android). */
    private static String toucheSysteme(Context c, int k) {
        AudioManager am = c.getSystemService(AudioManager.class);
        if (am == null) return "touche";
        try {
            am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, k));
            am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, k));
        } catch (RuntimeException e) {
            return "touche";
        }
        return "systeme";
    }
}
