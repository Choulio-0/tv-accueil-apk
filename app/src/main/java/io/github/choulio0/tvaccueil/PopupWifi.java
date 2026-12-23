package io.github.choulio0.tvaccueil;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Typeface;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;

/**
 * Popup Wi-Fi : nom du réseau et barres de signal, puis l'adresse IP de la TV, la bande, la vitesse et l'accès
 * à Internet. Boutons « Changer de réseau » et « Réglages Wi-Fi ».
 */
final class PopupWifi extends PopupListe {
    interface Actions {
        void changerDeReseau();

        void reglagesWifi();
    }

    private Actions actions;
    private boolean connecte;
    private int barres;

    PopupWifi(Context c, Typeface normal, Typeface semiGras) {
        super(c, normal, semiGras);
        largeurPanneau = 720;
        colonnesInfos = 2;
    }

    void setActions(Actions a) {
        actions = a;
    }

    void setEtat(boolean connecte, int barres) {
        this.connecte = connecte;
        this.barres = barres;
        if (estOuverte()) majContenu();
    }

    @Override
    protected void remplir() {
        Context ctx = getContext().getApplicationContext();
        ConnectivityManager cm = ctx.getSystemService(ConnectivityManager.class);
        NetworkCapabilities caps = null;
        try {
            Network n = cm == null ? null : cm.getActiveNetwork();
            caps = n == null ? null : cm.getNetworkCapabilities(n);
        } catch (RuntimeException ignore) {
            // Rien à lire.
        }
        boolean parWifi = caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI);
        boolean parCable = caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET);
        WifiInfo info = null;
        if (parWifi) {
            try {
                WifiManager wm = ctx.getSystemService(WifiManager.class);
                info = wm == null ? null : wm.getConnectionInfo();
            } catch (RuntimeException ignore) {
                // Rien à lire.
            }
        }

        surTitre = "Wi-Fi";
        if (!connecte || caps == null) {
            titre = "Non connecté";
            sousTitre = "Le Wi-Fi est coupé ou sans réseau";
        } else if (parCable && !parWifi) {
            titre = "Connecté par câble";
        } else {
            String nom = nomDuReseau(info);
            titre = nom.isEmpty() ? "Connecté" : nom;
            String signal = new String[]{"Signal faible", "Signal moyen", "Bon signal", "Excellent signal"}
                    [Math.max(0, Math.min(3, barres))];
            int rssi = info == null ? 0 : info.getRssi();
            sousTitre = rssi < 0 && rssi > -127 ? signal + " · " + rssi + " dBm" : signal;
        }

        if (connecte && caps != null) {
            String ip = Reseau.adresseIp(ctx);
            infos.add(new Info("Adresse IP de la TV", ip.isEmpty() ? "Inconnue" : ip));
            boolean internet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);
            infos.add(new Info("Internet", internet ? "OK" : "Pas d'accès"));
            if (info != null) {
                int mhz = info.getFrequency();
                if (mhz > 0) infos.add(new Info("Bande", mhz < 3000 ? "2,4 GHz" : mhz < 5925 ? "5 GHz" : "6 GHz"));
                int vitesse = info.getLinkSpeed();
                if (vitesse > 0) infos.add(new Info("Vitesse", vitesse + " Mbit/s"));
            }
        }

        ajouterBouton("Changer de réseau", () -> {
            if (actions != null) actions.changerDeReseau();
        });
        ajouterBouton("Réglages Wi-Fi", () -> {
            if (actions != null) actions.reglagesWifi();
        });
    }

    /** Le nom du réseau (Android ne le donne qu'avec la permission de localisation, accordée par adb). */
    private static String nomDuReseau(WifiInfo info) {
        try {
            String s = info == null ? null : info.getSSID();
            if (s == null || s.isEmpty() || s.contains("unknown ssid")) return "";
            if (s.length() >= 2 && s.startsWith("\"") && s.endsWith("\"")) s = s.substring(1, s.length() - 1);
            return s;
        } catch (RuntimeException e) {
            return "";
        }
    }

    @Override
    protected float reserveTitre() {
        return 52;
    }

    @Override
    protected void dessinerPictoTitre(Canvas c, float x, float y, float cote) {
        Pictos.wifi(c, x, y, cote, connecte, barres, 255);
    }
}
