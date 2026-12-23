package io.github.choulio0.tvaccueil;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;
import android.util.Log;

import org.json.JSONException;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import javax.crypto.KeyAgreement;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Les appareils connectés (tablette, téléphones) et leur appairage par code à 4 chiffres.
 *
 * L'appareil envoie sa clé publique, la TV la sienne (échange ECDH) et affiche un code. La clé secrète de
 * l'appareil = HMAC(secret ECDH, « tvaccueil: » + code) : le code ne passe jamais sur le réseau. L'appareil
 * prouve qu'il a le bon code en signant /appairage/fin avec cette clé. 3 essais, 3 minutes.
 */
final class Appareils {
    static final int ACCEPTE = -1;
    static final int REFUSE = -2;
    private static final int ESSAIS = 3;
    private static final long DUREE = 3 * 60 * 1000L;
    private static final String PREFS = "appareils";

    /** L'appairage en cours (un seul à la fois). */
    private static final class Attente {
        String appareil, nom, code;
        byte[] partage;
        int essais;
        long debut;
    }

    private static Attente attente;

    private Appareils() {
    }

    /** Début d'appairage : renvoie la clé publique de la TV (base64), ou null si la demande est mauvaise. */
    static synchronized String debut(Context c, String appareil, String nom, String clePublique) {
        if (appareil == null || appareil.isEmpty() || appareil.length() > 64 || clePublique == null) return null;
        try {
            KeyPairGenerator g = KeyPairGenerator.getInstance("EC");
            g.initialize(new ECGenParameterSpec("secp256r1"));
            KeyPair kp = g.generateKeyPair();
            PublicKey autre = KeyFactory.getInstance("EC")
                    .generatePublic(new X509EncodedKeySpec(Base64.decode(clePublique, Base64.DEFAULT)));
            KeyAgreement ka = KeyAgreement.getInstance("ECDH");
            ka.init(kp.getPrivate());
            ka.doPhase(autre, true);
            Attente a = new Attente();
            a.appareil = appareil;
            a.nom = nom == null || nom.trim().isEmpty() ? "Un appareil" : nom.trim();
            a.partage = ka.generateSecret();
            a.code = String.format(Locale.ROOT, "%04d", new SecureRandom().nextInt(10000));
            a.debut = System.currentTimeMillis();
            attente = a;
            CodeAppareil.montrer(c, a.code, a.nom);
            return Base64.encodeToString(kp.getPublic().getEncoded(), Base64.NO_WRAP);
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            Log.w(Serveur.JOURNAL, "appairage impossible", e);
            return null;
        }
    }

    /**
     * Fin d'appairage : ACCEPTE si la signature prouve le bon code, REFUSE si rien n'est en attente
     * (Retour sur la TV, trop d'essais, trop tard), sinon le nombre d'essais qui restent.
     */
    static synchronized int fin(Context c, String appareil, String methode, String cible, String heure,
                                String signature, byte[] corps) {
        Attente a = attente;
        if (a == null || appareil == null || !appareil.equals(a.appareil)
                || System.currentTimeMillis() - a.debut > DUREE) {
            return REFUSE;
        }
        byte[] secret = hmac(a.partage, ("tvaccueil:" + a.code).getBytes(StandardCharsets.UTF_8));
        String attendue = signer(secret, methode, cible, heure == null ? "" : heure, corps);
        if (signature != null && MessageDigest.isEqual(attendue.getBytes(StandardCharsets.US_ASCII),
                signature.toLowerCase(Locale.ROOT).getBytes(StandardCharsets.US_ASCII))) {
            enregistrer(c, a.appareil, a.nom, secret);
            attente = null;
            CodeAppareil.reussi();
            return ACCEPTE;
        }
        a.essais++;
        if (a.essais >= ESSAIS) {
            attente = null;
            CodeAppareil.fermer();
            return REFUSE;
        }
        return ESSAIS - a.essais;
    }

    /** Retour sur la popup : on oublie l'appairage en cours. */
    static synchronized void refuser() {
        attente = null;
    }

    private static void enregistrer(Context c, String appareil, String nom, byte[] secret) {
        JSONObject o = new JSONObject();
        try {
            o.put("nom", nom);
            o.put("secret", Base64.encodeToString(secret, Base64.NO_WRAP));
            o.put("depuis", System.currentTimeMillis());
        } catch (JSONException ignore) {
            // Impossible.
        }
        prefs(c).edit().putString(appareil, o.toString()).apply();
        Log.i(Serveur.JOURNAL, "appareil connecté : " + nom);
    }

    /** Un appareil connecté, pour la liste de {@link PopupAppareils}. */
    static final class Connu {
        final String id, nom;
        final long depuis;

        Connu(String id, String nom, long depuis) {
            this.id = id;
            this.nom = nom;
            this.depuis = depuis;
        }
    }

    /** Les appareils connectés, le plus récent d'abord. */
    static List<Connu> liste(Context c) {
        List<Connu> l = new ArrayList<>();
        for (String id : prefs(c).getAll().keySet()) {
            try {
                JSONObject o = new JSONObject(prefs(c).getString(id, ""));
                l.add(new Connu(id, o.optString("nom", "Un appareil"), o.optLong("depuis")));
            } catch (JSONException e) {
                l.add(new Connu(id, "Un appareil", 0));
            }
        }
        l.sort((x, y) -> Long.compare(y.depuis, x.depuis));
        return l;
    }

    /** Cet appareil n'a plus accès à la TV, tout de suite. */
    static void oublier(Context c, String appareil) {
        prefs(c).edit().remove(appareil).apply();
    }

    /** La clé secrète d'un appareil connu, ou null. */
    static byte[] secret(Context c, String appareil) {
        if (appareil == null) return null;
        String s = prefs(c).getString(appareil, null);
        if (s == null) return null;
        try {
            return Base64.decode(new JSONObject(s).getString("secret"), Base64.DEFAULT);
        } catch (JSONException | IllegalArgumentException e) {
            return null;
        }
    }

    /** La signature d'une demande (en hexadécimal) : méthode, chemin, heure et corps. Même calcul dans l'appli. */
    static String signer(byte[] secret, String methode, String cible, String heure, byte[] corps) {
        byte[] tete = (methode + "\n" + cible + "\n" + heure + "\n").getBytes(StandardCharsets.UTF_8);
        byte[] tout = new byte[tete.length + corps.length];
        System.arraycopy(tete, 0, tout, 0, tete.length);
        System.arraycopy(corps, 0, tout, tete.length, corps.length);
        byte[] h = hmac(secret, tout);
        StringBuilder b = new StringBuilder(h.length * 2);
        for (byte x : h) b.append(String.format(Locale.ROOT, "%02x", x & 0xFF));
        return b.toString();
    }

    private static byte[] hmac(byte[] cle, byte[] donnees) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(cle, "HmacSHA256"));
            return mac.doFinal(donnees);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
