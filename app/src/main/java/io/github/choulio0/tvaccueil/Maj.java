package io.github.choulio0.tvaccueil;

import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * « Mettre à jour l'accueil » : cherche la dernière version publiée dans le dépôt public des APK et l'installe.
 * L'accueil va là sur Internet seulement quand on appuie sur le bouton.
 * Android vérifie lui-même que l'APK a la même signature ; il refuse tout autre fichier.
 */
final class Maj {
    private static final String JOURNAL = "TvAccueilMaj";
    private static final Handler principal = new Handler(Looper.getMainLooper());

    /** Ce que fait la mise à jour (« Recherche… »), null = rien à dire. Fil de l'écran seulement, comme le reste. */
    private static String etat;
    private static boolean occupe;
    /** Appelé quand le texte change. */
    static Runnable ecouteur;

    private Maj() {
    }

    /** Le texte à droite du bouton. */
    static String texte(Context c) {
        if (etat != null) return etat;
        return nom(c).isEmpty() ? "Version " + version(c) : nom(c) + " (" + version(c) + ")";
    }

    /** La popup s'ouvre : on oublie le résultat de la dernière fois. */
    static void oublier() {
        if (!occupe) etat = null;
    }

    static void lancer(Context contexte) {
        if (occupe) return;
        Context c = contexte.getApplicationContext();
        if (!c.getPackageManager().canRequestPackageInstalls()) {
            demanderDroit(contexte);
            return;
        }
        occupe = true;
        dire("Recherche…");
        new Thread(() -> {
            try {
                int derniere = derniereVersion(c);
                if (derniere <= version(c)) {
                    finir(derniere == 0 ? "Aucune version publiée" : "À jour (" + (nom(c).isEmpty() ? "version " + version(c) : nom(c)) + ")");
                    return;
                }
                String nom = nomPublie(c, derniere);
                principal.post(() -> dire(nom.isEmpty() ? "Téléchargement…" : "« " + nom + " » arrive…"));
                installer(c, derniere);
                // La suite arrive dans Retour.
                finir("Confirme l'installation");
            } catch (IOException | RuntimeException e) {
                Log.w(JOURNAL, "mise à jour", e);
                finir("Échec : vérifie Internet");
            }
        }, "maj").start();
    }

    /** La première fois : Android veut qu'on autorise l'accueil à installer des applis. */
    private static void demanderDroit(Context c) {
        Bulle.montrer(c, "Autorise « " + c.getString(R.string.app_name)
                + " » à installer des applis, puis reviens et recommence");
        try {
            c.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + c.getPackageName())));
        } catch (RuntimeException e) {
            try {
                c.startActivity(new Intent(Settings.ACTION_SECURITY_SETTINGS));
            } catch (RuntimeException e2) {
                Log.w(JOURNAL, "réglages", e2);
                dire("À autoriser dans les Paramètres");
            }
        }
    }

    private static int version(Context c) {
        try {
            PackageInfo p = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            return (int) p.getLongVersionCode();
        } catch (PackageManager.NameNotFoundException e) {
            return 0;
        }
    }

    /** Écrit dans le manifeste au build. Object : Android lit un nom comme « 2027 » en nombre. */
    private static String duManifeste(Context c, String cle) {
        try {
            Object o = c.getPackageManager().getApplicationInfo(c.getPackageName(), PackageManager.GET_META_DATA)
                    .metaData.get(cle);
            return o == null ? "" : o.toString();
        } catch (PackageManager.NameNotFoundException e) {
            return "";
        }
    }

    /** Le nom de cette version (-Pnom=…), « » si elle n'en a pas. */
    private static String nom(Context c) {
        return duManifeste(c, "nom");
    }

    /** Le dépôt GitHub des mises à jour (-Pdepot=…) : une copie du projet a le sien. */
    private static String depot(Context c) {
        return "https://github.com/" + duManifeste(c, "depot");
    }

    /** Le nom de la version à télécharger, lu dans son titre sur GitHub. Pas de réponse : « », on télécharge quand même. */
    private static String nomPublie(Context c, int version) {
        HttpURLConnection h = null;
        try {
            h = ouvrir("https://api.github.com/repos/" + duManifeste(c, "depot") + "/releases/tags/v" + version);
            h.setConnectTimeout(5_000);
            h.setReadTimeout(5_000);
            try (InputStream in = h.getInputStream()) {
                return Textes.nomDuTitre(new JSONObject(lire(in)).optString("name"));
            }
        } catch (IOException | JSONException e) {
            Log.w(JOURNAL, "nom de la version", e);
            return "";
        } finally {
            if (h != null) h.disconnect();
        }
    }

    /** GitHub renvoie …/releases/latest vers …/releases/tag/v64 : pas besoin de son API (limitée par adresse). */
    private static int derniereVersion(Context c) throws IOException {
        HttpURLConnection h = ouvrir(depot(c) + "/releases/latest");
        h.setInstanceFollowRedirects(false);
        try {
            int code = h.getResponseCode();
            if (code < 300 || code >= 400) throw new IOException("GitHub répond " + code);
            return numero(h.getHeaderField("Location"));
        } finally {
            h.disconnect();
        }
    }

    /** « …/releases/tag/v64 » → 64 ; 0 = aucune version publiée. */
    static int numero(String adresse) {
        if (adresse == null || !adresse.matches(".*/releases/tag/v\\d{1,9}")) return 0;
        return Integer.parseInt(adresse.substring(adresse.lastIndexOf('v') + 1));
    }

    /** Tout le texte d'une réponse. */
    static String lire(InputStream in) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] b = new byte[8 * 1024];
        for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n);
        return new String(o.toByteArray(), StandardCharsets.UTF_8);
    }

    static HttpURLConnection ouvrir(String adresse) throws IOException {
        HttpURLConnection h = (HttpURLConnection) new URL(adresse).openConnection();
        h.setConnectTimeout(15_000);
        h.setReadTimeout(30_000);
        return h;
    }

    /** Télécharge l'APK droit dans l'installateur d'Android (pas de copie sur la TV). */
    private static void installer(Context c, int version) throws IOException {
        PackageInstaller installateur = c.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams p =
                new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        p.setAppPackageName(c.getPackageName());
        HttpURLConnection h = ouvrir(depot(c) + "/releases/download/v" + version + "/tv-accueil.apk");
        int id = installateur.createSession(p);
        boolean envoye = false;
        try (PackageInstaller.Session s = installateur.openSession(id)) {
            if (h.getResponseCode() != 200) throw new IOException("GitHub répond " + h.getResponseCode());
            long attendu = h.getContentLengthLong(), recu = 0;
            try (InputStream in = h.getInputStream(); OutputStream out = s.openWrite("accueil", 0, -1)) {
                byte[] b = new byte[64 * 1024];
                for (int n; (n = in.read(b)) > 0; recu += n) out.write(b, 0, n);
                s.fsync(out);
            }
            if (attendu >= 0 && recu != attendu) throw new IOException("téléchargement coupé");
            // Android ajoute sa réponse à l'intention : elle doit être modifiable (à préciser depuis Android 12).
            int drapeaux = PendingIntent.FLAG_UPDATE_CURRENT
                    | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
            s.commit(PendingIntent.getBroadcast(c, id, new Intent(c, Retour.class), drapeaux).getIntentSender());
            envoye = true;
        } finally {
            h.disconnect();
            if (!envoye) installateur.abandonSession(id);
        }
    }

    private static void finir(String texte) {
        principal.post(() -> {
            occupe = false;
            dire(texte);
        });
    }

    private static void dire(String texte) {
        etat = texte;
        if (ecouteur != null) ecouteur.run();
    }

    /** Les réponses de l'installateur : demander la confirmation, ou dire pourquoi ça n'a pas marché. */
    public static final class Retour extends BroadcastReceiver {
        @Override
        @SuppressWarnings("deprecation")
        public void onReceive(Context c, Intent i) {
            int statut = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
            if (statut == PackageInstaller.STATUS_SUCCESS) return;
            if (statut == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                Intent confirmer = i.getParcelableExtra(Intent.EXTRA_INTENT);
                if (confirmer == null) return;
                try {
                    ServiceVolume.pourLancer(c).startActivity(confirmer.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                } catch (RuntimeException e) {
                    Log.w(JOURNAL, "confirmation", e);
                    dire("Échec de l'installation");
                }
                return;
            }
            Log.w(JOURNAL, "refus " + statut + " : " + i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE));
            dire(statut == PackageInstaller.STATUS_FAILURE_ABORTED ? "Annulée"
                    : statut == PackageInstaller.STATUS_FAILURE_STORAGE ? "Pas assez de place sur la TV"
                    : statut == PackageInstaller.STATUS_FAILURE_CONFLICT ? "Refusée : signature différente"
                    : "Échec de l'installation");
        }
    }
}
