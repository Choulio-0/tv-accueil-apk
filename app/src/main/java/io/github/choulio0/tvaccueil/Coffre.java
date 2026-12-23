package io.github.choulio0.tvaccueil;

import android.util.Base64;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Chiffre ce qui ne doit pas passer en clair sur le Wi-Fi (les clés de recherche, routes /cles) : AES-256-GCM
 * avec une clé tirée de la clé secrète de l'appareil (HMAC-SHA256 de « tvaccueil:cles »). Même code dans
 * l'accueil de la TV et dans l'appli Télécommande. Format : base64(iv de 12 octets + texte chiffré).
 */
final class Coffre {
    private static final SecureRandom HASARD = new SecureRandom();

    private Coffre() {
    }

    private static SecretKeySpec cle(byte[] secretAppareil) throws GeneralSecurityException {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secretAppareil, "HmacSHA256"));
        return new SecretKeySpec(mac.doFinal("tvaccueil:cles".getBytes(StandardCharsets.UTF_8)), "AES");
    }

    static String chiffrer(byte[] secretAppareil, String texte) throws GeneralSecurityException {
        byte[] iv = new byte[12];
        HASARD.nextBytes(iv);
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, cle(secretAppareil), new GCMParameterSpec(128, iv));
        byte[] x = c.doFinal(texte.getBytes(StandardCharsets.UTF_8));
        byte[] tout = new byte[iv.length + x.length];
        System.arraycopy(iv, 0, tout, 0, iv.length);
        System.arraycopy(x, 0, tout, iv.length, x.length);
        return Base64.encodeToString(tout, Base64.NO_WRAP);
    }

    static String dechiffrer(byte[] secretAppareil, String b64) throws GeneralSecurityException {
        byte[] tout;
        try {
            tout = Base64.decode(b64, Base64.DEFAULT);
        } catch (IllegalArgumentException e) {
            throw new GeneralSecurityException(e);
        }
        if (tout.length < 12 + 16) throw new GeneralSecurityException("trop court");
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE, cle(secretAppareil), new GCMParameterSpec(128, tout, 0, 12));
        return new String(c.doFinal(tout, 12, tout.length - 12), StandardCharsets.UTF_8);
    }
}
