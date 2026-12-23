package io.github.choulio0.tvaccueil;

import android.app.ActivityManager;
import android.content.Context;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Environment;
import android.os.StatFs;
import android.os.SystemClock;
import android.provider.Settings;

import java.util.Locale;

/**
 * Popup Paramètres : en haut, le stockage libre, la mémoire libre, la version d'Android et depuis quand la TV est
 * allumée. Dessous, des raccourcis vers les réglages de la TV (deux colonnes), « Réglages de l'accueil » et
 * « Tous les paramètres ». Le Bluetooth est dans la popup Casque.
 */
final class PopupParametres extends PopupListe {
    interface Actions {
        /** Ouvre le premier réglage de la liste que la TV connaît (sinon tous les paramètres). */
        void reglage(String... actions);

        void reglagesDeLAccueil();
    }

    private Actions actions;

    PopupParametres(Context c, Typeface normal, Typeface semiGras) {
        super(c, normal, semiGras);
        largeurPanneau = 960;
        colonnes = 2;
        colonnesInfos = 4;
    }

    void setActions(Actions a) {
        actions = a;
    }

    @Override
    protected void remplir() {
        titre = "Paramètres";
        String nom = nomDeLaTv();
        if (!nom.isEmpty()) sousTitre = nom;

        try {
            StatFs fs = new StatFs(Environment.getDataDirectory().getPath());
            infos.add(new Info("Stockage libre", taille(fs.getAvailableBytes())));
        } catch (RuntimeException ignore) {
            // Rien à lire.
        }
        ActivityManager am = getContext().getSystemService(ActivityManager.class);
        if (am != null) {
            ActivityManager.MemoryInfo m = new ActivityManager.MemoryInfo();
            am.getMemoryInfo(m);
            infos.add(new Info("Mémoire libre", taille(m.availMem)));
        }
        infos.add(new Info("Android", Build.VERSION.RELEASE));
        infos.add(new Info("Allumée depuis", duree(SystemClock.elapsedRealtime())));

        ligne("Réseau", Settings.ACTION_WIRELESS_SETTINGS, Settings.ACTION_WIFI_SETTINGS);
        ligne("Image et son", Settings.ACTION_DISPLAY_SETTINGS, Settings.ACTION_SOUND_SETTINGS);
        ligne("Applis", Settings.ACTION_APPLICATION_SETTINGS, Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS);
        ligne("Date et heure", Settings.ACTION_DATE_SETTINGS);
        ligne("Stockage", Settings.ACTION_INTERNAL_STORAGE_SETTINGS);
        ligne("À propos", Settings.ACTION_DEVICE_INFO_SETTINGS);
        lignes.add(new Ligne("Réglages de l'accueil", "", "", false, () -> {
            if (actions != null) actions.reglagesDeLAccueil();
        }));
        ligne("Tous les paramètres", Settings.ACTION_SETTINGS);
    }

    private void ligne(String nom, String... reglages) {
        lignes.add(new Ligne(nom, "", "", false, () -> {
            if (actions != null) actions.reglage(reglages);
        }));
    }

    private String nomDeLaTv() {
        try {
            String n = Settings.Global.getString(getContext().getContentResolver(), Settings.Global.DEVICE_NAME);
            return n == null ? "" : n.trim();
        } catch (RuntimeException e) {
            return "";
        }
    }

    /** « 1,8 Go » ou « 310 Mo ». */
    static String taille(long octets) {
        double mo = octets / (1024.0 * 1024.0);
        if (mo >= 1000) return String.format(Locale.FRANCE, "%.1f Go", mo / 1024.0);
        return Math.round(mo) + " Mo";
    }

    /** « 3 h 12 », « 2 j 4 h » ou « 25 min ». */
    static String duree(long ms) {
        long min = ms / 60_000L;
        long h = min / 60, j = h / 24;
        if (j > 0) return j + " j " + (h % 24) + " h";
        if (h > 0) return h + " h " + String.format(Locale.FRANCE, "%02d", min % 60);
        return min + " min";
    }
}
