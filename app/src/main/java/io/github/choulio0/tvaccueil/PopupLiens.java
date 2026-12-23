package io.github.choulio0.tvaccueil;

import android.content.Context;
import android.graphics.Typeface;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.Locale;

/**
 * Popup Mes liens (rangée du haut, entre Fond d'écran et Sources) : les liens que le profil de la TV a
 * enregistrés dans l'appli Télécommande (onglet Lien → Mes liens), dans leur ordre. Le nom, et le site dessous ;
 * OK ouvre le lien sur la TV (dans la bonne appli, comme « Envoyer à la TV »). Ils se gèrent dans l'appli.
 */
final class PopupLiens extends PopupListe {
    interface Actions {
        void ouvrirLien(String lien);
    }

    private Actions actions;

    PopupLiens(Context c, Typeface normal, Typeface semiGras) {
        super(c, normal, semiGras);
        largeurPanneau = 720;
    }

    void setActions(Actions a) {
        actions = a;
    }

    @Override
    protected void remplir() {
        titre = "Mes liens";
        Profils.Profil p = Profils.courant(getContext());
        JSONArray l;
        try {
            l = p == null || p.liens == null ? new JSONArray() : new JSONArray(p.liens);
        } catch (JSONException e) {
            l = new JSONArray();
        }
        for (int i = 0; i < l.length(); i++) {
            JSONObject o = l.optJSONObject(i);
            if (o == null) continue;
            String u = o.optString("u", "");
            if (u.isEmpty()) continue;
            lignes.add(new Ligne(o.optString("n", u), site(u), "", false, () -> {
                if (actions != null) actions.ouvrirLien(u);
            }));
        }
        if (lignes.isEmpty()) {
            vide = "Enregistre des liens dans l'appli Télécommande : onglet Lien, l'étoile";
        }
    }

    /** Le site du lien, lisible (YouTube, Netflix…), sinon son adresse. */
    static String site(String url) {
        String h;
        try {
            h = Uri.parse(url).getHost();
        } catch (RuntimeException e) {
            h = null;
        }
        if (h == null) return "";
        h = h.toLowerCase(Locale.ROOT).replaceFirst("^(www\\.|m\\.)", "");
        if (h.contains("youtube.") || h.equals("youtu.be")) return "YouTube";
        if (h.contains("netflix.")) return "Netflix";
        if (h.contains("disneyplus.")) return "Disney+";
        if (h.contains("spotify.")) return "Spotify";
        if (h.contains("primevideo.") || h.contains("amazon.")) return "Prime Video";
        if (h.contains("crunchyroll.")) return "Crunchyroll";
        if (h.contains("twitch.")) return "Twitch";
        return h;
    }
}
