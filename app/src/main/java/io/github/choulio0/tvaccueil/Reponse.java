package io.github.choulio0.tvaccueil;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/** Une réponse HTTP du {@link Serveur} : JSON le plus souvent, ou une image. */
final class Reponse {
    final int code;
    private final String type;
    final byte[] corps;

    Reponse(int code, String type, byte[] corps) {
        this.code = code;
        this.type = type;
        this.corps = corps;
    }

    static Reponse json(int code, JSONObject o) {
        return new Reponse(code, "application/json; charset=utf-8", o.toString().getBytes(StandardCharsets.UTF_8));
    }

    static Reponse erreur(int code, String erreur) {
        JSONObject o = new JSONObject();
        try {
            o.put("erreur", erreur);
        } catch (JSONException ignore) {
            // Impossible avec une chaîne.
        }
        return json(code, o);
    }

    static Reponse ok() throws JSONException {
        JSONObject r = new JSONObject();
        r.put("ok", true);
        return Reponse.json(200, r);
    }

    /** Une image JPEG lue sur le disque ; 404 avec cette erreur si elle ne se lit pas. */
    static Reponse jpeg(File f, String erreur) {
        try {
            return new Reponse(200, "image/jpeg", Files.readAllBytes(f.toPath()));
        } catch (IOException e) {
            return erreur(404, erreur);
        }
    }

    void ecrire(OutputStream out) throws IOException {
        String statut;
        switch (code) {
            case 200: statut = "OK"; break;
            case 400: statut = "Bad Request"; break;
            case 401: statut = "Unauthorized"; break;
            case 403: statut = "Forbidden"; break;
            case 404: statut = "Not Found"; break;
            case 413: statut = "Payload Too Large"; break;
            case 507: statut = "Insufficient Storage"; break;
            default: statut = "Error"; break;
        }
        String tete = "HTTP/1.1 " + code + " " + statut + "\r\n"
                + "Content-Type: " + type + "\r\n"
                + "Content-Length: " + corps.length + "\r\n"
                + "Cache-Control: no-store\r\n"
                + "Connection: close\r\n\r\n";
        out.write(tete.getBytes(StandardCharsets.ISO_8859_1));
        out.write(corps);
        out.flush();
    }
}
