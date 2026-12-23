package io.github.choulio0.tvaccueil;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;

import java.text.Collator;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Les applis installées, et celles du dock. */
final class Applis {
    /** Le dock, dans cet ordre. Le Play Store n'y est pas. */
    private static final String[] NOMS_DOCK = {
            "YouTube", "Netflix", "Prime Video", "Crunchyroll", "Disney+", "The Chosen", "Spotify", "Nuvio"
    };
    /** Les identifiants connus, essayés avant la recherche par nom. */
    private static final String[][] PAQUETS_DOCK = {
            {"com.google.android.youtube.tv", "com.google.android.youtube.tvunplugged"},
            {"com.netflix.ninja"},
            {"com.amazon.amazonvideo.livingroom"},
            {"com.crunchyroll.crunchyroid"},
            {"com.disney.disneyplus"},
            {},
            {"com.spotify.tv.android"},
            {},
    };

    private Applis() {
    }

    /** Toutes les applis qu'on peut ouvrir, triées par nom (sauf ce lanceur). */
    static List<Appli> lister(Context c) {
        PackageManager pm = c.getPackageManager();
        Map<String, Appli> parPaquet = new LinkedHashMap<>();
        String[] categories = {Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER};
        for (String cat : categories) {
            Intent i = new Intent(Intent.ACTION_MAIN).addCategory(cat);
            List<ResolveInfo> trouvees;
            try {
                trouvees = pm.queryIntentActivities(i, 0);
            } catch (RuntimeException e) {
                continue;
            }
            for (ResolveInfo ri : trouvees) {
                String p = ri.activityInfo.packageName;
                if (p.equals(c.getPackageName()) || parPaquet.containsKey(p)) continue;
                CharSequence nom = ri.loadLabel(pm);
                parPaquet.put(p, new Appli(nom == null ? p : nom.toString().trim(),
                        new ComponentName(p, ri.activityInfo.name), cat, ri.activityInfo));
            }
        }
        List<Appli> liste = new ArrayList<>(parPaquet.values());
        Collator col = Collator.getInstance(Locale.FRANCE);
        col.setStrength(Collator.PRIMARY);
        liste.sort((a, b) -> col.compare(a.nom, b.nom));
        return liste;
    }

    /**
     * Les applis du dock du profil de la TV, puis « Toutes les applis ». Tant que le profil n'a rien changé
     * (Déplacer, Retirer, Ajouter), c'est la liste du cahier des charges, trouvée parmi les applis installées
     * (les absentes sont sautées). Ensuite, c'est l'ordre enregistré.
     */
    static List<Appli> dock(Context c, List<Appli> toutes) {
        List<Appli> dock = dockDe(Profils.courant(c), toutes);
        dock.add(Appli.toutesLesApplis());
        return dock;
    }

    /** Le dock d'un profil (sans la tuile « Toutes les applis »). */
    static List<Appli> dockDe(Profils.Profil profil, List<Appli> toutes) {
        List<Appli> dock = new ArrayList<>();
        String sauve = profil == null ? null : profil.dock;
        if (sauve != null) {
            for (String p : sauve.split("\n")) {
                if (p.isEmpty()) continue;
                for (Appli a : toutes) {
                    if (a.paquet().equals(p) && !dock.contains(a)) {
                        dock.add(a);
                        break;
                    }
                }
            }
        } else {
            for (int k = 0; k < NOMS_DOCK.length; k++) {
                Appli a = trouver(toutes, NOMS_DOCK[k], PAQUETS_DOCK[k], dock);
                if (a != null) dock.add(a);
            }
        }
        return dock;
    }

    /**
     * Enregistre l'ordre du dock. Une appli du dock désinstallée pour l'instant garde sa place : elle revient
     * si on la réinstalle.
     */
    static void sauver(Context c, List<Appli> dock, List<Appli> installees) {
        List<String> paquets = new ArrayList<>();
        for (Appli a : dock) if (!a.speciale()) paquets.add(a.paquet());
        sauverPaquets(c, Profils.courant(c), paquets, installees);
    }

    /** Enregistre le dock d'un profil (liste de paquets), en gardant la place des applis désinstallées. */
    static void sauverPaquets(Context c, Profils.Profil profil, List<String> paquets, List<Appli> installees) {
        if (profil == null) return;
        paquets = new ArrayList<>(paquets);
        String avant = profil.dock;
        if (avant != null) {
            String[] anciens = avant.split("\n");
            for (int i = 0; i < anciens.length; i++) {
                String p = anciens[i];
                if (p.isEmpty() || paquets.contains(p) || estInstallee(p, installees)) continue;
                // Absente : on la remet juste après celle qui la précédait.
                int place = 0;
                for (int k = i - 1; k >= 0; k--) {
                    int j = paquets.indexOf(anciens[k]);
                    if (j >= 0) {
                        place = j + 1;
                        break;
                    }
                }
                paquets.add(Math.min(place, paquets.size()), p);
            }
        }
        Profils.setDock(c, profil.id, String.join("\n", paquets));
    }

    private static boolean estInstallee(String paquet, List<Appli> installees) {
        for (Appli a : installees) if (a.paquet().equals(paquet)) return true;
        return false;
    }

    private static Appli trouver(List<Appli> toutes, String nom, String[] paquets, List<Appli> dejaPrises) {
        for (String p : paquets) {
            for (Appli a : toutes) {
                if (a.paquet().equals(p) && !dejaPrises.contains(a)) return a;
            }
        }
        String voulu = normaliser(nom);
        for (Appli a : toutes) {
            if (normaliser(a.nom).equals(voulu) && !dejaPrises.contains(a)) return a;
        }
        Appli meilleure = null;
        for (Appli a : toutes) {
            if (dejaPrises.contains(a)) continue;
            if (normaliser(a.nom).contains(voulu) && (meilleure == null || a.nom.length() < meilleure.nom.length())) {
                meilleure = a;
            }
        }
        return meilleure;
    }

    /** « Disney+ » → « disney+ », « The Chosen » → « thechosen » (sans accents, espaces ni ponctuation). */
    static String normaliser(String s) {
        String sans = Normalizer.normalize(s, Normalizer.Form.NFD).toLowerCase(Locale.ROOT);
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < sans.length(); i++) {
            char ch = sans.charAt(i);
            if ((ch >= 'a' && ch <= 'z') || (ch >= '0' && ch <= '9') || ch == '+') b.append(ch);
        }
        return b.toString();
    }
}
