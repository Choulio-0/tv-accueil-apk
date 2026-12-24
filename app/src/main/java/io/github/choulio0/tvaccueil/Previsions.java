package io.github.choulio0.tvaccueil;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Le temps maintenant et les six jours qui viennent, dans la réponse d'Open-Meteo (gratuit, sans clé). */
final class Previsions {
    static final class Jour {
        /** « Aujourd'hui », puis « Vendredi »… */
        final String nom;
        final int code, max, min;
        /** Risque de pluie en %, -1 si inconnu. */
        final int pluie;

        Jour(String nom, int code, int max, int min, int pluie) {
            this.nom = nom;
            this.code = code;
            this.max = max;
            this.min = min;
            this.pluie = pluie;
        }
    }

    private static final String[] JOURS = {"Lundi", "Mardi", "Mercredi", "Jeudi", "Vendredi", "Samedi", "Dimanche"};

    final int degres, ressenti, vent, code;
    final boolean jour;
    final List<Jour> jours = new ArrayList<>();

    /** Lit la réponse. JSONException ou DateTimeException si elle n'a pas la forme attendue. */
    Previsions(String json) throws JSONException {
        JSONObject o = new JSONObject(json), c = o.getJSONObject("current"), d = o.getJSONObject("daily");
        degres = degres(c.getDouble("temperature_2m"));
        ressenti = degres(c.getDouble("apparent_temperature"));
        vent = degres(c.getDouble("wind_speed_10m"));
        code = c.getInt("weather_code");
        jour = c.getInt("is_day") == 1;
        JSONArray dates = d.getJSONArray("time"), codes = d.getJSONArray("weather_code"),
                max = d.getJSONArray("temperature_2m_max"), min = d.getJSONArray("temperature_2m_min"),
                pluie = d.getJSONArray("precipitation_probability_max");
        for (int i = 0; i < dates.length(); i++) {
            // Le dernier jour est parfois incomplet.
            if (codes.isNull(i) || max.isNull(i) || min.isNull(i)) break;
            String nom = i == 0 ? "Aujourd'hui"
                    : JOURS[LocalDate.parse(dates.getString(i)).getDayOfWeek().getValue() - 1];
            jours.add(new Jour(nom, codes.getInt(i), degres(max.getDouble(i)), degres(min.getDouble(i)),
                    pluie.optInt(i, -1)));
        }
    }

    private static int degres(double v) {
        return (int) Math.round(v);
    }

    static String adresse(JSONObject ville) {
        return String.format(Locale.ROOT, "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f"
                        + "&current=temperature_2m,apparent_temperature,weather_code,is_day,wind_speed_10m"
                        + "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max"
                        + "&timezone=auto&forecast_days=6",
                ville.optDouble("latitude"), ville.optDouble("longitude"));
    }

    /** La ville envoyée par le téléphone, {ville, latitude, longitude} et rien d'autre ; null si elle est mal écrite. */
    static JSONObject ville(JSONObject o) throws JSONException {
        String nom = o.optString("ville").trim();
        double lat = o.optDouble("latitude"), lon = o.optDouble("longitude");
        // Écrit dans ce sens pour refuser aussi NaN (nombre absent).
        if (nom.isEmpty() || nom.length() > 80 || !(Math.abs(lat) <= 90) || !(Math.abs(lon) <= 180)) return null;
        return new JSONObject().put("ville", nom).put("latitude", lat).put("longitude", lon);
    }

    /** Le ciel en mots (codes WMO). */
    static String ciel(int code) {
        if (code == 0) return "Ciel dégagé";
        if (code <= 2) return "Quelques nuages";
        if (code == 3) return "Couvert";
        if (code == 45 || code == 48) return "Brouillard";
        if (code >= 95) return "Orage";
        if ((code >= 71 && code <= 77) || code == 85 || code == 86) return "Neige";
        if (code >= 51 && code <= 57) return "Bruine";
        return code >= 80 ? "Averses" : "Pluie";
    }
}
