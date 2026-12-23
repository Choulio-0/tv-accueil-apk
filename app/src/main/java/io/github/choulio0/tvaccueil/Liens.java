package io.github.choulio0.tvaccueil;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.util.Log;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * « Envoyer à la TV » : ouvre un lien dans la bonne appli de la TV.
 * 1. une appli qui reconnaît le lien (YouTube, Netflix, Disney+, Spotify…) ;
 *    (liens Crunchyroll et Prime Video d'abord mis à la forme que leurs applis TV comprennent : voir normaliser) ;
 * 2. sinon, si c'est le site d'une appli installée (Prime Video, Crunchyroll…), cette appli, sans le film ;
 * 3. sinon le navigateur, ouvert directement avec le lien ;
 * 4. sinon un message clair.
 */
final class Liens {
    private static final Pattern URL = Pattern.compile("https?://[^\\s<>\"]+", Pattern.CASE_INSENSITIVE);
    /** Le « faux navigateur » de Google TV, qui répond à tous les liens pour dire qu'il n'y a pas de navigateur. */
    private static final String BOUCHON = "com.google.android.tv.frameworkpackagestubs";

    /** Un lien de titre Disney+ (« …/browse/entity-UUID »). */
    private static final Pattern ENTITE_DISNEY = Pattern.compile("/browse/(entity-[0-9a-fA-F-]{36})");
    /** Les navigateurs essayés, dans cet ordre (le TCL est celui de la Hisense). */
    private static final String[] NAVIGATEURS = {
            "com.tcl.browser", "org.mozilla.tv.firefox", "com.android.chrome", "com.opera.browser",
            "org.mozilla.firefox", "com.phlox.tvwebbrowser", "com.cloudmosa.puffinTV"
    };
    /** Domaine → appli, quand l'appli ne reconnaît pas ses propres liens. */
    private static final String[][] SITES = {
            {"primevideo.com", "com.amazon.amazonvideo.livingroom"},
            {"amazon.", "com.amazon.amazonvideo.livingroom"},
            {"crunchyroll.com", "com.crunchyroll.crunchyroid"},
            {"music.youtube.com", "com.google.android.youtube.tvmusic"},
            {"youtube.com", "com.google.android.youtube.tv"},
            {"youtu.be", "com.google.android.youtube.tv"},
            {"netflix.com", "com.netflix.ninja"},
            {"disneyplus.com", "com.disney.disneyplus"},
            {"spotify.com", "com.spotify.tv.android"},
            {"thechosen", "net.comeandsee.ott.thechosen"},
            {"angel.com", "net.comeandsee.ott.thechosen"},
    };

    private Liens() {
    }

    /** Le premier lien trouvé dans un texte partagé (« Regarde ça https://youtu.be/… »), ou null. */
    static String extraire(String texte) {
        if (texte == null) return null;
        Matcher m = URL.matcher(texte);
        if (!m.find()) return null;
        String u = m.group();
        while (!u.isEmpty() && ".,;:!?)]}".indexOf(u.charAt(u.length() - 1)) >= 0) u = u.substring(0, u.length() - 1);
        return u;
    }

    /**
     * youtu.be/ID et youtube.com/shorts/ID → youtube.com/watch?v=ID (ce que l'appli TV comprend).
     * Crunchyroll (lot 15) : son appli TV ne prend que ses propres liens → crunchyroll.com/[fr/]series/ID/… devient
     * crunchyroll://series/ID (et /watch/ID → crunchyroll://watch/ID). Prime Video : son appli ne prend que
     * app.primevideo.com (et watch.amazon…) → un lien Prime Video ou Amazon avec ?gti=… devient
     * https://app.primevideo.com/detail?gti=…. Vérifié sur la Hisense (To Be Hero X, Invincible).
     * Disney+ (lot 15 ter) : un lien « …/browse/entity-UUID » (avec ou sans www, langue) prend la forme exacte d'un
     * lien partagé par l'appli Disney+, la seule vérifiée sur la TV : https://disneyplus.com/fr-FR/browse/entity-UUID
     * (« www.disneyplus.com/fr-FR/… » n'ouvrait rien).
     */
    static Uri normaliser(Uri u) {
        String hote = hote(u);
        List<String> seg = u.getPathSegments();
        if (hote.equals("crunchyroll.com") || hote.endsWith(".crunchyroll.com")) {
            for (int i = 0; i + 1 < seg.size(); i++) {
                String s = seg.get(i);
                if ((s.equals("series") || s.equals("watch")) && seg.get(i + 1).matches("[A-Z0-9]{8,16}")) {
                    return Uri.parse("crunchyroll://" + s + "/" + seg.get(i + 1));
                }
            }
        }
        if (hote.equals("disneyplus.com") || hote.endsWith(".disneyplus.com")) {
            java.util.regex.Matcher m = ENTITE_DISNEY.matcher(u.getPath() == null ? "" : u.getPath());
            if (m.find()) return Uri.parse("https://disneyplus.com/fr-FR/browse/" + m.group(1));
        }
        if (hote.contains("primevideo.") || hote.contains("amazon.")) {
            String gti = null;
            try {
                gti = u.getQueryParameter("gti");
            } catch (UnsupportedOperationException ignore) {
                // Lien sans partie « ?… ».
            }
            if (gti != null && gti.startsWith("amzn1.dv.gti.")) {
                return Uri.parse("https://app.primevideo.com/detail").buildUpon().appendQueryParameter("gti", gti).build();
            }
        }
        if (hote.equals("youtu.be") && !seg.isEmpty()) {
            Uri.Builder b = Uri.parse("https://www.youtube.com/watch").buildUpon().appendQueryParameter("v", seg.get(0));
            String t = u.getQueryParameter("t");
            if (t != null) b.appendQueryParameter("t", t);
            return b.build();
        }
        if (hote.endsWith("youtube.com") && !hote.startsWith("music.")) {
            if (seg.size() >= 2 && (seg.get(0).equals("shorts") || seg.get(0).equals("live"))) {
                return Uri.parse("https://www.youtube.com/watch").buildUpon().appendQueryParameter("v", seg.get(1)).build();
            }
            if (!hote.equals("www.youtube.com")) return u.buildUpon().authority("www.youtube.com").build();
        }
        return u;
    }

    static JSONObject ouvrir(Context c, String texte) throws JSONException {
        JSONObject r = new JSONObject();
        String lien = extraire(texte);
        if (lien == null) {
            r.put("resultat", "rien");
            r.put("message", "Pas de lien à ouvrir");
            Bulle.montrer(c, "Pas de lien à ouvrir");
            return r;
        }
        Uri origine = Uri.parse(lien);
        Uri u = normaliser(origine);
        PackageManager pm = c.getPackageManager();
        Context lanceur = ServiceVolume.pourLancer(c);

        // 1. Une appli qui reconnaît ce lien (un lien « crunchyroll:// » n'est pas forcément « BROWSABLE »).
        boolean web = "http".equalsIgnoreCase(u.getScheme()) || "https".equalsIgnoreCase(u.getScheme());
        Intent voir = new Intent(Intent.ACTION_VIEW, u);
        if (web) voir.addCategory(Intent.CATEGORY_BROWSABLE);
        ResolveInfo choisie = null;
        try {
            List<ResolveInfo> liste = pm.queryIntentActivities(voir, PackageManager.MATCH_DEFAULT_ONLY);
            for (ResolveInfo ri : liste) {
                String p = ri.activityInfo.packageName;
                if (p.equals(BOUCHON) || p.equals("android") || p.equals(c.getPackageName())) continue;
                choisie = ri;
                break;
            }
        } catch (RuntimeException ignore) {
            // On passe à la suite.
        }
        if (choisie != null) {
            String p = choisie.activityInfo.packageName;
            Intent i = new Intent(voir)
                    .setComponent(new ComponentName(p, choisie.activityInfo.name))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            if (p.equals("com.netflix.ninja")) i.putExtra("source", "30");
            if (demarrer(lanceur, i)) {
                r.put("resultat", "ouvert");
                r.put("appli", nom(pm, p));
                r.put("message", "Ouvert dans " + nom(pm, p));
                return r;
            }
        }

        // 1 bis. Les liens de titre Disney+ et Prime Video (déjà mis à la bonne forme par normaliser) : leur appli,
        // si elle les prend sans se déclarer « BROWSABLE » pour eux (une appli TV n'est pas toujours déclarée pour
        // les navigateurs). Seulement ces deux formes précises, pour ne pas ouvrir une appli sur un lien qu'elle
        // ne comprend pas.
        if (web) {
            String paquetSite = null;
            String h = hote(u), chemin = u.getPath() == null ? "" : u.getPath();
            if (h.equals("disneyplus.com") && ENTITE_DISNEY.matcher(chemin).find()) {
                paquetSite = "com.disney.disneyplus";
            } else if (h.equals("app.primevideo.com") && chemin.startsWith("/detail")
                    && u.toString().contains("gti=amzn1.dv.gti.")) {
                paquetSite = "com.amazon.amazonvideo.livingroom";
            }
            if (paquetSite != null) {
                Intent direct = new Intent(Intent.ACTION_VIEW, u).setPackage(paquetSite);
                ResolveInfo ri = null;
                try {
                    List<ResolveInfo> l = pm.queryIntentActivities(direct, PackageManager.MATCH_DEFAULT_ONLY);
                    if (!l.isEmpty()) ri = l.get(0);
                } catch (RuntimeException ignore) {
                    // On passe à la suite.
                }
                if (ri != null) {
                    Intent i = new Intent(direct)
                            .setComponent(new ComponentName(paquetSite, ri.activityInfo.name))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                    if (demarrer(lanceur, i)) {
                        r.put("resultat", "ouvert");
                        r.put("appli", nom(pm, paquetSite));
                        r.put("message", "Ouvert dans " + nom(pm, paquetSite));
                        return r;
                    }
                }
            }
        }

        // La suite (appli seule, navigateur) repart du lien web d'origine.
        if (!web) u = origine;

        // 2. Le site d'une appli installée qui ne sait pas ouvrir ce lien : on ouvre l'appli.
        String hote = hote(u);
        for (String[] site : SITES) {
            if (!hote.contains(site[0])) continue;
            if (site[0].equals("amazon.") && !u.toString().contains("/video")) continue;
            Intent i = ouvrirAppli(pm, site[1]);
            if (i != null && demarrer(lanceur, i)) {
                String n = nom(pm, site[1]);
                String m = n + " ne sait pas ouvrir ce film directement : l'appli est ouverte sur la TV";
                r.put("resultat", "appli");
                r.put("appli", n);
                r.put("message", m);
                Bulle.montrer(c, n + " ne sait pas ouvrir ce lien directement");
                return r;
            }
        }

        // 3. Le navigateur, ouvert directement avec le lien (le TCL ne se déclare pas pour les liens).
        for (String p : NAVIGATEURS) {
            Intent i = ouvrirAppli(pm, p);
            if (i == null) continue;
            Intent avecLien = new Intent(Intent.ACTION_VIEW, u)
                    .setComponent(i.getComponent())
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            if (demarrer(lanceur, avecLien)) {
                r.put("resultat", "navigateur");
                r.put("appli", nom(pm, p));
                r.put("message", "Ouvert dans le navigateur de la TV");
                return r;
            }
        }

        // 4. Rien.
        r.put("resultat", "rien");
        r.put("message", "Aucune appli de la TV ne peut ouvrir ce lien");
        Bulle.montrer(c, "Aucune appli de la TV ne peut ouvrir ce lien");
        return r;
    }

    private static String hote(Uri u) {
        String h = u.getHost();
        return h == null ? "" : h.toLowerCase(Locale.ROOT);
    }

    /** De quoi ouvrir une appli installée (écran d'accueil TV, sinon téléphone), ou null. */
    private static Intent ouvrirAppli(PackageManager pm, String paquet) {
        Intent i = pm.getLeanbackLaunchIntentForPackage(paquet);
        if (i == null) i = pm.getLaunchIntentForPackage(paquet);
        if (i == null || i.getComponent() == null) return null;
        return i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
    }

    private static boolean demarrer(Context c, Intent i) {
        try {
            c.startActivity(i);
            return true;
        } catch (RuntimeException e) {
            Log.w(Serveur.JOURNAL, "lien refusé par " + i.getComponent(), e);
            return false;
        }
    }

    private static String nom(PackageManager pm, String paquet) {
        try {
            ApplicationInfo ai = pm.getApplicationInfo(paquet, 0);
            CharSequence n = pm.getApplicationLabel(ai);
            return n == null ? paquet : n.toString();
        } catch (PackageManager.NameNotFoundException e) {
            return paquet;
        }
    }
}
