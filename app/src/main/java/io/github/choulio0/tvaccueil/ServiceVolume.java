package io.github.choulio0.tvaccueil;

import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import android.graphics.PixelFormat;
import android.os.Bundle;
import android.graphics.Typeface;
import android.util.Log;
import android.view.Gravity;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

/**
 * La barre de volume partout (même dans Netflix ou YouTube). C'est un service d'accessibilité : le seul moyen
 * pour une appli de dessiner par-dessus la barre de la TV, sans permission en plus. Il ne prend aucune touche
 * (sauf la touche Accueil de la Mi TV Stick, voir onKeyEvent) : la TV règle le son comme avant, on montre juste
 * notre barre quand le son change.
 * Il sert aussi à l'appli Télécommande : il garde l'accueil en vie (serveur sur le Wi-Fi), lui donne le droit
 * d'ouvrir une appli alors qu'il n'est pas à l'écran, montre les bulles de message, et remplit la case de texte
 * qui a le focus (clavier de l'appli). Il ne lit rien d'autre, sauf le nom de l'appli affichée quand l'appli
 * Télécommande le demande (pour son en-tête).
 * Activé une fois par adb (tvac).
 */
public final class ServiceVolume extends AccessibilityService {
    /** Le service en marche (même processus que l'accueil), ou null. */
    static volatile ServiceVolume instance;

    private Volume volume;
    private VueVolume vue;
    private WindowManager fenetres;
    private boolean ajoutee;
    private final android.os.Handler principal = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable finApercu = () -> apercu(false);

    static boolean actif() {
        return instance != null;
    }

    /**
     * Le contexte à utiliser pour ouvrir une appli depuis le serveur : le service, s'il tourne (Android laisse
     * une appli dont un service d'accessibilité est actif ouvrir des écrans même quand elle n'est pas affichée).
     */
    static Context pourLancer(Context secours) {
        ServiceVolume s = instance;
        return s != null ? s : secours.getApplicationContext();
    }

    /** Remplit la case de texte qui a le focus sur la TV. Faux s'il n'y a pas de case normale ouverte. */
    boolean remplir(String texte) {
        AccessibilityNodeInfo n;
        try {
            n = findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
        } catch (RuntimeException e) {
            return false;
        }
        if (n == null) return false;
        try {
            if (!n.isEditable()) return false;
            Bundle a = new Bundle();
            a.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, texte);
            if (!n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, a)) return false;
            Bundle sel = new Bundle();
            sel.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, texte.length());
            sel.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, texte.length());
            n.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, sel);
            // Certaines applis (Spotify…) acceptent l'action mais ne changent rien : on vérifie.
            if (texte.isEmpty() || !n.refresh()) return true;
            CharSequence lu = n.getText();
            return lu != null && texte.contentEquals(lu);
        } catch (RuntimeException e) {
            return false;
        } finally {
            n.recycle();
        }
    }

    /**
     * Le paquet de l'appli affichée sur la TV (Netflix, l'accueil…), ou null. Lu seulement quand l'appli
     * Télécommande demande l'état de la TV.
     */
    String appliAffichee() {
        AccessibilityNodeInfo n;
        try {
            n = getRootInActiveWindow();
        } catch (RuntimeException e) {
            return null;
        }
        if (n == null) return null;
        try {
            CharSequence p = n.getPackageName();
            return p == null ? null : p.toString();
        } finally {
            n.recycle();
        }
    }

    // ---------- Redémarrer la TV (demandé par l'appli Télécommande) ----------

    /** Les mots du bouton « Redémarrer » dans le menu Marche/Arrêt de la TV (français ou anglais). */
    private static final String[] MOTS_REDEMARRER = {"Redémarrer", "Redémarrage", "Relancer", "Restart", "Reboot"};
    /** Une confirmation qui suivrait (« Redémarrer ? » → OK). */
    private static final String[] MOTS_CONFIRMER = {"Redémarrer", "Restart", "Reboot", "OK", "Oui", "Confirmer"};

    /**
     * Ouvre le menu Marche/Arrêt de la TV (comme un appui long sur le bouton rouge) et cherche « Redémarrer »
     * dedans pendant 3 s. À appeler hors du fil principal (attend). Réponse : "ok" (bouton trouvé, il sera
     * appuyé dans un instant, le temps de répondre à l'appli), "menu" (menu ouvert, bouton pas trouvé : on le
     * choisit avec la croix) ou "rien" (la TV n'a pas ouvert son menu).
     */
    String redemarrer() {
        java.util.concurrent.atomic.AtomicBoolean ouvert = new java.util.concurrent.atomic.AtomicBoolean();
        java.util.concurrent.CountDownLatch fait = new java.util.concurrent.CountDownLatch(1);
        principal.post(() -> {
            try {
                // Pour voir aussi les fenêtres du système (le menu Marche/Arrêt n'est pas toujours la fenêtre active).
                android.accessibilityservice.AccessibilityServiceInfo info = getServiceInfo();
                if (info != null && (info.flags
                        & android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS) == 0) {
                    info.flags |= android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;
                    setServiceInfo(info);
                }
            } catch (RuntimeException ignore) {
                // Tant pis : on cherchera dans la fenêtre active.
            }
            ouvert.set(performGlobalAction(GLOBAL_ACTION_POWER_DIALOG));
            fait.countDown();
        });
        try {
            fait.await(2, java.util.concurrent.TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            return "rien";
        }
        if (!ouvert.get()) return "rien";
        long fin = System.currentTimeMillis() + 3000;
        while (System.currentTimeMillis() < fin) {
            dormir(250);
            AccessibilityNodeInfo bouton = chercher(MOTS_REDEMARRER, null);
            if (bouton == null) continue;
            Log.i(Volume.JOURNAL, "redémarrer : bouton trouvé (" + bouton.getText() + ")");
            Thread t = new Thread(() -> {
                dormir(400);
                if (!cliquer(bouton)) return;
                // Une confirmation éventuelle : un bouton dans une nouvelle fenêtre.
                long fin2 = System.currentTimeMillis() + 3000;
                while (System.currentTimeMillis() < fin2) {
                    dormir(300);
                    AccessibilityNodeInfo ok = chercher(MOTS_CONFIRMER, "Button");
                    if (ok != null) {
                        Log.i(Volume.JOURNAL, "redémarrer : confirmation (" + ok.getText() + ")");
                        cliquer(ok);
                        return;
                    }
                }
            }, "redemarrer");
            t.setDaemon(true);
            t.start();
            return "ok";
        }
        Log.w(Volume.JOURNAL, "redémarrer : bouton pas trouvé dans le menu");
        return "menu";
    }

    private static void dormir(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException ignore) {
            Thread.currentThread().interrupt();
        }
    }

    /** Un élément visible dont le texte commence par l'un des mots (classe qui contient « genre », si donné). */
    private AccessibilityNodeInfo chercher(String[] mots, String genre) {
        java.util.List<AccessibilityNodeInfo> racines = new java.util.ArrayList<>();
        try {
            for (android.view.accessibility.AccessibilityWindowInfo w : getWindows()) {
                AccessibilityNodeInfo r = w.getRoot();
                if (r != null) racines.add(r);
            }
            if (racines.isEmpty()) {
                AccessibilityNodeInfo r = getRootInActiveWindow();
                if (r != null) racines.add(r);
            }
        } catch (RuntimeException e) {
            return null;
        }
        for (AccessibilityNodeInfo r : racines) {
            // Jamais dans notre propre accueil.
            if (r.getPackageName() != null && getPackageName().contentEquals(r.getPackageName())) continue;
            for (String m : mots) {
                java.util.List<AccessibilityNodeInfo> l;
                try {
                    l = r.findAccessibilityNodeInfosByText(m);
                } catch (RuntimeException e) {
                    continue;
                }
                for (AccessibilityNodeInfo n : l) {
                    CharSequence t = n.getText() != null ? n.getText() : n.getContentDescription();
                    if (t == null || !n.isVisibleToUser()) continue;
                    String s = t.toString().trim().toLowerCase(java.util.Locale.ROOT);
                    if (!s.startsWith(m.toLowerCase(java.util.Locale.ROOT)) || s.length() > m.length() + 12) continue;
                    if (genre != null && (n.getClassName() == null || !n.getClassName().toString().contains(genre))) {
                        continue;
                    }
                    return n;
                }
            }
        }
        return null;
    }

    /** Appuie sur l'élément, ou sur le premier parent qui se laisse appuyer. */
    private static boolean cliquer(AccessibilityNodeInfo n) {
        AccessibilityNodeInfo x = n;
        for (int i = 0; i < 5 && x != null; i++) {
            try {
                if (x.isClickable() && x.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true;
                x = x.getParent();
            } catch (RuntimeException e) {
                return false;
            }
        }
        return false;
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        fenetres = getSystemService(WindowManager.class);
        Echelle.initialiser(this);
        Typeface semiGras;
        try {
            semiGras = getResources().getFont(R.font.inter_semibold);
        } catch (RuntimeException e) {
            semiGras = Typeface.DEFAULT_BOLD;
        }
        vue = new VueVolume(this, semiGras);
        vue.setCachee(this::retirer);
        appliquerReglages();
        volume = new Volume(this, (pourcent, muet) -> {
            vue.animationsReduites = Reglages.animationsReduites(this);
            ajouter();
            vue.montrer(pourcent, muet);
        });
        volume.ecouter(this);
        instance = this;
        Serveur.demarrer(this);
        // Seulement sur cette clé : lire les touches peut gêner le maintien (volume) sur les autres TV.
        if ("MiTV-AESP0".equals(android.os.Build.MODEL)) {
            android.accessibilityservice.AccessibilityServiceInfo info = getServiceInfo();
            if (info != null) {
                info.flags |= android.accessibilityservice.AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS;
                setServiceInfo(info);
            }
        }
        // Sortie de veille : l'accueil montrera « Qui regarde ? » (même s'il n'existait plus à ce moment-là).
        try {
            registerReceiver(rallume, new android.content.IntentFilter(android.content.Intent.ACTION_SCREEN_ON));
        } catch (RuntimeException ignore) {
            // Tant pis : l'accueil écoute aussi.
        }
        Log.i(Volume.JOURNAL, "service du volume connecté");
    }

    /** Relit la taille et la place réglées, et déplace la barre si elle est affichée. */
    void appliquerReglages() {
        int[] v = Reglages.volume(this);
        vue.setTaille(v[0], v[1]);
        if (ajoutee) {
            try {
                fenetres.updateViewLayout(vue, parametres());
            } catch (RuntimeException ignore) {
                // Retirée entre-temps.
            }
        }
    }

    /** Pendant le réglage : notre barre reste affichée, et on redemande celle de la TV pour se caler dessus. */
    void apercu(boolean oui) {
        vue.setFige(oui);
        if (oui) {
            volume.montrerBarreTv();
            volume.montrer();
        }
    }

    /**
     * Réglage depuis l'appli Télécommande (n'importe quel fil) : la barre prend sa nouvelle place et sa nouvelle
     * taille, reste affichée (durée réglée) avec celle de la TV pour comparer.
     */
    void apercuDepuisAppli() {
        principal.post(() -> {
            if (vue == null) return;
            appliquerReglages();
            apercu(true);
            principal.removeCallbacks(finApercu);
            // setFige(false) cache ensuite la barre après min(1,5 s, durée) : en tout, la durée réglée.
            principal.postDelayed(finApercu, Math.max(0, Reglages.dureeVolume(this) - 1500));
        });
    }

    /** La durée d'affichage vient de changer : la barre s'affiche normalement et part après cette durée. */
    void apercuDuree() {
        principal.post(() -> {
            if (vue == null) return;
            appliquerReglages();
            principal.removeCallbacks(finApercu);
            vue.setFige(false);
            volume.montrer();
        });
    }

    private WindowManager.LayoutParams parametres() {
        int[] v = Reglages.volume(this);
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(vue.largeurFenetre(), vue.hauteurFenetre(),
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.END | Gravity.CENTER_VERTICAL;
        lp.x = Echelle.ipx(v[2] - VueVolume.MARGE);
        lp.y = Echelle.ipx(v[3]);
        lp.setTitle("Volume");
        return lp;
    }

    private void ajouter() {
        if (ajoutee) return;
        try {
            fenetres.addView(vue, parametres());
            ajoutee = true;
        } catch (RuntimeException e) {
            ajoutee = false;
            Log.w(Volume.JOURNAL, "fenêtre de la barre de volume refusée", e);
        }
    }

    /** La fenêtre n'existe que pendant que la barre est visible. */
    private void retirer() {
        if (!ajoutee) return;
        ajoutee = false;
        try {
            fenetres.removeView(vue);
        } catch (RuntimeException ignore) {
            // Déjà retirée.
        }
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        // Aucun événement demandé.
    }

    @Override
    public void onInterrupt() {
    }

    /**
     * Mi TV Stick : le bouton Accueil envoie « toutes les applis » (284), qu'Android 9 ne donne qu'à l'ancien
     * accueil. On ouvre le nôtre à la place ; toutes les autres touches passent.
     */
    @Override
    protected boolean onKeyEvent(android.view.KeyEvent e) {
        if (e.getKeyCode() != android.view.KeyEvent.KEYCODE_ALL_APPS) return false;
        if (e.getAction() == android.view.KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) {
            Log.i(Volume.JOURNAL, "touche Accueil (toutes les applis)");
            startActivity(new android.content.Intent(this, MainActivity.class)
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
        }
        return true;
    }

    private final android.content.BroadcastReceiver rallume = new android.content.BroadcastReceiver() {
        @Override
        public void onReceive(Context c, android.content.Intent i) {
            Profils.ecranRallume();
        }
    };

    @Override
    public void onDestroy() {
        instance = null;
        principal.removeCallbacks(finApercu);
        try {
            unregisterReceiver(rallume);
        } catch (RuntimeException ignore) {
            // Pas inscrit.
        }
        Log.i(Volume.JOURNAL, "service du volume arrêté");
        if (volume != null) volume.plusEcouter();
        retirer();
        super.onDestroy();
    }
}
