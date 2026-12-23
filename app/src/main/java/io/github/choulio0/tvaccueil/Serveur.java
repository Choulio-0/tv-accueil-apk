package io.github.choulio0.tvaccueil;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.os.Build;
import android.provider.Settings;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Le petit serveur de l'accueil sur le Wi-Fi de la maison, pour l'appli Télécommande (et la page {@link ServeurWeb}
 * pour un téléphone sans l'appli).
 * Il n'accepte que les adresses du réseau local et ne contacte jamais Internet.
 * Tout ce que demande l'appli est signé avec la clé de l'appareil (reçue au moment du code à 4 chiffres).
 * Il tourne dans le processus de l'accueil, que le service d'accessibilité garde en vie.
 */
final class Serveur {
    static final int PORT = 47800;
    static final String JOURNAL = "TvAccueilServeur";
    /** Écart d'heure accepté entre l'appareil et la TV (l'appli corrige son heure avec /info). */
    private static final long ECART_MAX = 10 * 60 * 1000L;
    static final int CORPS_MAX = 64 * 1024;
    /** Une photo de profil (JPEG carré préparé par l'appli, en base64). */
    static final int PHOTO_MAX = 2 * 1024 * 1024;
    /** Un fond envoyé par l'appli : il arrive en flux, sans passer par la mémoire. */
    static final String ENVOI = "/fond/envoyer", ENVOI_INTRO = "/intro/envoyer", ENVOI_WEB = "/web/envoyer",
            ENVOI_INTRO_WEB = "/web/intro/envoyer";

    private static Serveur instance;

    final Context ctx;
    private final ServeurFonds fonds;
    private final ServeurProfils profils;
    private final ServeurWeb web;
    // Un envoi de fond peut prendre un fil pendant plusieurs minutes : de la marge pour le reste.
    private final ExecutorService taches = Executors.newFixedThreadPool(5, r -> {
        Thread t = new Thread(r, "serveur");
        t.setDaemon(true);
        return t;
    });
    /** Les signatures déjà reçues ces 10 dernières minutes (une demande ne sert qu'une fois). */
    private final LinkedHashMap<String, Long> dejaVues = new LinkedHashMap<>();
    List<Appli> applis;
    private long applisLues;

    Serveur(Context c) {
        ctx = c.getApplicationContext();
        fonds = new ServeurFonds(this);
        profils = new ServeurProfils(this);
        web = new ServeurWeb(this, fonds, profils);
    }

    /** Démarre le serveur s'il ne tourne pas encore (appelé par l'accueil et par le service d'accessibilité). */
    static synchronized void demarrer(Context c) {
        if (instance != null) return;
        instance = new Serveur(c);
        Thread t = new Thread(instance::boucle, "serveur-ecoute");
        t.setDaemon(true);
        t.start();
    }

    private void boucle() {
        // Avant d'écouter : aucun envoi ne peut être en cours.
        Fonds.nettoyer(ctx.getExternalFilesDir(null));
        while (true) {
            try (ServerSocket ss = new ServerSocket()) {
                ss.setReuseAddress(true);
                ss.bind(new InetSocketAddress(PORT));
                Log.i(JOURNAL, "à l'écoute sur le port " + PORT);
                while (true) {
                    Socket s = ss.accept();
                    if (!local(s.getInetAddress())) {
                        fermer(s);
                        continue;
                    }
                    taches.execute(() -> servir(s));
                }
            } catch (IOException | RuntimeException e) {
                Log.w(JOURNAL, "écoute interrompue, nouvel essai dans 5 s", e);
            }
            try {
                Thread.sleep(5000);
            } catch (InterruptedException e) {
                return;
            }
        }
    }

    /** Réseau local seulement : 10.x, 172.16-31.x, 192.168.x, liens locaux, et l'appareil lui-même. */
    private static boolean local(InetAddress a) {
        if (a == null) return false;
        if (a.isLoopbackAddress() || a.isSiteLocalAddress() || a.isLinkLocalAddress()) return true;
        if (a instanceof Inet6Address) {
            byte b = a.getAddress()[0];
            return (b & 0xFE) == 0xFC; // fc00::/7
        }
        return false;
    }

    // ---------- Une demande ----------



    private void servir(Socket s) {
        try {
            s.setSoTimeout(15000);
            InputStream in = new BufferedInputStream(s.getInputStream());
            OutputStream out = s.getOutputStream();
            Reponse r;
            Demande d = Demande.lire(in);
            if (d == null) {
                r = Reponse.erreur(400, "demande");
            } else {
                try {
                    r = traiter(d);
                } catch (JSONException | StackOverflowError e) {
                    // StackOverflowError : des milliers de « [ » l'un dans l'autre.
                    r = Reponse.erreur(400, "json");
                } catch (RuntimeException e) {
                    Log.w(JOURNAL, "erreur sur " + d.chemin, e);
                    r = Reponse.erreur(500, "tv");
                }
            }
            r.ecrire(out);
        } catch (IOException e) {
            // Appareil parti en cours de route.
        } catch (RuntimeException | OutOfMemoryError e) {
            // Rien ne doit sortir d'ici : Android fermerait l'accueil et la barre de volume.
            Log.w(JOURNAL, "demande abandonnée", e);
        } finally {
            fermer(s);
        }
    }




    static void fermer(Socket s) {
        try {
            s.close();
        } catch (IOException ignore) {
            // Déjà fermée.
        }
    }

    // ---------- Les routes ----------

    private Reponse traiter(Demande d) throws JSONException {
        String route = d.methode + " " + d.chemin;
        // La page pour un téléphone sans l'appli : pas de signature, mais le code affiché sur la TV.
        if (d.chemin.equals("/") || d.chemin.startsWith("/web/")) return web.traiter(d);
        switch (route) {
            case "GET /info":
                return Reponse.json(200, info());
            case "POST /appairage/debut":
                return appairageDebut(d);
            case "POST /appairage/fin":
                return appairageFin(d);
            default:
                break;
        }
        Reponse refus = verifier(d);
        if (refus != null) return refus;
        switch (route) {
            case "GET /etat":
                return Reponse.json(200, etat());
            case "GET /profils":
                return Reponse.json(200, profils.liste());
            case "GET /profil/photo":
                return profils.photo(d.params.get("id"));
            case "POST /profil/creer":
                return profils.profilCreer(d.json());
            case "POST /profil/prenom":
                return profils.profilPrenom(d.json());
            case "POST /profil/photo":
                return profils.profilPhoto(d.json());
            case "POST /profil/supprimer":
                return profils.profilSupprimer(d.json());
            case "POST /profil/passer":
                return profils.profilPasser(d.json());
            case "GET /profil/dock":
                return profils.dock(d.params.get("id"));
            case "POST /profil/dock":
                return profils.dockEnregistrer(d.json());
            case "GET /profil/liens":
                return profils.liens(d.params.get("id"));
            case "POST /profil/liens":
                return profils.liensEnregistrer(d.json());
            case "GET /cles":
                return clesChiffrees(d, cles());
            case "POST /cles":
                return clesEnregistrer(d);
            case "GET /applis":
                return listeApplis();
            case "GET /icone":
                return icone(d.params.get("p"));
            case "POST /lancer":
                return lancer(d.json().optString("p"));
            case "POST /lien":
                return Reponse.json(200, Liens.ouvrir(ctx, d.json().optString("url")));
            case "POST /texte":
                return texte(d.json());
            case "POST /recherche":
                return Reponse.json(200, Recherche.faire(ctx, d.json().optString("texte"), applis()));
            case "POST /sources":
                return sources();
            case "GET /sources":
                return listeSources();
            case "POST /source":
                return source(d.json().optString("id"));
            case "GET /reglages":
                return Reponse.json(200, reglages());
            case "POST /reglages":
                return reglagesChanger(d.json());
            case "POST /volume/apercu":
                return volumeApercu();
            case "POST /redemarrer":
                return redemarrer();
            case "POST /media":
                return media(d.json().optString("sens"));
            case "POST /veille/voir":
                return ouvrirEcran(ApercuVeille.class, "l'écran de veille");
            case "POST /intro/voir":
                return introVoir();
            case "POST /intro/supprimer":
                return introSupprimer();
            case "POST " + ENVOI_INTRO:
                if (d.params.get("sha") == null) return Reponse.erreur(400, "taille");
                return fonds.introEnvoyer(d);
            case "POST /fond/renommer":
                return fonds.fondRenommer(d.json());
            case "GET /fonds":
                return fonds.liste(d.params.get("id"));
            case "GET /fond/vignette":
                return fonds.vignette(d.params.get("id"), d.params.get("nom"));
            case "POST /fond/choisir":
                return fonds.fondChoisir(d.json());
            case "POST /fond/supprimer":
                return fonds.fondSupprimer(d.json());
            case "POST " + ENVOI:
                // La signature couvre l'adresse, donc l'empreinte : sans elle, le fichier ne serait pas vérifié.
                if (d.params.get("sha") == null) return Reponse.erreur(400, "taille");
                return fonds.fondEnvoyer(d);
            default:
                return Reponse.erreur(404, "route");
        }
    }

    JSONObject info() throws JSONException {
        JSONObject o = new JSONObject();
        o.put("app", "tvaccueil");
        o.put("id", idTv(ctx));
        o.put("nom", nomTv(ctx));
        o.put("heure", System.currentTimeMillis());
        try {
            PackageInfo pi = ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0);
            o.put("version", pi.getLongVersionCode());
        } catch (Exception ignore) {
            // Sans version.
        }
        return o;
    }

    JSONObject etat() throws JSONException {
        JSONObject o = info();
        Profils.Profil p = Profils.courant(ctx);
        if (p != null) {
            o.put("profil", p.id);
            o.put("prenom", p.prenom);
        }
        // L'appli à l'écran de la TV (pour l'en-tête de l'appli Télécommande).
        ServiceVolume s = ServiceVolume.instance;
        String paquet = s == null ? null : s.appliAffichee();
        if (paquet != null) {
            o.put("appli", paquet);
            String nom = null;
            if (paquet.equals(ctx.getPackageName())) {
                nom = "Accueil";
            } else {
                try {
                    PackageManager pm = ctx.getPackageManager();
                    CharSequence n = pm.getApplicationLabel(pm.getApplicationInfo(paquet, 0));
                    if (n != null) nom = n.toString();
                } catch (PackageManager.NameNotFoundException | RuntimeException ignore) {
                    // Sans nom.
                }
            }
            if (nom != null) o.put("appliNom", nom);
        }
        return o;
    }












    // ---------- Les clés de recherche (onglet Chercher de l'appli) ----------

    /**
     * Les clés que l'appli utilise pour chercher sur Internet ; la TV les garde seulement, sans s'en servir. Elles
     * ne passent jamais en clair sur le Wi-Fi : {chiffre} dans les deux sens ({@link Coffre}, clé de l'appareil).
     */
    private static final String[] CLES = {"tmdb", "youtube", "spotifyId", "spotifySecret"};

    /** {tmdb, youtube, spotifyId, spotifySecret} en clair (texte vide = pas de clé). */
    private JSONObject cles() throws JSONException {
        SharedPreferences p = ctx.getSharedPreferences("cles", Context.MODE_PRIVATE);
        JSONObject r = new JSONObject();
        for (String k : CLES) r.put(k, p.getString(k, ""));
        return r;
    }

    /** {chiffre} : les clés chiffrées pour l'appareil qui demande. */
    private Reponse clesChiffrees(Demande d, JSONObject cles) throws JSONException {
        byte[] secret = Appareils.secret(ctx, d.entete("x-appareil"));
        if (secret == null) return Reponse.erreur(401, "inconnu");
        JSONObject r = new JSONObject();
        try {
            r.put("chiffre", Coffre.chiffrer(secret, cles.toString()));
        } catch (java.security.GeneralSecurityException e) {
            return Reponse.erreur(500, "chiffre");
        }
        return Reponse.json(200, r);
    }

    /** {chiffre} = les clés données (les autres restent) ; répond avec toutes les clés, chiffrées. */
    private Reponse clesEnregistrer(Demande d) throws JSONException {
        byte[] secret = Appareils.secret(ctx, d.entete("x-appareil"));
        if (secret == null) return Reponse.erreur(401, "inconnu");
        JSONObject o;
        try {
            o = new JSONObject(Coffre.dechiffrer(secret, d.json().optString("chiffre", "")));
        } catch (java.security.GeneralSecurityException e) {
            return Reponse.erreur(400, "chiffre");
        }
        SharedPreferences.Editor e = ctx.getSharedPreferences("cles", Context.MODE_PRIVATE).edit();
        for (String k : CLES) {
            if (!o.has(k)) continue;
            String v = o.isNull(k) ? "" : o.optString(k, "").trim();
            if (v.length() > 1000) return Reponse.erreur(400, k);
            e.putString(k, v);
        }
        e.commit();
        return clesChiffrees(d, cles());
    }









    /** Un identifiant tiré au hasard une fois : l'appli reconnaît « sa » TV même si l'adresse change. */
    private static synchronized String idTv(Context c) {
        SharedPreferences p = c.getSharedPreferences("serveur", Context.MODE_PRIVATE);
        String id = p.getString("id", null);
        if (id == null) {
            id = UUID.randomUUID().toString();
            p.edit().putString("id", id).apply();
        }
        return id;
    }

    /** Le nom de la TV dans ses paramètres (À propos → Nom de l'appareil), par exemple « Salon ». */
    private static String nomTv(Context c) {
        String n = null;
        try {
            n = Settings.Global.getString(c.getContentResolver(), Settings.Global.DEVICE_NAME);
        } catch (RuntimeException ignore) {
            // Pas de nom.
        }
        return n == null || n.trim().isEmpty() ? Build.MODEL : n.trim();
    }

    private Reponse appairageDebut(Demande d) throws JSONException {
        JSONObject o = d.json();
        String cle = Appareils.debut(ctx, o.optString("appareil"), o.optString("nom"), o.optString("cle"));
        if (cle == null) return Reponse.erreur(400, "appairage");
        JSONObject r = new JSONObject();
        r.put("cle", cle);
        r.put("nom", nomTv(ctx));
        return Reponse.json(200, r);
    }

    private Reponse appairageFin(Demande d) throws JSONException {
        int reste = Appareils.fin(ctx, d.entete("x-appareil"), d.methode, d.cible, d.entete("x-heure"),
                d.entete("x-signature"), d.corps);
        if (reste == Appareils.ACCEPTE) {
            JSONObject r = new JSONObject();
            r.put("ok", true);
            r.put("nom", nomTv(ctx));
            return Reponse.json(200, r);
        }
        JSONObject r = new JSONObject();
        if (reste == Appareils.REFUSE) {
            r.put("erreur", "refuse");
        } else {
            r.put("erreur", "code");
            r.put("reste", reste);
        }
        return Reponse.json(403, r);
    }

    /** Null si la demande est bien signée par un appareil connu ; sinon le refus à renvoyer. */
    private Reponse verifier(Demande d) throws JSONException {
        String appareil = d.entete("x-appareil");
        String heure = d.entete("x-heure");
        String signature = d.entete("x-signature");
        byte[] secret = Appareils.secret(ctx, appareil);
        if (secret == null || heure == null || signature == null) return Reponse.erreur(401, "inconnu");
        long h;
        try {
            h = Long.parseLong(heure);
        } catch (NumberFormatException e) {
            return Reponse.erreur(401, "heure");
        }
        long maintenant = System.currentTimeMillis();
        if (Math.abs(maintenant - h) > ECART_MAX) {
            JSONObject r = new JSONObject();
            r.put("erreur", "heure");
            r.put("heure", maintenant);
            return Reponse.json(401, r);
        }
        String attendue = Appareils.signer(secret, d.methode, d.cible, heure, d.corps);
        if (!MessageDigest.isEqual(attendue.getBytes(StandardCharsets.US_ASCII),
                signature.toLowerCase(Locale.ROOT).getBytes(StandardCharsets.US_ASCII))) {
            return Reponse.erreur(401, "signature");
        }
        synchronized (dejaVues) {
            Iterator<Map.Entry<String, Long>> it = dejaVues.entrySet().iterator();
            while (it.hasNext()) {
                if (maintenant - it.next().getValue() > 2 * ECART_MAX) it.remove();
                else break;
            }
            if (dejaVues.containsKey(attendue)) return Reponse.erreur(401, "rejouee");
            dejaVues.put(attendue, maintenant);
        }
        return null;
    }

    synchronized List<Appli> applis() {
        long t = System.currentTimeMillis();
        if (applis == null || t - applisLues > 30_000) {
            applis = Applis.lister(ctx);
            applisLues = t;
        }
        return applis;
    }

    private Reponse listeApplis() throws JSONException {
        JSONArray liste = new JSONArray();
        for (Appli a : applis()) {
            JSONObject o = new JSONObject();
            o.put("p", a.paquet());
            o.put("n", a.nom);
            liste.put(o);
        }
        JSONObject r = new JSONObject();
        r.put("applis", liste);
        return Reponse.json(200, r);
    }

    Reponse icone(String paquet) {
        if (paquet == null) return Reponse.erreur(400, "paquet");
        for (Appli a : applis()) {
            if (!a.paquet().equals(paquet)) continue;
            Bitmap b = Icones.dessinerMaintenant(ctx, a, 160);
            if (b == null) break;
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
            b.recycle();
            return new Reponse(200, "image/png", o.toByteArray());
        }
        return Reponse.erreur(404, "appli");
    }

    private Reponse lancer(String paquet) throws JSONException {
        for (Appli a : applis()) {
            if (a.paquet().equals(paquet)) return ouvrir(a.intention(), a.nom + " ne s'ouvre pas");
        }
        return Reponse.erreur(404, "appli");
    }

    /** Le bouton Sources de l'appli : l'accueil revient, rangée du haut ouverte sur notre popup Sources. */
    private Reponse sources() throws JSONException {
        return ouvrir(new Intent(ctx, MainActivity.class).putExtra(MainActivity.OUVRIR, "sources")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), "Impossible d'ouvrir les sources");
    }

    /** Ouvre cet écran sur la TV : {resultat: ouvert}, sinon {resultat: rien, message}. */
    private Reponse ouvrir(Intent i, String echec) throws JSONException {
        JSONObject r = new JSONObject();
        try {
            ServiceVolume.pourLancer(ctx).startActivity(i);
            r.put("resultat", "ouvert");
        } catch (RuntimeException e) {
            r.put("resultat", "rien");
            r.put("message", echec);
        }
        return Reponse.json(200, r);
    }

    // ---------- Les sources (choisies dans l'appli, sans passer par l'écran de la TV) ----------

    /** {sources:[{id, nom, detail, branche}]}. */
    private Reponse listeSources() throws JSONException {
        JSONArray l = new JSONArray();
        for (Sources.Entree e : Sources.lister(ctx)) {
            JSONObject o = new JSONObject();
            o.put("id", e.id);
            o.put("nom", e.titre());
            o.put("port", e.port);
            o.put("detail", e.detail());
            o.put("branche", e.branche);
            l.put(o);
        }
        JSONObject r = new JSONObject();
        r.put("sources", l);
        return Reponse.json(200, r);
    }

    /** La TV passe sur cette entrée ; id vide = le choix des sources de la TV elle-même. */
    private Reponse source(String id) throws JSONException {
        Intent i;
        if (id == null || id.isEmpty()) {
            i = new Intent(Sources.VOIR_ENTREES).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        } else {
            if (!Sources.existe(ctx, id)) return Reponse.erreur(404, "source");
            i = Sources.intention(id);
        }
        return ouvrir(i, "La TV refuse de changer de source");
    }

    // ---------- Les réglages de la TV (onglet Réglages de l'appli) ----------

    /**
     * {animations, animationsTv, qui, diaporama, diaporamas:[s], veille:{minutes, choix:[min], autorise, active},
     * volume:{valeurs, defaut, min, max, service, duree (ms)}, intro:{presente, nom, taille, demarrage}, libre, introMax,
     * reserve}.
     */
    JSONObject reglages() throws JSONException {
        JSONObject r = new JSONObject();
        r.put("animations", Reglages.choixAnimationsReduites(ctx));
        r.put("animationsTv", Reglages.animationsCoupeesParLaTv(ctx));
        r.put("qui", Reglages.quiAlAllumage(ctx));
        r.put("diaporama", Reglages.diaporama(ctx));
        r.put("diaporamas", tableau(Reglages.DIAPORAMA_SECONDES));
        JSONObject v = new JSONObject();
        v.put("minutes", Math.round(Reglages.delaiVeille(ctx) / 60_000f));
        v.put("choix", tableau(Reglages.VEILLE_MINUTES));
        v.put("autorise", Reglages.peutChangerVeille(ctx));
        v.put("active", Reglages.veilleTvActive(ctx));
        r.put("veille", v);
        JSONObject b = new JSONObject();
        b.put("valeurs", tableau(Reglages.volume(ctx)));
        b.put("defaut", tableau(Reglages.VOLUME_DEFAUT));
        b.put("min", tableau(Reglages.VOLUME_MIN));
        b.put("max", tableau(Reglages.VOLUME_MAX));
        b.put("service", ServiceVolume.actif());
        b.put("duree", Reglages.dureeVolume(ctx));
        r.put("volume", b);
        JSONObject i = new JSONObject();
        java.io.File f = Intro.fichier(ctx);
        i.put("presente", f != null);
        if (f != null) {
            i.put("taille", f.length());
            i.put("date", f.lastModified());
        }
        i.put("demarrage", Reglages.introAuDemarrage(ctx));
        r.put("intro", i);
        java.io.File d = Intro.dossier(ctx);
        r.put("libre", d == null ? 0 : d.getUsableSpace());
        r.put("introMax", ServeurFonds.VIDEO_MAX);
        r.put("reserve", ServeurFonds.RESERVE);
        return r;
    }

    private static JSONArray tableau(int[] t) {
        JSONArray a = new JSONArray();
        for (int x : t) a.put(x);
        return a;
    }

    /** Change un ou plusieurs réglages ; répond avec tous les réglages relus. */
    Reponse reglagesChanger(JSONObject o) throws JSONException {
        if (o.has("animations")) Reglages.setAnimationsReduites(ctx, o.getBoolean("animations"));
        if (o.has("qui")) Reglages.setQuiAlAllumage(ctx, o.getBoolean("qui"));
        if (o.has("diaporama")) Reglages.setDiaporama(ctx, o.getInt("diaporama"));
        if (o.has("intro")) Reglages.setIntroAuDemarrage(ctx, o.getBoolean("intro"));
        if (o.has("veille") && !Reglages.setDelaiVeille(ctx, o.getInt("veille"))) {
            return Reponse.erreur(403, "veille");
        }
        boolean dureeChangee = false;
        if (o.has("dureeVolume")) {
            int avant = Reglages.dureeVolume(ctx);
            Reglages.setDureeVolume(ctx, o.getInt("dureeVolume"));
            dureeChangee = Reglages.dureeVolume(ctx) != avant;
        }
        ServiceVolume s = ServiceVolume.instance;
        JSONArray v = o.optJSONArray("volume");
        if (v != null && v.length() == 4) {
            int[] t = new int[4];
            for (int k = 0; k < 4; k++) t[k] = v.getInt(k);
            Reglages.setVolume(ctx, t);
            if (s != null && !dureeChangee) s.apercuDepuisAppli();
        }
        // Nouvelle durée : la barre s'affiche comme d'habitude, pour la voir partir au bon moment.
        if (s != null && dureeChangee) s.apercuDuree();
        Reglages.change();
        return Reponse.json(200, reglages());
    }

    /** Montre la barre de volume (et celle de la TV) 4 s, pour voir où elle est. */
    private Reponse volumeApercu() throws JSONException {
        ServiceVolume s = ServiceVolume.instance;
        if (s == null) return Reponse.erreur(404, "service");
        s.apercuDepuisAppli();
        return Reponse.ok();
    }

    /**
     * Redémarre la TV (onglet Réglages de l'appli) : le service d'accessibilité ouvre le menu Marche/Arrêt et
     * appuie sur « Redémarrer ». S'il ne trouve pas le bouton, le menu reste ouvert pour le choisir à la croix.
     */
    private Reponse redemarrer() throws JSONException {
        ServiceVolume s = ServiceVolume.instance;
        if (s == null) return Reponse.erreur(404, "service");
        String r = s.redemarrer();
        JSONObject o = new JSONObject();
        o.put("resultat", r);
        if (r.equals("ok")) {
            Bulle.montrer(ctx, "Redémarrage de la TV…");
        } else if (r.equals("menu")) {
            o.put("message", "Le menu Marche/Arrêt est ouvert sur la TV : choisis « Redémarrer » avec la croix.");
        } else {
            o.put("message", "La TV n'a pas ouvert son menu Marche/Arrêt.");
        }
        return Reponse.json(200, o);
    }

    /**
     * Précédent / Suivant / Lecture-Pause de l'appli Télécommande ({@link Media}) : {sens : suivant, precedent ou
     * lecture}. Réponse {resultat, acces} ; resultat "touche" = l'appli envoie elle-même la touche Google
     * (YouTube et Netflix ; pour Lecture/Pause, toutes les applis sauf Spotify).
     */
    private Reponse media(String texte) throws JSONException {
        Media.Sens sens = Media.Sens.de(texte);
        if (sens == null) return Reponse.erreur(400, "sens");
        ServiceVolume s = ServiceVolume.instance;
        String affichee = s == null ? null : s.appliAffichee();
        JSONObject o = new JSONObject();
        o.put("resultat", Media.commander(ctx, affichee, sens));
        o.put("acces", Media.acces(ctx));
        return Reponse.json(200, o);
    }

    /** Ouvre un écran de l'accueil sur la TV (écran de veille, intro). */
    private Reponse ouvrirEcran(Class<?> classe, String quoi) throws JSONException {
        return ouvrir(new Intent(ctx, classe).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), "La TV n'a pas pu ouvrir " + quoi);
    }

    Reponse introVoir() throws JSONException {
        if (Intro.fichier(ctx) == null) return Reponse.erreur(404, "intro");
        return ouvrirEcran(Intro.class, "l'intro");
    }

    Reponse introSupprimer() throws JSONException {
        Intro.supprimer(ctx);
        return Reponse.json(200, reglages());
    }



    /** Remplit la case de texte qui a le focus sur la TV (par le service d'accessibilité). */
    private Reponse texte(JSONObject o) throws JSONException {
        String t = o.optString("texte");
        boolean partage = o.optBoolean("partage");
        JSONObject r = new JSONObject();
        ServiceVolume s = ServiceVolume.instance;
        if (s != null && s.remplir(t)) {
            r.put("resultat", "ok");
            if (partage) Bulle.montrer(ctx, "Texte reçu de l'appli Télécommande");
        } else {
            r.put("resultat", "rien");
            if (partage) {
                r.put("message", "Pas de lien à ouvrir");
                Bulle.montrer(ctx, "Pas de lien à ouvrir");
            } else {
                r.put("message", s == null ? "Service de l'accueil coupé" : "Pas de case de texte ouverte sur la TV");
            }
        }
        return Reponse.json(200, r);
    }
}
