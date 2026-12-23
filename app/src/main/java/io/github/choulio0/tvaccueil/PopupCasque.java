package io.github.choulio0.tvaccueil;

import android.bluetooth.BluetoothA2dp;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothClass;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.media.AudioDeviceCallback;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Popup Casque : par où sort le son (avec la batterie du casque quand il la donne), les casques et enceintes
 * Bluetooth déjà jumelés, et deux boutons : « Connecter un appareil » (ouvre Headphones) et
 * « Bluetooth et télécommandes » (les réglages Bluetooth de la TV).
 * OK sur un appareil le connecte (ou le déconnecte) par le profil audio, comme l'appli Bluetooth Connect de
 * l'ancien lanceur. Ce n'est pas une fonction publique d'Android : si la TV refuse, on ouvre ses réglages Bluetooth.
 */
final class PopupCasque extends PopupListe {
    interface Actions {
        void connecterUnAppareil();

        void reglagesBluetooth();
    }

    /** AudioDeviceInfo.TYPE_BLE_HEADSET et TYPE_HDMI_EARC (Android 12), écrits en dur. */
    private static final int TYPE_BLE_HEADSET = 26, TYPE_HDMI_EARC = 29;
    /** BluetoothDevice.ACTION_BATTERY_LEVEL_CHANGED (caché). */
    private static final String BATTERIE_CHANGEE = "android.bluetooth.device.action.BATTERY_LEVEL_CHANGED";
    private static final long ATTENTE = 15_000L;

    private final Handler principal = new Handler(Looper.getMainLooper());
    private final AudioManager audio;
    private final BluetoothAdapter adaptateur;
    private BluetoothA2dp a2dp;
    private boolean ecoute;
    private Actions actions;
    /** Adresse → « Connexion… » ou « Déconnexion… » pendant qu'Android s'en occupe. */
    private final Map<String, String> enCours = new HashMap<>();

    private final BroadcastReceiver changements = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            if (BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED.equals(i.getAction())) {
                int etat = i.getIntExtra(BluetoothProfile.EXTRA_STATE, -1);
                BluetoothDevice d = i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
                if (d != null && (etat == BluetoothProfile.STATE_CONNECTED || etat == BluetoothProfile.STATE_DISCONNECTED)) {
                    enCours.remove(d.getAddress());
                }
            }
            if (ecoute) majContenu();
        }
    };

    private final AudioDeviceCallback sorties = new AudioDeviceCallback() {
        @Override
        public void onAudioDevicesAdded(AudioDeviceInfo[] ajoutes) {
            if (ecoute) majContenu();
        }

        @Override
        public void onAudioDevicesRemoved(AudioDeviceInfo[] retires) {
            if (ecoute) majContenu();
        }
    };

    private final BluetoothProfile.ServiceListener profil = new BluetoothProfile.ServiceListener() {
        @Override
        public void onServiceConnected(int p, BluetoothProfile proxy) {
            if (!ecoute) {
                fermerProfil(proxy);
                return;
            }
            a2dp = (BluetoothA2dp) proxy;
            majContenu();
        }

        @Override
        public void onServiceDisconnected(int p) {
            a2dp = null;
        }
    };

    PopupCasque(Context c, Typeface normal, Typeface semiGras) {
        super(c, normal, semiGras);
        largeurPanneau = 760;
        Context app = c.getApplicationContext();
        audio = app.getSystemService(AudioManager.class);
        BluetoothManager bm = app.getSystemService(BluetoothManager.class);
        adaptateur = bm == null ? null : bm.getAdapter();
    }

    void setActions(Actions a) {
        actions = a;
    }

    // ---------------------------------------------------------------- écoute pendant que la popup est ouverte

    @Override
    protected void preparer() {
        ecoute = true;
        enCours.clear();
        Context app = getContext().getApplicationContext();
        IntentFilter f = new IntentFilter();
        f.addAction(BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED);
        f.addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED);
        f.addAction(BluetoothAdapter.ACTION_STATE_CHANGED);
        f.addAction(BATTERIE_CHANGEE);
        try {
            app.registerReceiver(changements, f);
        } catch (RuntimeException ignore) {
            // On lira seulement à l'ouverture.
        }
        if (audio != null) audio.registerAudioDeviceCallback(sorties, principal);
        if (adaptateur != null && permis()) {
            try {
                adaptateur.getProfileProxy(app, profil, BluetoothProfile.A2DP);
            } catch (RuntimeException ignore) {
                // Pas de profil audio : la liste reste lisible.
            }
        }
    }

    @Override
    protected void liberer() {
        ecoute = false;
        principal.removeCallbacksAndMessages(null);
        enCours.clear();
        try {
            getContext().getApplicationContext().unregisterReceiver(changements);
        } catch (RuntimeException ignore) {
            // Pas inscrit.
        }
        if (audio != null) audio.unregisterAudioDeviceCallback(sorties);
        if (a2dp != null) fermerProfil(a2dp);
        a2dp = null;
    }

    private void fermerProfil(BluetoothProfile p) {
        try {
            if (adaptateur != null) adaptateur.closeProfileProxy(BluetoothProfile.A2DP, p);
        } catch (RuntimeException ignore) {
            // Déjà fermé.
        }
    }

    /** Android 12 et plus : la permission « Appareils à proximité » (donnée par tvac). Android 11 : à l'installation. */
    private boolean permis() {
        return Build.VERSION.SDK_INT < 31 || getContext().checkSelfPermission("android.permission.BLUETOOTH_CONNECT")
                == PackageManager.PERMISSION_GRANTED;
    }

    // ---------------------------------------------------------------- contenu

    @Override
    protected void remplir() {
        surTitre = "Le son sort par";
        Set<String> connectes = new HashSet<>();
        List<BluetoothDevice> jumeles = new ArrayList<>();
        boolean bluetoothOk = adaptateur != null && permis();
        try {
            if (bluetoothOk && adaptateur.isEnabled()) {
                if (a2dp != null) for (BluetoothDevice d : a2dp.getConnectedDevices()) connectes.add(d.getAddress());
                for (BluetoothDevice d : adaptateur.getBondedDevices()) {
                    if (estAudio(d) || connectes.contains(d.getAddress())) jumeles.add(d);
                }
            }
        } catch (RuntimeException ignore) {
            // Refusé : la liste reste vide.
        }
        jumeles.sort((a, b) -> {
            boolean ca = connectes.contains(a.getAddress()), cb = connectes.contains(b.getAddress());
            if (ca != cb) return ca ? -1 : 1;
            return nom(a).compareToIgnoreCase(nom(b));
        });

        titre = sortie();
        for (BluetoothDevice d : jumeles) {
            if (!connectes.contains(d.getAddress())) continue;
            int b = batterie(d);
            if (b >= 0) sousTitre = nom(d) + " · batterie " + b + " %";
            break;
        }

        titreListe = "Casques et enceintes Bluetooth";
        if (adaptateur == null) {
            vide = "Pas de Bluetooth sur cette TV";
        } else if (!permis()) {
            vide = "Autorisation Bluetooth manquante : relance tvac";
        } else if (!adaptateur.isEnabled()) {
            vide = "Le Bluetooth est coupé";
        } else if (jumeles.isEmpty()) {
            vide = "Aucun casque jumelé pour l'instant";
        }
        for (BluetoothDevice d : jumeles) {
            boolean co = connectes.contains(d.getAddress());
            String attente = enCours.get(d.getAddress());
            String detail;
            if (attente != null) {
                detail = attente;
            } else if (co) {
                int b = batterie(d);
                detail = b >= 0 ? "Connecté · batterie " + b + " %" : "Connecté";
            } else {
                detail = "Pas connecté";
            }
            String valeur = attente != null ? "" : co ? "Déconnecter" : "Connecter";
            lignes.add(new Ligne(nom(d), detail, valeur, false, () -> basculer(d, co)));
        }

        ajouterBouton("Connecter un appareil", () -> {
            if (actions != null) actions.connecterUnAppareil();
        });
        ajouterBouton("Bluetooth et télécommandes", () -> {
            if (actions != null) actions.reglagesBluetooth();
        });
    }

    /** Par où sort le son maintenant : casque Bluetooth, casque filaire, barre de son, ou la TV. */
    private String sortie() {
        if (audio == null) return "Haut-parleurs de la TV";
        String filaire = null, arc = null;
        for (AudioDeviceInfo d : audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
            int t = d.getType();
            if (t == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || t == TYPE_BLE_HEADSET) {
                CharSequence n = d.getProductName();
                return n == null || n.length() == 0 ? "Casque Bluetooth" : n.toString();
            }
            if (t == AudioDeviceInfo.TYPE_WIRED_HEADPHONES || t == AudioDeviceInfo.TYPE_WIRED_HEADSET
                    || t == AudioDeviceInfo.TYPE_USB_HEADSET) {
                filaire = "Casque filaire";
            }
            if (t == AudioDeviceInfo.TYPE_HDMI_ARC || t == TYPE_HDMI_EARC) arc = "Barre de son (HDMI ARC)";
        }
        if (filaire != null) return filaire;
        if (arc != null) return arc;
        return "Haut-parleurs de la TV";
    }

    private static boolean estAudio(BluetoothDevice d) {
        BluetoothClass c = d.getBluetoothClass();
        return c == null || c.getMajorDeviceClass() == BluetoothClass.Device.Major.AUDIO_VIDEO;
    }

    private static String nom(BluetoothDevice d) {
        try {
            String n = d.getName();
            return n == null || n.trim().isEmpty() ? d.getAddress() : n.trim();
        } catch (RuntimeException e) {
            return "Appareil Bluetooth";
        }
    }

    /** Pas une fonction publique : beaucoup de TV la donnent, sinon -1 (on n'affiche rien). */
    private static int batterie(BluetoothDevice d) {
        try {
            Object v = BluetoothDevice.class.getMethod("getBatteryLevel").invoke(d);
            return v instanceof Integer && (Integer) v >= 0 && (Integer) v <= 100 ? (Integer) v : -1;
        } catch (ReflectiveOperationException | RuntimeException e) {
            return -1;
        }
    }

    // ---------------------------------------------------------------- connecter / déconnecter

    private void basculer(BluetoothDevice d, boolean connecte) {
        String adresse = d.getAddress();
        if (enCours.containsKey(adresse)) return;
        boolean accepte = false;
        if (a2dp != null) {
            try {
                Object r = BluetoothA2dp.class.getMethod(connecte ? "disconnect" : "connect", BluetoothDevice.class)
                        .invoke(a2dp, d);
                accepte = Boolean.TRUE.equals(r);
            } catch (ReflectiveOperationException | RuntimeException refuse) {
                accepte = false;
            }
        }
        if (!accepte) {
            // La TV refuse : ses réglages Bluetooth le font.
            if (actions != null) actions.reglagesBluetooth();
            return;
        }
        enCours.put(adresse, connecte ? "Déconnexion…" : "Connexion…");
        majContenu();
        principal.postDelayed(() -> {
            if (enCours.remove(adresse) != null && ecoute) majContenu();
        }, ATTENTE);
    }
}
