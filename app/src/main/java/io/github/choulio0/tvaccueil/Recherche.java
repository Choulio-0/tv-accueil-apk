package io.github.choulio0.tvaccueil;

import android.app.SearchManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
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
 * Ce qu'on a dit au bouton Parler de l'appli Télécommande (la tablette a déjà compris les mots) :
 * - « ouvre Netflix », « lance YouTube », « mets Disney » ou juste « Spotify » : l'appli s'ouvre ;
 * - « chat qui danse sur YouTube », « cherche Lofi sur Spotify » : la recherche dans cette appli (par un lien) ;
 * - tout le reste : la recherche de la TV (assistant Google), sinon une recherche YouTube.
 * Rien n'est envoyé sur Internet par l'accueil : ce sont les applis de la TV qui cherchent.
 */
final class Recherche {
    /** « ouvre X » : X doit être une appli. */
    private static final Pattern OUVRIR = Pattern.compile(
            "^(?:ouvres|ouvrir|ouvre|lances|lancer|lance|demarrer|demarre|va sur|aller sur|on va sur|passe sur|"
                    + "retourne sur)\\s+(?:l'appli\\s+|l'application\\s+|l'app\\s+|l'|la chaine\\s+|le\\s+|la\\s+|les\\s+)?(.+)$");
    /** « mets X » : une appli si X en est une, sinon on cherche X. */
    private static final Pattern METS = Pattern.compile(
            "^(?:mets moi|mets|mettre|met|je veux voir|je veux|on regarde|regarder|regarde|affiche)\\s+"
                    + "(?:l'appli\\s+|l'application\\s+|l'|le\\s+|la\\s+|les\\s+|un\\s+|une\\s+|des\\s+)?(.+)$");
    /** Ce qui précède « sur YouTube » sans être une recherche (« va sur YouTube »). */
    private static final Pattern ALLER = Pattern.compile("^(?:va|aller|on va|passe|retourne|ouvre|lance|mets|met)$");
    private static final Pattern DANS = Pattern.compile(
            "^(?:cherche|chercher|recherche|rechercher|trouve|trouver|mets moi|mets|joue|regarde)?\\s*(.+?)\\s+"
                    + "(?:sur|dans)\\s+(youtube|you tube|spotify|netflix|disney|disney plus|disney\\+|prime video|"
                    + "prime|crunchyroll)$");
    private static final Pattern CHERCHE = Pattern.compile(
            "^(?:cherche|chercher|recherche|rechercher|trouve|trouver)\\s+(.+)$");

    /** Les mots qu'on dit pour une appli qui porte un autre nom (« météo » → Weather). */
    private static final String[][] SURNOMS = {
            {"meteo", "weather"}, {"letemps", "weather"}, {"casque", "headphones"}, {"casques", "headphones"},
            {"accesadistance", "remoteaccess"}, {"reglages", "parametres"}, {"store", "playstore"},
            {"googleplay", "playstore"}, {"amazon", "primevideo"}, {"amazonprime", "primevideo"},
            {"disney", "disneyplus"}, {"chosen", "thechosen"}, {"crunchy", "crunchyroll"},
    };

    private Recherche() {
    }

    static JSONObject faire(Context c, String dit, List<Appli> applis) throws JSONException {
        JSONObject r = new JSONObject();
        String texte = dit == null ? "" : dit.trim();
        if (texte.isEmpty()) {
            r.put("resultat", "rien");
            r.put("message", "Je n'ai rien entendu");
            return r;
        }
        String bas = texte.toLowerCase(Locale.FRENCH).replace('’', '\'');
        bas = sansAccents(bas).replaceAll("[.!?,;]+$", "").trim();

        // 1. « … sur YouTube » : la recherche dans cette appli.
        Matcher m = DANS.matcher(bas);
        if (m.matches() && !ALLER.matcher(m.group(1)).matches()) {
            String quoi = garderCasse(texte, m.group(1));
            String ou = m.group(2);
            JSONObject x = chercherDans(c, quoi, ou, applis);
            if (x != null) return x;
        }

        // 2. « ouvre Netflix », « va sur YouTube » : une appli, sinon un message.
        m = OUVRIR.matcher(bas);
        if (m.matches()) {
            Appli a = trouver(applis, m.group(1), true);
            if (a != null) return ouvrir(c, a);
            r.put("resultat", "rien");
            r.put("message", "Pas d'appli « " + garderCasse(texte, m.group(1)) + " » sur la TV");
            return r;
        }

        // 3. « mets Disney » (une appli) ou « mets Spider-Man » (une recherche) ; « Spotify » tout seul.
        m = METS.matcher(bas);
        boolean mets = m.matches();
        Appli a = trouver(applis, mets ? m.group(1) : bas, mets);
        if (a != null) return ouvrir(c, a);

        // 4. La recherche de la TV.
        String quoi = texte;
        if (mets) {
            quoi = garderCasse(texte, m.group(1));
        } else {
            m = CHERCHE.matcher(bas);
            if (m.matches()) quoi = garderCasse(texte, m.group(1));
        }
        return chercher(c, quoi);
    }

    /** La meilleure appli pour ce nom (« netflix », « disney plus », « you tube »…), ou null. */
    static Appli trouver(List<Appli> applis, String nom, boolean demande) {
        String voulu = cle(nom);
        if (voulu.length() < 2) return null;
        for (String[] s : SURNOMS) {
            if (voulu.equals(s[0])) {
                // Le surnom seulement s'il y a bien une appli de ce nom ; sinon on garde le mot dit.
                for (Appli a : applis) {
                    if (cle(a.nom).startsWith(s[1])) {
                        voulu = s[1];
                        break;
                    }
                }
                break;
            }
        }
        Appli egale = null, debut = null, dedans = null;
        for (Appli a : applis) {
            String n = cle(a.nom);
            if (n.isEmpty()) continue;
            if (n.equals(voulu)) egale = a;
            else if (n.startsWith(voulu) || voulu.startsWith(n)) {
                if (debut == null || a.nom.length() < debut.nom.length()) debut = a;
            } else if (demande && voulu.length() >= 4 && n.contains(voulu)) {
                if (dedans == null || a.nom.length() < dedans.nom.length()) dedans = a;
            }
        }
        if (egale != null) return egale;
        // Sans « ouvre » devant, il faut que ce soit vraiment le nom (« prime » → Prime Video, mais pas « la »).
        if (debut != null && (demande || voulu.length() >= 4)) return debut;
        return dedans;
    }

    /** Le nom réduit à ses lettres : « Disney+ » et « disney plus » → « disneyplus ». */
    private static String cle(String s) {
        String t = sansAccents(s.toLowerCase(Locale.FRENCH)).replace("+", "plus");
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < t.length(); i++) {
            char ch = t.charAt(i);
            if ((ch >= 'a' && ch <= 'z') || (ch >= '0' && ch <= '9')) b.append(ch);
        }
        String k = b.toString();
        if (k.startsWith("lapplication")) k = k.substring(12);
        else if (k.startsWith("lappli")) k = k.substring(6);
        return k;
    }

    private static String sansAccents(String s) {
        return java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
    }

    /** Le morceau « quoi » avec ses majuscules d'origine, si on le retrouve dans ce qui a été dit. */
    private static String garderCasse(String dit, String morceau) {
        String d = sansAccents(dit.toLowerCase(Locale.FRENCH));
        int i = d.indexOf(morceau);
        if (i >= 0 && d.length() == dit.length()) return dit.substring(i, i + morceau.length());
        return morceau;
    }

    private static JSONObject ouvrir(Context c, Appli a) throws JSONException {
        JSONObject r = new JSONObject();
        try {
            ServiceVolume.pourLancer(c).startActivity(a.intention());
            r.put("resultat", "appli");
            r.put("message", a.nom + " s'ouvre sur la TV");
        } catch (RuntimeException e) {
            r.put("resultat", "rien");
            r.put("message", a.nom + " ne s'ouvre pas");
        }
        return r;
    }

    /** « quoi » dans YouTube ou Spotify (par un lien de recherche) ; les autres : l'appli est ouverte. */
    private static JSONObject chercherDans(Context c, String quoi, String ou, List<Appli> applis)
            throws JSONException {
        String q = Uri.encode(quoi);
        if (ou.contains("tube")) {
            JSONObject r = Liens.ouvrir(c, "https://www.youtube.com/results?search_query=" + q);
            if (r.optString("resultat").equals("ouvert")) {
                r.put("resultat", "recherche");
                r.put("message", "YouTube cherche « " + quoi + " »");
            }
            return r;
        }
        if (ou.equals("spotify")) {
            JSONObject r = Liens.ouvrir(c, "https://open.spotify.com/search/" + q);
            if (r.optString("resultat").equals("ouvert")) {
                r.put("resultat", "recherche");
                r.put("message", "Spotify cherche « " + quoi + " »");
            }
            return r;
        }
        Appli a = trouver(applis, ou, true);
        if (a == null) return null;
        JSONObject r = ouvrir(c, a);
        if (r.optString("resultat").equals("appli")) {
            r.put("message", a.nom + " est ouvert : cherche « " + quoi + " » avec le clavier de l'appli");
        }
        return r;
    }

    /** La recherche de la TV : assistant Google (recherche globale), sinon recherche web, sinon YouTube. */
    private static JSONObject chercher(Context c, String quoi) throws JSONException {
        PackageManager pm = c.getPackageManager();
        Context lanceur = ServiceVolume.pourLancer(c);
        String[] actions = {"android.search.action.GLOBAL_SEARCH", Intent.ACTION_WEB_SEARCH, Intent.ACTION_SEARCH};
        for (String action : actions) {
            Intent i = new Intent(action).putExtra(SearchManager.QUERY, quoi).putExtra("query", quoi);
            ResolveInfo ri;
            try {
                ri = pm.resolveActivity(i, PackageManager.MATCH_DEFAULT_ONLY);
            } catch (RuntimeException e) {
                ri = null;
            }
            if (ri == null || ri.activityInfo == null) continue;
            String p = ri.activityInfo.packageName;
            // Le « bouchon » de Google et le sélecteur d'Android ne cherchent rien.
            if (p.equals("com.google.android.tv.frameworkpackagestubs") || p.equals("android")
                    || p.equals(c.getPackageName())) continue;
            i.setComponent(new ComponentName(p, ri.activityInfo.name))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            try {
                lanceur.startActivity(i);
                JSONObject r = new JSONObject();
                r.put("resultat", "recherche");
                r.put("message", "La TV cherche « " + quoi + " »");
                return r;
            } catch (RuntimeException e) {
                Log.w(Serveur.JOURNAL, "recherche refusée par " + p, e);
            }
        }
        JSONObject r = Liens.ouvrir(c, "https://www.youtube.com/results?search_query=" + Uri.encode(quoi));
        if (r.optString("resultat").equals("ouvert")) {
            r.put("resultat", "recherche");
            r.put("message", "YouTube cherche « " + quoi + " »");
        } else {
            r.put("resultat", "rien");
            r.put("message", "La TV ne sait pas chercher « " + quoi + " »");
        }
        return r;
    }
}
