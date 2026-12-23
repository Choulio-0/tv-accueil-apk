package io.github.choulio0.tvaccueil;

import android.content.Context;
import android.graphics.Bitmap;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.io.OutputStream;
import java.security.MessageDigest;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** Les fonds d'un profil et l'intro pour l'appli Télécommande : liste, vignettes, choisir, renommer, supprimer, et les fichiers reçus en flux. */
final class ServeurFonds {
    private final Serveur serveur;
    private final Context ctx;

    ServeurFonds(Serveur serveur) {
        this.serveur = serveur;
        ctx = serveur.ctx;
    }

    static final long VIDEO_MAX = 300L * 1024 * 1024, IMAGE_MAX = 40L * 1024 * 1024;

    /** La place à laisser libre sur la TV après un envoi (moins pour une photo : une clé TV a peu de stockage). */
    static final long RESERVE = 500L * 1024 * 1024, RESERVE_IMAGE = 300L * 1024 * 1024;

    /** Taille des vignettes envoyées à l'appli (16:9). */
    private static final int VIGNETTE_L = 480, VIGNETTE_H = 270;

    /** Une vignette à la fois (les vidéos sont lourdes à ouvrir pour la TV). */
    private static final Object verrouVignette = new Object();

    // ---------- Les fonds d'un profil (onglet « Mes fonds » de l'appli) ----------

    /**
     * {fonds:[{nom, video, taille, date}], choisi, tv (vrai si la TV est sur ce profil), libre (octets),
     * videoMax, imageMax, reserve, reserveImage}.
     */
    Reponse liste(String id) throws JSONException {
        Profils.Profil p = Profils.profil(ctx, id);
        if (p == null) return Reponse.erreur(404, "profil");
        JSONArray l = new JSONArray();
        for (java.io.File f : Fonds.tous(ctx, p)) {
            JSONObject o = new JSONObject();
            o.put("nom", f.getName());
            o.put("video", Fonds.estVideo(f));
            o.put("taille", f.length());
            o.put("date", f.lastModified());
            l.put(o);
        }
        JSONObject r = new JSONObject();
        r.put("fonds", l);
        java.io.File choisi = Fonds.choisi(ctx, p);
        r.put("choisi", choisi == null ? "" : choisi.getName());
        Profils.Profil c = Profils.courant(ctx);
        r.put("tv", c != null && c.id.equals(p.id));
        java.io.File d = Fonds.dossier(ctx, p);
        r.put("libre", d == null ? 0 : d.getUsableSpace());
        r.put("videoMax", VIDEO_MAX);
        r.put("imageMax", IMAGE_MAX);
        r.put("reserve", RESERVE);
        r.put("reserveImage", RESERVE_IMAGE);
        return Reponse.json(200, r);
    }

    /** La vignette d'un fond (JPEG 480×270, recadrée comme à l'écran), gardée dans le cache de l'accueil. */
    Reponse vignette(String id, String nom) {
        Profils.Profil p = Profils.profil(ctx, id);
        java.io.File f = p == null ? null : Fonds.trouver(ctx, p, nom);
        if (f == null) return Reponse.erreur(404, "fond");
        java.io.File cache = fichierVignette(p, f);
        synchronized (verrouVignette) {
            if (!cache.isFile()) {
                Bitmap b = PopupFonds.fabriquer(f, VIGNETTE_L, VIGNETTE_H);
                if (b == null) return Reponse.erreur(404, "vignette");
                //noinspection ResultOfMethodCallIgnored
                cache.getParentFile().mkdirs();
                try (java.io.FileOutputStream o = new java.io.FileOutputStream(cache)) {
                    b.compress(Bitmap.CompressFormat.JPEG, 82, o);
                } catch (IOException e) {
                    //noinspection ResultOfMethodCallIgnored
                    cache.delete();
                    return Reponse.erreur(500, "vignette");
                } finally {
                    b.recycle();
                }
            }
        }
        return Reponse.jpeg(cache, "vignette");
    }

    private java.io.File fichierVignette(Profils.Profil p, java.io.File f) {
        String cle = Integer.toHexString((f.getName() + "@" + f.lastModified() + "@" + f.length()).hashCode());
        return new java.io.File(new java.io.File(new java.io.File(ctx.getCacheDir(), "vignettes"), p.id), cle + ".jpg");
    }

    /** Le fond choisi pour ce profil (mis tout de suite à l'écran si la TV est sur ce profil). */
    Reponse fondChoisir(JSONObject o) throws JSONException {
        Profils.Profil p = Profils.profil(ctx, o.optString("id"));
        java.io.File f = p == null ? null : Fonds.trouver(ctx, p, o.optString("nom"));
        if (f == null) return Reponse.erreur(404, "fond");
        Profils.setFondDe(ctx, p.id, f.getName());
        JSONObject r = new JSONObject();
        r.put("ok", true);
        Profils.Profil c = Profils.courant(ctx);
        r.put("tv", c != null && c.id.equals(p.id));
        return Reponse.json(200, r);
    }

    /** Supprime un fond (sans autre question : l'appli a déjà demandé). Le suivant prend sa place s'il était choisi. */
    Reponse fondSupprimer(JSONObject o) throws JSONException {
        Profils.Profil p = Profils.profil(ctx, o.optString("id"));
        java.io.File f = p == null ? null : Fonds.trouver(ctx, p, o.optString("nom"));
        if (f == null) return Reponse.erreur(404, "fond");
        java.io.File choisi = Fonds.choisi(ctx, p);
        boolean etaitChoisi = f.equals(choisi);
        String remplacant = null;
        if (etaitChoisi) {
            List<java.io.File> l = Fonds.tous(ctx, p);
            int i = l.indexOf(f);
            if (i + 1 < l.size()) remplacant = l.get(i + 1).getName();
            else if (i > 0) remplacant = l.get(i - 1).getName();
        }
        java.io.File cache = fichierVignette(p, f);
        if (!f.delete()) return Reponse.erreur(500, "supprimer");
        //noinspection ResultOfMethodCallIgnored
        cache.delete();
        if (etaitChoisi) Profils.setFondDe(ctx, p.id, remplacant);
        else Profils.fondsChanges(ctx);
        return Reponse.ok();
    }

    /**
     * Un fond envoyé par l'appli : POST /fond/envoyer?id=&nom=&taille=&sha=&choisir=1, le fichier brut en corps.
     * La signature couvre la demande (avec l'empreinte SHA-256 du fichier) ; le fichier est écrit à part, son
     * empreinte vérifiée, puis il prend son nom. Vidéos : 300 Mo et 1080p au plus. Il doit rester 500 Mo
     * sur la TV (300 pour une image).
     */
    Reponse fondEnvoyer(Demande d) throws JSONException {
        Profils.Profil p = Profils.profil(ctx, d.params.get("id"));
        if (p == null) return Reponse.erreur(404, "profil");
        String nom = Fonds.nomLibre(ctx, p, d.params.get("nom"));
        if (nom == null) return Reponse.erreur(400, "format");
        String sha = d.params.get("sha");
        long annonce;
        try {
            annonce = Long.parseLong(d.params.get("taille"));
        } catch (NumberFormatException | NullPointerException e) {
            return Reponse.erreur(400, "taille");
        }
        if (annonce != d.taille || annonce <= 0) return Reponse.erreur(400, "taille");
        boolean video = Fonds.estVideo(new java.io.File(nom));
        if (annonce > (video ? VIDEO_MAX : IMAGE_MAX)) return Reponse.erreur(413, "trop");
        java.io.File dossier = Fonds.dossier(ctx, p);
        if (dossier == null) return Reponse.erreur(500, "dossier");
        if (dossier.getUsableSpace() - annonce < (video ? RESERVE : RESERVE_IMAGE)) return Reponse.erreur(507, "place");

        // Le nom est réservé tout de suite (fichier temporaire caché) : deux envois en même temps ne se mélangent pas.
        java.io.File temp;
        synchronized (Serveur.class) {
            nom = Fonds.nomLibre(ctx, p, d.params.get("nom"));
            temp = nom == null ? null : new java.io.File(dossier, "." + nom + ".envoi");
            try {
                if (temp == null || !temp.createNewFile()) return Reponse.erreur(500, "nom");
            } catch (IOException e) {
                return Reponse.erreur(500, "nom");
            }
        }
        if (!recevoir(d, temp, annonce, sha)) return Reponse.erreur(400, "incomplet");
        if (video && Fonds.videoTropGrande(temp)) {
            //noinspection ResultOfMethodCallIgnored
            temp.delete();
            return Reponse.erreur(400, "grande");
        }
        java.io.File fin = new java.io.File(dossier, nom);
        if (fin.exists() || !temp.renameTo(fin)) {
            //noinspection ResultOfMethodCallIgnored
            temp.delete();
            return Reponse.erreur(500, "nom");
        }
        Log.i(Serveur.JOURNAL, "fond reçu pour " + p.prenom + " : " + nom + " (" + annonce + " octets)");
        boolean choisir = "1".equals(d.params.get("choisir"));
        if (choisir) Profils.setFondDe(ctx, p.id, nom);
        else Profils.fondsChanges(ctx);
        Profils.Profil c = Profils.courant(ctx);
        boolean surTv = c != null && c.id.equals(p.id);
        if (surTv) Bulle.montrer(ctx, choisir ? "Nouveau fond d'écran" : "Fond ajouté à Mes fonds");
        JSONObject r = new JSONObject();
        r.put("ok", true);
        r.put("nom", nom);
        r.put("tv", surTv);
        return Reponse.json(200, r);
    }

    /**
     * Lit le corps d'un envoi en flux dans « temp » et vérifie son empreinte SHA-256 (null = page web : la taille
     * seule). Faux (et temp effacé) si le fichier est incomplet ou différent.
     */
    private static boolean recevoir(Demande d, java.io.File temp, long annonce, String sha) {
        MessageDigest md;
        try {
            md = MessageDigest.getInstance("SHA-256");
        } catch (java.security.NoSuchAlgorithmException e) {
            //noinspection ResultOfMethodCallIgnored
            temp.delete();
            return false;
        }
        long lu = 0;
        try (OutputStream o = new java.io.BufferedOutputStream(new java.io.FileOutputStream(temp), 65536)) {
            byte[] b = new byte[65536];
            while (lu < annonce) {
                int k = d.flux.read(b, 0, (int) Math.min(b.length, annonce - lu));
                if (k < 0) break;
                o.write(b, 0, k);
                md.update(b, 0, k);
                lu += k;
            }
        } catch (IOException e) {
            lu = -1;
        }
        StringBuilder h = new StringBuilder();
        for (byte x : md.digest()) h.append(String.format(Locale.ROOT, "%02x", x & 0xFF));
        if (lu != annonce || (sha != null && !h.toString().equalsIgnoreCase(sha))) {
            //noinspection ResultOfMethodCallIgnored
            temp.delete();
            return false;
        }
        return true;
    }

    /**
     * La vidéo d'intro envoyée par l'appli : POST /intro/envoyer?nom=&taille=&sha=, la vidéo brute en corps (comme
     * un fond ; sans « sha » depuis la page web). Elle remplace l'ancienne une fois arrivée entière.
     */
    Reponse introEnvoyer(Demande d) throws JSONException {
        String nom = d.params.get("nom");
        String sha = d.params.get("sha");
        if (nom == null || !Fonds.estVideo(new java.io.File(nom))) return Reponse.erreur(400, "format");
        String ext = nom.substring(nom.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
        long annonce;
        try {
            annonce = Long.parseLong(d.params.get("taille"));
        } catch (NumberFormatException | NullPointerException e) {
            return Reponse.erreur(400, "taille");
        }
        if (annonce != d.taille || annonce <= 0) return Reponse.erreur(400, "taille");
        if (annonce > VIDEO_MAX) return Reponse.erreur(413, "trop");
        java.io.File dossier = Intro.dossier(ctx);
        if (dossier == null) return Reponse.erreur(500, "dossier");
        java.io.File ancienne = Intro.fichier(ctx);
        long libre = dossier.getUsableSpace() + (ancienne == null ? 0 : ancienne.length());
        if (libre - annonce < RESERVE) return Reponse.erreur(507, "place");
        java.io.File temp = new java.io.File(dossier, ".intro-" + UUID.randomUUID().toString().substring(0, 8)
                + ".envoi");
        if (!recevoir(d, temp, annonce, sha)) return Reponse.erreur(400, "incomplet");
        if (Fonds.videoTropGrande(temp)) {
            //noinspection ResultOfMethodCallIgnored
            temp.delete();
            return Reponse.erreur(400, "grande");
        }
        // L'ancienne intro (quel que soit son format) laisse la place.
        java.io.File[] l = dossier.listFiles();
        if (l != null) for (java.io.File f : l) if (!f.equals(temp)) //noinspection ResultOfMethodCallIgnored
            f.delete();
        java.io.File fin = new java.io.File(dossier, "intro." + ext);
        if (!temp.renameTo(fin)) {
            //noinspection ResultOfMethodCallIgnored
            temp.delete();
            return Reponse.erreur(500, "nom");
        }
        Log.i(Serveur.JOURNAL, "intro reçue : " + fin.getName() + " (" + annonce + " octets)");
        Bulle.montrer(ctx, "Nouvelle intro reçue");
        return Reponse.json(200, serveur.reglages());
    }

    // ---------- Renommer un fond ----------

    /** {id, nom, nouveau (sans extension)} → {nom} : le nouveau nom du fichier (« (2) » ajouté s'il est pris). */
    Reponse fondRenommer(JSONObject o) throws JSONException {
        Profils.Profil p = Profils.profil(ctx, o.optString("id"));
        java.io.File f = p == null ? null : Fonds.trouver(ctx, p, o.optString("nom"));
        if (f == null) return Reponse.erreur(404, "fond");
        String ancien = f.getName();
        int point = ancien.lastIndexOf('.');
        String ext = point > 0 ? ancien.substring(point) : "";
        String voulu = o.optString("nouveau").trim();
        if (voulu.endsWith(ext) && !ext.isEmpty()) voulu = voulu.substring(0, voulu.length() - ext.length()).trim();
        String base = point > 0 ? ancien.substring(0, point) : ancien;
        JSONObject r = new JSONObject();
        if (voulu.isEmpty()) return Reponse.erreur(400, "nom");
        if (voulu.equals(base)) {
            r.put("nom", ancien);
            return Reponse.json(200, r);
        }
        java.io.File choisi = Fonds.choisi(ctx, p);
        boolean etaitChoisi = f.equals(choisi);
        String nouveau;
        java.io.File cache = fichierVignette(p, f);
        synchronized (Serveur.class) {
            java.io.File depart = f;
            if (voulu.equalsIgnoreCase(base)) {
                // Seule la casse change (« plage » → « Plage ») : le stockage de la TV ne fait pas la différence,
                // on passe par un nom provisoire pour que le nom ne soit pas vu comme déjà pris.
                java.io.File provisoire = new java.io.File(f.getParentFile(), "." + ancien + ".renomme");
                if (!f.renameTo(provisoire)) return Reponse.erreur(500, "renommer");
                depart = provisoire;
            }
            nouveau = Fonds.nomLibre(ctx, p, voulu + ext);
            java.io.File fin = nouveau == null ? null : new java.io.File(f.getParentFile(), nouveau);
            if (fin == null || !depart.renameTo(fin)) {
                if (depart != f) //noinspection ResultOfMethodCallIgnored
                    depart.renameTo(f);
                return Reponse.erreur(nouveau == null ? 400 : 500, nouveau == null ? "nom" : "renommer");
            }
        }
        //noinspection ResultOfMethodCallIgnored
        cache.delete();
        if (etaitChoisi) Profils.setFondDe(ctx, p.id, nouveau);
        else Profils.fondsChanges(ctx);
        r.put("nom", nouveau);
        return Reponse.json(200, r);
    }
}
