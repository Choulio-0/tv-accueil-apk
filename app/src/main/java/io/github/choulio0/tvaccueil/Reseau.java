package io.github.choulio0.tvaccueil;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Handler;

import java.net.Inet4Address;

/** Suit le réseau pour l'icône Wi-Fi (sans permission de localisation : on lit seulement la force du signal). */
final class Reseau {
    interface Ecouteur {
        void reseau(boolean connecte, int barres);
    }

    private final ConnectivityManager cm;
    private final WifiManager wm;
    private final Handler principal;
    private final Ecouteur ecouteur;
    private boolean inscrit;

    private final ConnectivityManager.NetworkCallback rappel = new ConnectivityManager.NetworkCallback() {
        @Override
        public void onCapabilitiesChanged(Network n, NetworkCapabilities caps) {
            publier(caps);
        }

        @Override
        public void onLost(Network n) {
            publier(null);
        }
    };

    Reseau(Context c, Handler principal, Ecouteur ecouteur) {
        Context app = c.getApplicationContext();
        cm = app.getSystemService(ConnectivityManager.class);
        wm = app.getSystemService(WifiManager.class);
        this.principal = principal;
        this.ecouteur = ecouteur;
    }

    void demarrer() {
        if (inscrit || cm == null) return;
        try {
            cm.registerDefaultNetworkCallback(rappel, principal);
            inscrit = true;
        } catch (RuntimeException e) {
            inscrit = false;
        }
        Network actif = cm.getActiveNetwork();
        publier(actif == null ? null : cm.getNetworkCapabilities(actif));
    }

    void arreter() {
        if (!inscrit) return;
        try {
            cm.unregisterNetworkCallback(rappel);
        } catch (RuntimeException ignore) {
            // Déjà désinscrit.
        }
        inscrit = false;
    }

    private void publier(NetworkCapabilities caps) {
        if (caps == null) {
            ecouteur.reseau(false, 0);
            return;
        }
        if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
            int rssi = Build.VERSION.SDK_INT >= 29 ? caps.getSignalStrength()
                    : NetworkCapabilities.SIGNAL_STRENGTH_UNSPECIFIED;
            if (rssi == NetworkCapabilities.SIGNAL_STRENGTH_UNSPECIFIED && wm != null) {
                WifiInfo info = wm.getConnectionInfo();
                rssi = info == null ? -100 : info.getRssi();
            }
            ecouteur.reseau(true, barres(rssi));
        } else {
            // Câble ou autre : connecté, signal plein.
            ecouteur.reseau(true, 3);
        }
    }

    /** L'adresse IPv4 de la TV sur le réseau actif (« » si aucune). */
    static String adresseIp(Context c) {
        try {
            ConnectivityManager cm = c.getApplicationContext().getSystemService(ConnectivityManager.class);
            Network n = cm == null ? null : cm.getActiveNetwork();
            LinkProperties lp = n == null ? null : cm.getLinkProperties(n);
            if (lp == null) return "";
            for (LinkAddress a : lp.getLinkAddresses()) {
                if (a.getAddress() instanceof Inet4Address && !a.getAddress().isLoopbackAddress()) {
                    return a.getAddress().getHostAddress();
                }
            }
        } catch (RuntimeException ignore) {
            // Rien à lire.
        }
        return "";
    }

    /** -55 dBm ou mieux : 3 barres ; -67 : 2 ; -78 : 1 ; en dessous : 0. */
    static int barres(int rssi) {
        if (rssi >= -55) return 3;
        if (rssi >= -67) return 2;
        if (rssi >= -78) return 1;
        return 0;
    }
}
