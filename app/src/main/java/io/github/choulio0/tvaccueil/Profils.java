package io.github.choulio0.tvaccueil;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Shader;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Les profils de la TV (4 au plus), créés et modifiés depuis l'appli Télécommande, ou depuis la page
 * {@link ServeurWeb} (créer, passer, prénom, photo, supprimer).
 * Chaque profil a son prénom, sa photo, son dock et ses propres fonds d'écran (un dossier à lui).
 * Ce qui existait avant les profils (fonds, fond en cours, ordre du dock) devient le premier profil, qui garde le
 * dossier « fonds » (celui où « tvac fond » envoie). Les réglages de l'accueil restent communs à toute la TV.
 * Tout est rangé dans les préférences « profils » (liste en JSON) ; les photos dans files/profils/ID.jpg.
 */
final class Profils {
    static final int MAX = 4;
    /** Des couleurs douces pour les ronds sans photo (initiale dessus). */
    static final int[] COULEURS = {0xFF3A4360, 0xFF4B3D56, 0xFF3D5650, 0xFF5A4A3A};
    private static final String PREFS = "profils", LISTE = "liste", COURANT = "courant";

    /** Un profil (copie : la modifier ne change rien, passer par les méthodes de Profils). */
    static final class Profil {
        String id, prenom, dossier;
        int couleur;
        /** L'ordre du dock (paquets, une ligne chacun), ou null = le dock par défaut. */
        String dock;
        /** Le nom du fond choisi, ou null = le premier. */
        String fond;
        /** 0 = pas de photo ; sinon l'heure où elle a changé (pour que l'appli sache la recharger). */
        long photo;
        /** Les liens enregistrés dans l'appli (onglet Lien → Mes liens) : tableau JSON [{n, u}], ou null. */
        String liens;

        String initiale() {
            String p = prenom == null ? "" : prenom.trim();
            return p.isEmpty() ? "?" : p.substring(0, p.offsetByCodePoints(0, 1)).toUpperCase(Locale.FRANCE);
        }

        int couleurRond() {
            return COULEURS[Math.floorMod(couleur, COULEURS.length)];
        }

        JSONObject json() throws JSONException {
            JSONObject o = new JSONObject();
            o.put("id", id);
            o.put("prenom", prenom);
            o.put("dossier", dossier);
            o.put("couleur", couleur);
            if (dock != null) o.put("dock", dock);
            if (fond != null) o.put("fond", fond);
            o.put("photo", photo);
            if (liens != null) o.put("liens", liens);
            return o;
        }

        static Profil lire(JSONObject o) {
            Profil p = new Profil();
            p.id = o.optString("id");
            p.prenom = o.optString("prenom", "?");
            p.dossier = o.optString("dossier", "fonds-" + p.id);
            p.couleur = o.optInt("couleur");
            p.dock = o.has("dock") ? o.optString("dock") : null;
            p.fond = o.has("fond") ? o.optString("fond") : null;
            p.photo = o.optLong("photo");
            p.liens = o.has("liens") ? o.optString("liens") : null;
            return p;
        }
    }

    private static List<Profil> cache;
    private static String courant;
    /** Augmente à chaque changement (profil courant, prénom, photo, dock, fond) : l'accueil sait qu'il doit relire. */
    private static volatile int version;
    private static Runnable ecouteur;
    private static final Handler principal = new Handler(Looper.getMainLooper());
    /** Les photos déjà décodées (petites : quelques centaines de pixels). */
    private static final Map<String, Bitmap> photos = new HashMap<>();
    /** L'écran vient de se rallumer (sortie de veille) : l'accueil montrera « Qui regarde ? ». */
    private static volatile long rallume;

    private Profils() {
    }

    // ------------------------------------------------------------------ lecture

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** Charge la liste (et crée le premier profil la première fois, en reprenant ce qui existait). */
    private static void charger(Context c) {
        if (cache != null) return;
        SharedPreferences p = prefs(c);
        String s = p.getString(LISTE, null);
        List<Profil> l = new ArrayList<>();
        if (s != null) {
            try {
                JSONArray a = new JSONArray(s);
                for (int i = 0; i < a.length(); i++) l.add(Profil.lire(a.getJSONObject(i)));
            } catch (JSONException e) {
                Log.w(Serveur.JOURNAL, "profils illisibles", e);
                l.clear();
            }
        }
        if (l.isEmpty()) {
            // TV neuve : un seul profil, sans prénom (« Bonjour »). Une TV d'avant les profils garde ses fonds,
            // son fond en cours et l'ordre de son dock.
            Profil premier = new Profil();
            premier.id = nouvelId();
            premier.prenom = "";
            premier.dossier = "fonds";
            premier.couleur = 0;
            premier.dock = c.getApplicationContext().getSharedPreferences("dock", Context.MODE_PRIVATE)
                    .getString("ordre", null);
            premier.fond = c.getApplicationContext().getSharedPreferences("fonds", Context.MODE_PRIVATE)
                    .getString("choisi", null);
            l.add(premier);
            cache = l;
            courant = premier.id;
            ecrire(c);
            return;
        }
        cache = l;
        courant = p.getString(COURANT, l.get(0).id);
        if (trouver(courant) == null) courant = l.get(0).id;
    }

    private static String nouvelId() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 10);
    }

    private static void ecrire(Context c) {
        JSONArray a = new JSONArray();
        try {
            for (Profil p : cache) a.put(p.json());
        } catch (JSONException e) {
            return;
        }
        prefs(c).edit().putString(LISTE, a.toString()).putString(COURANT, courant).apply();
    }

    private static Profil trouver(String id) {
        if (id == null || cache == null) return null;
        for (Profil p : cache) if (p.id.equals(id)) return p;
        return null;
    }

    private static Profil copie(Profil p) {
        return p == null ? null : Profil.lire(jsonSur(p));
    }

    private static JSONObject jsonSur(Profil p) {
        try {
            return p.json();
        } catch (JSONException e) {
            return new JSONObject();
        }
    }

    static synchronized List<Profil> liste(Context c) {
        charger(c);
        List<Profil> l = new ArrayList<>();
        for (Profil p : cache) l.add(copie(p));
        return l;
    }

    static synchronized Profil courant(Context c) {
        charger(c);
        return copie(trouver(courant));
    }

    static synchronized Profil profil(Context c, String id) {
        charger(c);
        return copie(trouver(id));
    }

    static synchronized int nombre(Context c) {
        charger(c);
        return cache.size();
    }

    static int version() {
        return version;
    }

    // ------------------------------------------------------------------ changements

    /** L'accueil écoute les changements (appelé sur le fil principal). */
    static void ecouter(Runnable r) {
        ecouteur = r;
    }

    static void arreterEcoute(Runnable r) {
        if (ecouteur == r) ecouteur = null;
    }

    private static void change(Context c) {
        version++;
        ecrire(c);
        principal.post(() -> {
            Runnable r = ecouteur;
            if (r != null) r.run();
        });
    }

    /** La TV passe sur ce profil. Faux si le profil n'existe pas. */
    static synchronized boolean passer(Context c, String id) {
        charger(c);
        if (trouver(id) == null) return false;
        if (!id.equals(courant)) {
            courant = id;
            change(c);
        }
        return true;
    }

    /** Un nouveau profil (dock par défaut, aucun fond). Null si on en a déjà 4 ou si le prénom est vide. */
    static synchronized Profil creer(Context c, String prenom) {
        charger(c);
        String n = nettoyer(prenom);
        if (n == null || cache.size() >= MAX) return null;
        Profil p = new Profil();
        p.id = nouvelId();
        p.prenom = n;
        p.dossier = "fonds-" + p.id;
        // La première couleur libre.
        for (int k = 0; k < COULEURS.length; k++) {
            boolean prise = false;
            for (Profil q : cache) if (q.couleur == k) prise = true;
            if (!prise) {
                p.couleur = k;
                break;
            }
        }
        cache.add(p);
        change(c);
        return copie(p);
    }

    static synchronized boolean renommer(Context c, String id, String prenom) {
        charger(c);
        Profil p = trouver(id);
        String n = nettoyer(prenom);
        if (p == null || n == null) return false;
        p.prenom = n;
        change(c);
        return true;
    }

    /** Un prénom propre (1 à 20 caractères), ou null. */
    static String nettoyer(String prenom) {
        if (prenom == null) return null;
        String n = prenom.trim().replaceAll("\\s+", " ");
        if (n.isEmpty()) return null;
        if (n.codePointCount(0, n.length()) > 20) n = n.substring(0, n.offsetByCodePoints(0, 20)).trim();
        return n;
    }

    /**
     * Supprime le profil, sa photo et ses fonds. Impossible pour le dernier. Si c'était celui de la TV, elle
     * passe sur le premier qui reste.
     */
    static synchronized boolean supprimer(Context c, String id) {
        charger(c);
        Profil p = trouver(id);
        if (p == null || cache.size() <= 1) return false;
        cache.remove(p);
        if (id.equals(courant)) courant = cache.get(0).id;
        File d = c.getExternalFilesDir(p.dossier);
        if (d != null) effacer(d);
        effacer(new File(new File(c.getCacheDir(), "vignettes"), p.id));
        //noinspection ResultOfMethodCallIgnored
        fichierPhoto(c, id).delete();
        synchronized (photos) {
            photos.remove(id);
        }
        change(c);
        return true;
    }

    private static void effacer(File f) {
        File[] l = f.listFiles();
        if (l != null) for (File x : l) effacer(x);
        //noinspection ResultOfMethodCallIgnored
        f.delete();
    }

    /** Enregistre le dock (paquets, une ligne chacun) du profil donné (null = profil de la TV). */
    static synchronized void setDock(Context c, String id, String ordre) {
        charger(c);
        Profil p = id == null ? trouver(courant) : trouver(id);
        if (p == null) return;
        p.dock = ordre;
        change(c);
    }

    /** Les liens enregistrés d'un profil (tableau JSON [{n, u}]) ; l'accueil n'en fait rien, il les garde. */
    static synchronized boolean setLiens(Context c, String id, String liens) {
        charger(c);
        Profil p = trouver(id);
        if (p == null) return false;
        p.liens = liens;
        ecrire(c);
        return true;
    }

    /** Le fond choisi pour le profil de la TV. */
    static synchronized void setFond(Context c, String nom) {
        charger(c);
        Profil p = trouver(courant);
        if (p == null) return;
        p.fond = nom;
        version++;
        ecrire(c);
    }

    /** Le fond choisi pour un profil, depuis l'appli (l'accueil le met tout de suite si c'est celui de la TV). */
    static synchronized boolean setFondDe(Context c, String id, String nom) {
        charger(c);
        Profil p = trouver(id);
        if (p == null) return false;
        p.fond = nom;
        change(c);
        return true;
    }

    /** Les fonds d'un profil ont changé (ajout, suppression depuis l'appli) : l'accueil relit le sien. */
    static synchronized void fondsChanges(Context c) {
        charger(c);
        change(c);
    }

    // ------------------------------------------------------------------ photos

    static File fichierPhoto(Context c, String id) {
        File d = new File(c.getFilesDir(), "profils");
        if (!d.exists()) //noinspection ResultOfMethodCallIgnored
            d.mkdirs();
        return new File(d, id + ".jpg");
    }

    /** Enregistre la photo (JPEG déjà carré, préparé par l'appli). Faux si l'image est illisible. */
    static boolean setPhoto(Context c, String id, byte[] jpeg) {
        Bitmap test = jpeg == null ? null : BitmapFactory.decodeByteArray(jpeg, 0, jpeg.length);
        if (test == null) return false;
        test.recycle();
        synchronized (Profils.class) {
            charger(c);
            Profil p = trouver(id);
            if (p == null) return false;
            try (FileOutputStream o = new FileOutputStream(fichierPhoto(c, id))) {
                o.write(jpeg);
            } catch (IOException e) {
                return false;
            }
            p.photo = System.currentTimeMillis();
            synchronized (photos) {
                photos.remove(id);
            }
            change(c);
        }
        return true;
    }

    /** La photo décodée à environ « cote » pixels, ou null s'il n'y en a pas. Peut prendre un peu de temps. */
    static Bitmap photo(Context c, Profil p, int cote) {
        if (p == null || p.photo == 0) return null;
        String cle = p.id + ":" + p.photo + ":" + cote;
        synchronized (photos) {
            Bitmap b = photos.get(cle);
            if (b != null) return b;
        }
        File f = fichierPhoto(c, p.id);
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f.getPath(), o);
        if (o.outWidth <= 0) return null;
        int ech = 1;
        while (Math.min(o.outWidth, o.outHeight) / (ech * 2) >= cote) ech *= 2;
        o.inJustDecodeBounds = false;
        o.inSampleSize = ech;
        Bitmap b = BitmapFactory.decodeFile(f.getPath(), o);
        if (b == null) return null;
        synchronized (photos) {
            // On ne garde que la dernière version de chaque photo, à chaque taille.
            photos.keySet().removeIf(k -> k.startsWith(p.id + ":") && !k.startsWith(p.id + ":" + p.photo + ":"));
            photos.put(cle, b);
        }
        return b;
    }

    /**
     * Un rond de profil : la photo (recadrée au centre) ou l'initiale blanche sur sa couleur.
     * texte : la peinture de l'initiale (police, taille réglées ici).
     */
    static void dessinerRond(Canvas c, Profil p, Bitmap photo, float cx, float cy, float rayon, int alpha,
                             Paint rond, Paint texte) {
        rond.setShader(null);
        if (photo != null) {
            BitmapShader s = new BitmapShader(photo, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            float cote = Math.min(photo.getWidth(), photo.getHeight());
            float k = 2 * rayon / cote;
            Matrix m = new Matrix();
            m.setTranslate(-(photo.getWidth() - cote) / 2f, -(photo.getHeight() - cote) / 2f);
            m.postScale(k, k);
            m.postTranslate(cx - rayon, cy - rayon);
            s.setLocalMatrix(m);
            rond.setColor(Color.WHITE);
            rond.setAlpha(alpha);
            rond.setShader(s);
            c.drawCircle(cx, cy, rayon, rond);
            rond.setShader(null);
            return;
        }
        rond.setColor(p == null ? COULEURS[0] : p.couleurRond());
        rond.setAlpha(alpha);
        c.drawCircle(cx, cy, rayon, rond);
        if (p == null) return;
        texte.setTextAlign(Paint.Align.CENTER);
        texte.setTextSize(rayon * 0.78f);
        texte.setColor(Color.WHITE);
        texte.setAlpha(alpha);
        Paint.FontMetrics f = texte.getFontMetrics();
        c.drawText(p.initiale(), cx, cy - (f.ascent + f.descent) / 2f, texte);
    }

    // ------------------------------------------------------------------ « Qui regarde ? » à la sortie de veille

    /** L'écran vient de se rallumer. */
    static void ecranRallume() {
        rallume = System.currentTimeMillis();
    }

    /** Vrai une fois si l'écran s'est rallumé il y a moins de 2 minutes (et l'oublie). */
    static boolean demanderQuiRegarde() {
        long r = rallume;
        rallume = 0;
        return r != 0 && System.currentTimeMillis() - r < 120_000L;
    }
}
