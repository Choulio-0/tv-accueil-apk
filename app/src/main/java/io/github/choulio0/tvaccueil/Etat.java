package io.github.choulio0.tvaccueil;

import android.content.ContentResolver;
import android.content.Context;
import android.database.ContentObserver;
import android.media.AudioDeviceCallback;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.os.Handler;
import android.provider.Settings;

import java.io.BufferedReader;
import java.io.InputStreamReader;

/**
 * Ce que montrent les icônes d'état du haut à droite :
 * casque (Bluetooth ou filaire) branché, et accès à distance (ADB par le réseau) ouvert.
 */
final class Etat {
    interface Ecouteur {
        void etat(boolean casque, boolean distance);
    }

    /** AudioDeviceInfo.TYPE_BLE_HEADSET (Android 12), écrit en dur pour compiler avec Android 11. */
    private static final int TYPE_BLE_HEADSET = 26;
    private static final long SONDAGE = 20_000L;

    private final Context ctx;
    private final Handler principal;
    private final Ecouteur ecouteur;
    private final AudioManager audio;
    private boolean enMarche;
    private boolean casque, distance;

    private final AudioDeviceCallback appareils = new AudioDeviceCallback() {
        @Override
        public void onAudioDevicesAdded(AudioDeviceInfo[] ajoutes) {
            majCasque();
        }

        @Override
        public void onAudioDevicesRemoved(AudioDeviceInfo[] retires) {
            majCasque();
        }
    };

    private final ContentObserver adb;

    private final Runnable sondage = new Runnable() {
        @Override
        public void run() {
            if (!enMarche) return;
            majDistance();
            principal.postDelayed(this, SONDAGE);
        }
    };

    Etat(Context c, Handler principal, Ecouteur ecouteur) {
        this.ctx = c.getApplicationContext();
        this.principal = principal;
        this.ecouteur = ecouteur;
        this.audio = ctx.getSystemService(AudioManager.class);
        this.adb = new ContentObserver(principal) {
            @Override
            public void onChange(boolean soi) {
                majDistance();
            }
        };
    }

    void demarrer() {
        if (enMarche) return;
        enMarche = true;
        if (audio != null) audio.registerAudioDeviceCallback(appareils, principal);
        ContentResolver cr = ctx.getContentResolver();
        try {
            cr.registerContentObserver(Settings.Global.getUriFor(Settings.Global.ADB_ENABLED), false, adb);
            cr.registerContentObserver(Settings.Global.getUriFor("adb_wifi_enabled"), false, adb);
        } catch (RuntimeException ignore) {
            // Le sondage suffira.
        }
        majCasque();
        principal.post(sondage);
    }

    void arreter() {
        if (!enMarche) return;
        enMarche = false;
        if (audio != null) audio.unregisterAudioDeviceCallback(appareils);
        ctx.getContentResolver().unregisterContentObserver(adb);
        principal.removeCallbacks(sondage);
    }

    private void majCasque() {
        boolean vu = false;
        if (audio != null) {
            for (AudioDeviceInfo d : audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
                int t = d.getType();
                if (t == AudioDeviceInfo.TYPE_WIRED_HEADPHONES || t == AudioDeviceInfo.TYPE_WIRED_HEADSET
                        || t == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || t == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
                        || t == AudioDeviceInfo.TYPE_USB_HEADSET || t == TYPE_BLE_HEADSET) {
                    vu = true;
                    break;
                }
            }
        }
        if (vu != casque) {
            casque = vu;
            ecouteur.etat(casque, distance);
        }
    }

    private void majDistance() {
        // Les propriétés système se lisent hors du fil de l'écran (getprop en secours).
        new Thread(() -> {
            boolean ouvert = lire();
            principal.post(() -> {
                if (enMarche && ouvert != distance) {
                    distance = ouvert;
                    ecouteur.etat(casque, distance);
                }
            });
        }, "etat-adb").start();
    }

    private boolean lire() {
        return lireAdb(ctx).parLeReseau();
    }

    /** Ce que montre la popup Accès à distance. À lire hors du fil de l'écran (getprop en secours). */
    static final class Adb {
        /** Le débogage (ADB) est allumé dans les options pour les développeurs. */
        final boolean allume;
        /** Débogage sans fil (Android 11) : port qui change, appairage. */
        final boolean sansFil;
        /** Le port réseau (adb tcpip), -1 sinon. */
        final int port;

        Adb(boolean allume, boolean sansFil, int port) {
            this.allume = allume;
            this.sansFil = sansFil;
            this.port = port;
        }

        boolean parLeReseau() {
            return allume && (sansFil || port > 0);
        }
    }

    static Adb lireAdb(Context c) {
        ContentResolver cr = c.getContentResolver();
        boolean allume = Settings.Global.getInt(cr, Settings.Global.ADB_ENABLED, 0) == 1;
        if (!allume) return new Adb(false, false, -1);
        boolean sansFil = Settings.Global.getInt(cr, "adb_wifi_enabled", 0) == 1;
        int p = port(propriete("service.adb.tcp.port"));
        if (p <= 0) p = port(propriete("persist.adb.tcp.port"));
        return new Adb(true, sansFil, p);
    }

    private static int port(String s) {
        try {
            int p = Integer.parseInt(s.trim());
            return p > 0 && p < 65536 ? p : -1;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /** android.os.SystemProperties est caché mais lisible ; sinon on demande à getprop. */
    private static String propriete(String nom) {
        try {
            Object v = Class.forName("android.os.SystemProperties").getMethod("get", String.class).invoke(null, nom);
            if (v != null && !v.toString().isEmpty()) return v.toString();
        } catch (ReflectiveOperationException | RuntimeException ignore) {
            // On essaie getprop.
        }
        Process p = null;
        try {
            p = new ProcessBuilder("/system/bin/getprop", nom).redirectErrorStream(true).start();
            try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
                String l = r.readLine();
                return l == null ? "" : l;
            }
        } catch (Exception e) {
            return "";
        } finally {
            if (p != null) p.destroy();
        }
    }
}
