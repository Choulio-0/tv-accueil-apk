package io.github.choulio0.tvaccueil;

import android.content.Context;
import android.media.MediaMetadataRetriever;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Les fonds d'écran du profil de la TV : les fichiers de son dossier
 * /sdcard/Android/data/io.github.choulio0.tvaccueil/files/DOSSIER/ (« fonds » pour le premier profil,
 * « fonds-ID » pour les autres), et celui qu'il a choisi (le premier par ordre alphabétique tant qu'il n'a rien choisi).
 * Les autres profils ne voient pas ces fonds.
 */
final class Fonds {
    private static final String[] IMAGES = {"jpg", "jpeg", "png", "webp", "gif", "heic", "heif", "bmp"};
    private static final String[] VIDEOS = {"mp4", "mkv", "webm", "mov", "m4v", "3gp", "ts"};
    private Fonds() {
    }

    static File dossier(Context c) {
        return dossier(c, Profils.courant(c));
    }

    /** Le dossier des fonds d'un profil (null = celui de la TV). */
    static File dossier(Context c, Profils.Profil p) {
        File d = c.getExternalFilesDir(p == null ? "fonds" : p.dossier);
        if (d != null && !d.exists()) d.mkdirs();
        return d;
    }

    static boolean accepte(String nom) {
        File f = new File(nom);
        return a(f, IMAGES) || a(f, VIDEOS);
    }

    static boolean estVideo(File f) {
        return a(f, VIDEOS);
    }

    static boolean estImage(File f) {
        return a(f, IMAGES);
    }

    static boolean estGif(File f) {
        return f.getName().toLowerCase(Locale.ROOT).endsWith(".gif");
    }

    private static boolean a(File f, String[] extensions) {
        String n = f.getName().toLowerCase(Locale.ROOT);
        for (String e : extensions) if (n.endsWith("." + e)) return true;
        return false;
    }

    /** Plus grand que du 1080p, couché ou debout : la puce de la TV ne lit pas la vidéo (écran noir). */
    static boolean depasse(int largeur, int hauteur) {
        return Math.max(largeur, hauteur) > 1920 || Math.min(largeur, hauteur) > 1088;
    }

    /** Une vidéo reçue plus grande que du 1080p. Taille illisible : on laisse passer. */
    static boolean videoTropGrande(File f) {
        MediaMetadataRetriever m = new MediaMetadataRetriever();
        try {
            m.setDataSource(f.getAbsolutePath());
            return depasse(Integer.parseInt(m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)),
                    Integer.parseInt(m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)));
        } catch (RuntimeException e) {
            return false;
        } finally {
            try {
                m.release();
            } catch (Exception ignore) {
                // Déjà libéré.
            }
        }
    }

    /**
     * Au démarrage du serveur : la TV éteinte pendant un envoi laisse un fichier caché (jusqu'à 300 Mo), on
     * l'efface. Un fond arrêté au milieu d'un changement de nom reprend son ancien nom, s'il est libre.
     * racine : le dossier qui contient ceux des profils et l'intro (null = stockage pas prêt).
     */
    static void nettoyer(File racine) {
        File[] dossiers = racine == null ? null : racine.listFiles(File::isDirectory);
        if (dossiers == null) return;
        for (File d : dossiers) {
            File[] caches = d.listFiles((x, n) -> n.startsWith("."));
            if (caches == null) continue;
            for (File f : caches) {
                String n = f.getName();
                if (n.endsWith(".envoi")) {
                    //noinspection ResultOfMethodCallIgnored
                    f.delete();
                } else if (n.endsWith(".renomme")) {
                    File fin = new File(d, n.substring(1, n.length() - ".renomme".length()));
                    if (!fin.exists()) //noinspection ResultOfMethodCallIgnored
                        f.renameTo(fin);
                }
            }
        }
    }

    /** Tous les fonds utilisables, par ordre alphabétique. */
    static List<File> tous(Context c) {
        return tous(c, Profils.courant(c));
    }

    /** Les fonds d'un profil, par ordre alphabétique. */
    static List<File> tous(Context c, Profils.Profil p) {
        List<File> l = new ArrayList<>();
        File d = dossier(c, p);
        File[] fichiers = d == null ? null : d.listFiles();
        if (fichiers == null) return l;
        Arrays.sort(fichiers, (x, y) -> x.getName().compareToIgnoreCase(y.getName()));
        for (File f : fichiers) {
            if (f.isFile() && f.length() > 0 && (estImage(f) || estVideo(f))) l.add(f);
        }
        return l;
    }

    static List<File> images(Context c) {
        List<File> l = new ArrayList<>();
        for (File f : tous(c)) if (estImage(f)) l.add(f);
        return l;
    }

    static List<File> videos(Context c) {
        List<File> l = new ArrayList<>();
        for (File f : tous(c)) if (estVideo(f)) l.add(f);
        return l;
    }

    /** Le fond à afficher, ou null si le dossier est vide. */
    static File choisi(Context c) {
        return choisi(c, Profils.courant(c));
    }

    /** Le fond choisi par ce profil (le premier tant qu'il n'a rien choisi), ou null s'il n'en a aucun. */
    static File choisi(Context c, Profils.Profil p) {
        List<File> l = tous(c, p);
        String nom = p == null ? null : p.fond;
        if (nom != null) {
            for (File f : l) if (f.getName().equals(nom)) return f;
        }
        return l.isEmpty() ? null : l.get(0);
    }

    static void choisir(Context c, File f) {
        Profils.setFond(c, f.getName());
    }

    /** Un fichier de ce profil par son nom (sans chemin), ou null s'il n'existe pas. */
    static File trouver(Context c, Profils.Profil p, String nom) {
        if (nom == null || nom.isEmpty() || nom.contains("/") || nom.startsWith(".")) return null;
        File d = dossier(c, p);
        if (d == null) return null;
        File f = new File(d, nom);
        return f.isFile() ? f : null;
    }

    /**
     * Un nom de fichier propre et libre dans le dossier du profil : sans chemin ni caractères bizarres,
     * « (2) », « (3) »… ajoutés si le nom est déjà pris. Null si l'extension n'est pas une image ou une vidéo.
     */
    static String nomLibre(Context c, Profils.Profil p, String voulu) {
        if (voulu == null) return null;
        String n = voulu.replace('\\', '/');
        n = n.substring(n.lastIndexOf('/') + 1);
        n = n.replaceAll("[\\p{Cntrl}:*?\"<>|]", "").trim();
        while (n.startsWith(".")) n = n.substring(1);
        int point = n.lastIndexOf('.');
        if (point <= 0 || !accepte(n)) return null;
        String base = n.substring(0, point).trim(), ext = n.substring(point + 1).toLowerCase(Locale.ROOT);
        if (base.length() > 60) base = base.substring(0, 60).trim();
        if (base.isEmpty()) base = estVideoNom(ext) ? "Vidéo" : "Photo";
        File d = dossier(c, p);
        if (d == null) return null;
        String essai = base + "." + ext;
        for (int k = 2; new File(d, essai).exists() || new File(d, "." + essai + ".envoi").exists(); k++) {
            essai = base + " (" + k + ")." + ext;
        }
        return essai;
    }

    private static boolean estVideoNom(String ext) {
        for (String e : VIDEOS) if (e.equals(ext)) return true;
        return false;
    }
}
