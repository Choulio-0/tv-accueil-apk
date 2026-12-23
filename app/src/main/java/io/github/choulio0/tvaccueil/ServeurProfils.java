package io.github.choulio0.tvaccueil;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.List;
import java.util.Locale;

/** Les profils pour l'appli Télécommande : liste, photo, créer, renommer, supprimer, passer, dock et Mes liens. */
final class ServeurProfils {
    private final Serveur serveur;
    private final Context ctx;

    ServeurProfils(Serveur serveur) {
        this.serveur = serveur;
        ctx = serveur.ctx;
    }

    // ---------- Les profils ----------

    /** {profils:[{id, prenom, couleur "#rrggbb", photo (0 = aucune)}], courant, max}. */
    JSONObject liste() throws JSONException {
        JSONArray l = new JSONArray();
        for (Profils.Profil p : Profils.liste(ctx)) {
            JSONObject o = new JSONObject();
            o.put("id", p.id);
            o.put("prenom", p.prenom);
            o.put("couleur", String.format(Locale.ROOT, "#%06x", p.couleurRond() & 0xFFFFFF));
            o.put("photo", p.photo);
            l.put(o);
        }
        JSONObject r = new JSONObject();
        r.put("profils", l);
        Profils.Profil c = Profils.courant(ctx);
        r.put("courant", c == null ? "" : c.id);
        r.put("max", Profils.MAX);
        return r;
    }

    Reponse photo(String id) {
        Profils.Profil p = Profils.profil(ctx, id);
        if (p == null || p.photo == 0) return Reponse.erreur(404, "photo");
        return Reponse.jpeg(Profils.fichierPhoto(ctx, p.id), "photo");
    }

    Reponse profilCreer(JSONObject o) throws JSONException {
        if (Profils.nettoyer(o.optString("prenom")) == null) return Reponse.erreur(400, "prenom");
        if (Profils.nombre(ctx) >= Profils.MAX) return Reponse.erreur(403, "max");
        Profils.Profil p = Profils.creer(ctx, o.optString("prenom"));
        if (p == null) return Reponse.erreur(403, "max");
        JSONObject r = new JSONObject();
        r.put("id", p.id);
        r.put("prenom", p.prenom);
        return Reponse.json(200, r);
    }

    Reponse profilPrenom(JSONObject o) throws JSONException {
        if (!Profils.renommer(ctx, o.optString("id"), o.optString("prenom"))) return Reponse.erreur(400, "prenom");
        return Reponse.ok();
    }

    Reponse profilPhoto(JSONObject o) throws JSONException {
        byte[] jpeg;
        try {
            jpeg = android.util.Base64.decode(o.optString("photo"), android.util.Base64.DEFAULT);
        } catch (IllegalArgumentException e) {
            return Reponse.erreur(400, "photo");
        }
        if (!Profils.setPhoto(ctx, o.optString("id"), jpeg)) return Reponse.erreur(400, "photo");
        return Reponse.ok();
    }

    Reponse profilSupprimer(JSONObject o) throws JSONException {
        String id = o.optString("id");
        if (Profils.profil(ctx, id) == null) return Reponse.erreur(404, "profil");
        if (!Profils.supprimer(ctx, id)) return Reponse.erreur(403, "dernier");
        return Reponse.ok();
    }

    /** La TV passe sur ce profil (seulement quand l'appli le demande). */
    Reponse profilPasser(JSONObject o) throws JSONException {
        String id = o.optString("id");
        Profils.Profil avant = Profils.courant(ctx);
        if (!Profils.passer(ctx, id)) return Reponse.erreur(404, "profil");
        Profils.Profil p = Profils.courant(ctx);
        if (p != null && (avant == null || !avant.id.equals(p.id))) {
            Bulle.montrer(ctx, p.prenom.isEmpty() ? "Profil changé" : "Profil de " + p.prenom);
        }
        return Reponse.ok();
    }

    /** Le dock d'un profil : {dock:[{p, n}]} (les applis installées seulement). */
    Reponse dock(String id) throws JSONException {
        Profils.Profil p = Profils.profil(ctx, id);
        if (p == null) return Reponse.erreur(404, "profil");
        JSONArray l = new JSONArray();
        for (Appli a : Applis.dockDe(p, serveur.applis())) {
            JSONObject o = new JSONObject();
            o.put("p", a.paquet());
            o.put("n", a.nom);
            l.put(o);
        }
        JSONObject r = new JSONObject();
        r.put("dock", l);
        return Reponse.json(200, r);
    }

    Reponse dockEnregistrer(JSONObject o) throws JSONException {
        Profils.Profil p = Profils.profil(ctx, o.optString("id"));
        JSONArray a = o.optJSONArray("dock");
        if (p == null || a == null) return Reponse.erreur(400, "dock");
        java.util.List<String> paquets = new java.util.ArrayList<>();
        for (int i = 0; i < a.length(); i++) {
            String x = a.optString(i, "").trim();
            if (!x.isEmpty() && x.length() < 256 && !paquets.contains(x)) paquets.add(x);
        }
        Applis.sauverPaquets(ctx, p, paquets, serveur.applis());
        return Reponse.ok();
    }

    // ---------- Les liens enregistrés d'un profil (onglet Lien → Mes liens de l'appli) ----------

    /** {liens:[{n, u}]} dans l'ordre choisi dans l'appli. */
    Reponse liens(String id) throws JSONException {
        Profils.Profil p = Profils.profil(ctx, id);
        if (p == null) return Reponse.erreur(404, "profil");
        JSONArray l;
        try {
            l = p.liens == null ? new JSONArray() : new JSONArray(p.liens);
        } catch (JSONException e) {
            l = new JSONArray();
        }
        JSONObject r = new JSONObject();
        r.put("liens", l);
        return Reponse.json(200, r);
    }

    /** {id, liens:[{n, u}]} : remplace toute la liste (ajout, nom, ordre, suppression). 200 liens au plus. */
    Reponse liensEnregistrer(JSONObject o) throws JSONException {
        JSONArray a = o.optJSONArray("liens");
        if (a == null) return Reponse.erreur(400, "liens");
        JSONArray propre = new JSONArray();
        for (int i = 0; i < a.length() && propre.length() < 200; i++) {
            JSONObject x = a.optJSONObject(i);
            if (x == null) continue;
            String u = x.optString("u", "").trim(), n = x.optString("n", "").trim();
            if (u.isEmpty() || u.length() > 4000) continue;
            if (n.isEmpty()) n = u;
            if (n.length() > 80) n = n.substring(0, 80);
            JSONObject y = new JSONObject();
            y.put("n", n);
            y.put("u", u);
            propre.put(y);
        }
        if (!Profils.setLiens(ctx, o.optString("id"), propre.toString())) return Reponse.erreur(404, "profil");
        return Reponse.ok();
    }
}
