package io.github.choulio0.tvaccueil;

import android.util.Log;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.util.function.BooleanSupplier;

/** La vitesse d'Internet : télécharge 10 Mo au plus (10 s au plus) chez Cloudflare, seulement quand on le demande. */
final class Vitesse {
    private static final String ADRESSE = "https://speed.cloudflare.com/__down?bytes=10000000";
    private static final long DUREE_MAX = 10_000;

    private Vitesse() {
    }

    /** « 48 Mbit/s », ou « Échec ». Jamais sur le fil de l'écran ; s'arrête dès que « stop » dit vrai. */
    static String mesurer(BooleanSupplier stop) {
        HttpURLConnection h = null;
        try {
            h = Maj.ouvrir(ADRESSE);
            h.setReadTimeout(10_000);
            try (InputStream in = h.getInputStream()) {
                // À partir d'ici : la connexion elle-même ne compte pas.
                long debut = System.nanoTime(), octets = 0, ms = 0;
                byte[] b = new byte[32 * 1024];
                for (int n; ms < DUREE_MAX && !stop.getAsBoolean() && (n = in.read(b)) > 0; ) {
                    octets += n;
                    ms = (System.nanoTime() - debut) / 1_000_000;
                }
                return octets == 0 ? "Échec" : Textes.vitesse(octets, Math.max(1, ms));
            }
        } catch (IOException | RuntimeException e) {
            Log.w("TvAccueilVitesse", "mesure", e);
            return "Échec";
        } finally {
            if (h != null) h.disconnect();
        }
    }
}
