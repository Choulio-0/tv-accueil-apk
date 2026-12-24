package io.github.choulio0.tvaccueil;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Locale;

/** Les textes du haut à gauche : salutation, heure, date. */
final class Textes {
    private Textes() {
    }

    /**
     * « Bonjour, Ana » de 6 h à 18 h, « Bonsoir, Ana » de 18 h à minuit, « Bonne nuit, Ana » de minuit à 6 h,
     * avec le prénom du profil de la TV.
     */
    static String salutation(int heure, String prenom) {
        String s = heure >= 6 && heure < 18 ? "Bonjour" : heure >= 18 ? "Bonsoir" : "Bonne nuit";
        return avecPrenom(s, prenom);
    }

    static String avecPrenom(String s, String prenom) {
        return prenom == null || prenom.isEmpty() ? s : s + ", " + prenom;
    }

    /** « 14:05 » (24 h). */
    static String heure(Calendar c) {
        return String.format(Locale.FRANCE, "%d:%02d", c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE));
    }

    /** « Lundi 14 décembre ». */
    static String date(Calendar c) {
        SimpleDateFormat f = new SimpleDateFormat("EEEE d MMMM", Locale.FRANCE);
        f.setTimeZone(c.getTimeZone());
        String s = f.format(c.getTime());
        return s.isEmpty() ? s : s.substring(0, 1).toUpperCase(Locale.FRANCE) + s.substring(1);
    }

    /** « 48 Mbit/s », « 3,4 Mbit/s ». */
    static String vitesse(long octets, long ms) {
        double v = octets * 8 / 1000.0 / ms;
        return String.format(Locale.FRANCE, v < 9.95 ? "%.1f Mbit/s" : "%.0f Mbit/s", v);
    }

    /** « Version 98 (Joyeuses Fêtes) » → « Joyeuses Fêtes ». */
    static String nomDuTitre(String titre) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("Version \\d+ \\((.+)\\)").matcher(titre);
        return m.matches() ? m.group(1) : "";
    }
}
