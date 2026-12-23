package io.github.choulio0.tvaccueil;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** Une demande HTTP reçue par le {@link Serveur} (écrite à la main : pas de bibliothèque). */
final class Demande {
    String methode, cible, chemin;
    private final Map<String, String> entetes = new HashMap<>();
    final Map<String, String> params = new HashMap<>();
    byte[] corps = new byte[0];
    /** Envoi d'un fond ou de l'intro seulement : le corps, pas encore lu, et sa taille. */
    InputStream flux;
    long taille;

    String entete(String nom) {
        return entetes.get(nom.toLowerCase(Locale.ROOT));
    }

    JSONObject json() throws JSONException {
        return corps.length == 0 ? new JSONObject() : new JSONObject(new String(corps, StandardCharsets.UTF_8));
    }

    static Demande lire(InputStream in) throws IOException {
        String ligne = ligne(in);
        if (ligne == null) return null;
        String[] p = ligne.split(" ");
        if (p.length < 2) return null;
        Demande d = new Demande();
        d.methode = p[0].toUpperCase(Locale.ROOT);
        d.cible = p[1];
        int q = d.cible.indexOf('?');
        d.chemin = q < 0 ? d.cible : d.cible.substring(0, q);
        if (q >= 0) {
            for (String kv : d.cible.substring(q + 1).split("&")) {
                int e = kv.indexOf('=');
                if (e <= 0) continue;
                try {
                    d.params.put(kv.substring(0, e), java.net.URLDecoder.decode(kv.substring(e + 1), "UTF-8"));
                } catch (IllegalArgumentException mal) {
                    return null; // « %zz »
                }
            }
        }
        int total = 0;
        String l;
        while ((l = ligne(in)) != null && !l.isEmpty()) {
            total += l.length();
            if (total > 16 * 1024) return null;
            int c = l.indexOf(':');
            if (c > 0) d.entetes.put(l.substring(0, c).trim().toLowerCase(Locale.ROOT), l.substring(c + 1).trim());
        }
        String lg = d.entete("content-length");
        long n = 0;
        if (lg != null) {
            try {
                n = Long.parseLong(lg);
            } catch (NumberFormatException e) {
                return null;
            }
        }
        if ((Serveur.ENVOI.equals(d.chemin) || Serveur.ENVOI_INTRO.equals(d.chemin)
                || Serveur.ENVOI_WEB.equals(d.chemin) || Serveur.ENVOI_INTRO_WEB.equals(d.chemin)) && "POST".equals(d.methode)) {
            // Le fichier reste dans le flux : il sera lu (et vérifié) seulement si la demande est acceptée.
            if (n < 0) return null;
            d.flux = in;
            d.taille = n;
            return d;
        }
        boolean photo = "/profil/photo".equals(d.chemin) || "/web/photo".equals(d.chemin);
        if (n < 0 || n > (photo ? Serveur.PHOTO_MAX : Serveur.CORPS_MAX)) return null;
        byte[] corps = new byte[(int) n];
        int lu = 0;
        while (lu < n) {
            int k = in.read(corps, lu, (int) n - lu);
            if (k < 0) return null;
            lu += k;
        }
        d.corps = corps;
        return d;
    }

    /** Une ligne terminée par CRLF (ou LF), en ISO-8859-1. Null en fin de flux. */
    private static String ligne(InputStream in) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream(128);
        int c;
        while ((c = in.read()) >= 0) {
            if (c == '\n') break;
            if (c != '\r') b.write(c);
            if (b.size() > 8192) return null;
        }
        if (c < 0 && b.size() == 0) return null;
        return b.toString("ISO-8859-1");
    }
}
