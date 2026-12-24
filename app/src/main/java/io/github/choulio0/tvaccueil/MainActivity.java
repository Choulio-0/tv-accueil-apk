package io.github.choulio0.tvaccueil;

import android.app.Activity;
import android.app.ActivityOptions;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.graphics.Rect;
import android.net.Uri;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** L'écran d'accueil. Tout est construit ici en code (pas de fichiers de mise en page) pour rester léger. */
public final class MainActivity extends Activity {
    private static final float MARGE_COTE = 96, MARGE_HAUT = 54;
    private static final String PAQUET_DISTANCE = "io.github.maxhayim.remoteaccess";
    private static final String PAQUET_CASQUE = "io.github.maxhayim.headphones";
    private static final String PAQUET_STORE = "com.android.vending";
    /** Rester appuyé sur OK plus longtemps que ça ouvre le menu de l'appli. */
    private static final long APPUI_LONG = 550;
    /**
     * Écran de veille de secours : si la TV n'a pas lancé le sien (délai réglé dans l'appli, 5 min au départ),
     * l'accueil ouvre le même 20 s après, tant qu'on est sur l'accueil.
     */
    private static final long VEILLE_SECOURS_MARGE = 20_000L;

    private final Handler principal = new Handler(Looper.getMainLooper());

    private Typeface normal, semiGras;
    private TextView salut, date, temperature;
    private TexteOmbre heure;
    private View trait;
    private VueIcone iconeMeteo;
    private VueHaut haut;
    private VueDock dock;
    // FETES {
    /** La neige, le traîneau, les feux d'artifice : seulement pendant les fêtes. */
    private VueFete decor;
    /** Le même, devant « Toutes les applis » (un seul des deux tourne à la fois). */
    private VueFete decorApplis;
    // FETES }
    private VueBibliotheque bibliotheque;
    private PopupWifi popupWifi;
    private PopupMeteo popupMeteo;
    private PopupFonds popupFonds;
    private PopupReglages popupReglages;
    private PopupTelephone popupTelephone;
    private PopupAppareils popupAppareils;
    private PopupSources popupSources;
    private PopupLiens popupLiens;
    private PopupParametres popupParametres;
    private PopupDistance popupDistance;
    private PopupCasque popupCasque;
    /** Toutes les popups (pour les animations réduites). */
    private final List<VuePopup> popups = new ArrayList<>();
    private MenuAppli menu;
    private VuePopup popup;
    /** « Qui regarde ? » (profils). */
    private VueQui qui;
    private boolean okQui;
    /** Ce que l'accueil affiche du profil de la TV (pour savoir quoi relire quand il change). */
    private String profilAffiche, prenom, dockCharge;
    private int versionVue = -1;
    private boolean demarree;
    private LinearLayout colonne;
    private final Runnable ecouteProfil = this::profilChange;
    private Meteo meteo;
    /** Un réglage changé depuis l'appli ou la page web : animations, ville de la météo et délai de la veille relus. */
    private final Runnable ecouteReglages = () -> {
        if (isDestroyed()) return;
        appliquerAnimations();
        meteo.relire();
        if (demarree) relancerVeille();
    };
    private VueVolume vueVolume;
    private Volume volume;
    private AjustementVolume ajustement;
    private final Appli tuileReglages = Appli.reglagesDeLAccueil();

    /** OK enfoncé (appui court = ouvrir, appui long = menu). */
    private boolean okEnfonce, okLong;
    private final Runnable appuiLong = this::appuiLong;
    private final Runnable veilleSecours = () -> {
        if (hasWindowFocus() && !isFinishing()) ouvrirIntention(new Intent(this, ApercuVeille.class), null);
    };

    private Fond fond;
    /** « Qui regarde ? » : le profil en focus dont le fond est montré derrière (null = celui de la TV). */
    private String fondEnApercu;
    private final Runnable apercuFond = () -> {
        if (fond != null && qui != null && qui.estOuverte()) fond.apercu(fondEnApercu);
    };
    private Reseau reseau;
    private Etat etat;
    private Icones icones;

    private List<Appli> toutes = new ArrayList<>();
    private List<Appli> applisDock = new ArrayList<>();
    private int chargement;

    private final BroadcastReceiver horloge = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            majHeure();
        }
    };

    /** L'écran se rallume (sortie de veille) : « Qui regarde ? ». */
    private final BroadcastReceiver rallume = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            Profils.ecranRallume();
            if (demarree) principal.postDelayed(MainActivity.this::quiRegardeSiDemande, 300);
        }
    };

    private final BroadcastReceiver paquets = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            chargerApplis();
        }
    };

    @Override
    protected void onCreate(Bundle etatSauve) {
        super.onCreate(etatSauve);
        Rect ecran = PleinEcran.taille(this);
        Echelle.f = Math.max(ecran.width(), ecran.height()) / 1920f;

        normal = police(R.font.inter_regular, Typeface.DEFAULT);
        semiGras = police(R.font.inter_semibold, Typeface.DEFAULT_BOLD);
        icones = new Icones(this);
        Dessin.engrenage = getDrawable(R.drawable.picto_reglages);
        if (Dessin.engrenage != null) Dessin.engrenage = Dessin.engrenage.mutate();

        setContentView(construire());
        pleinEcran();

        fond = new Fond(this, findViewById(R.id.image_fond), findViewById(R.id.video_fond));
        meteo = new Meteo(this, principal, this::afficherMeteo);
        reseau = new Reseau(this, principal, (connecte, barres) -> {
            haut.setWifi(connecte, barres);
            popupWifi.setEtat(connecte, barres);
        });
        etat = new Etat(this, principal, (casque, distance) -> haut.setEtat(casque, distance));

        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_PACKAGE_ADDED);
        f.addAction(Intent.ACTION_PACKAGE_REMOVED);
        f.addAction(Intent.ACTION_PACKAGE_CHANGED);
        f.addAction(Intent.ACTION_PACKAGE_REPLACED);
        f.addDataScheme("package");
        registerReceiver(paquets, f);
        registerReceiver(rallume, new IntentFilter(Intent.ACTION_SCREEN_ON));

        // Le profil de la TV : prénom, fonds, dock. Relu quand l'appli Télécommande le change.
        Profils.ecouter(ecouteProfil);
        Reglages.ecouter(ecouteReglages);
        profilChange();

        // Le serveur pour l'appli Télécommande (il tourne aussi sans l'accueil, avec le service d'accessibilité).
        Serveur.demarrer(this);

        demandeDeLAppli(getIntent());

        // Nouveau démarrage de la TV : la vidéo d'intro, s'il y en a une, puis « Qui regarde ? » (sous l'intro).
        if (etatSauve == null && Intro.nouveauDemarrage(this)) {
            if (Profils.nombre(this) > 1 && Reglages.quiAlAllumage(this)) ouvrirQui();
            if (Reglages.introAuDemarrage(this) && Intro.fichier(this) != null) {
                ouvrirIntention(new Intent(this, Intro.class), null);
            }
        }
    }

    private Typeface police(int id, Typeface secours) {
        try {
            Typeface t = getResources().getFont(id);
            return t != null ? t : secours;
        } catch (RuntimeException e) {
            return secours;
        }
    }

    static void sansCoupe(ViewGroup g) {
        // Les ombres larges débordent des vues : on ne les coupe pas.
        g.setClipChildren(false);
        g.setClipToPadding(false);
    }

    private View construire() {
        FrameLayout racine = new FrameLayout(this);
        racine.setFocusable(false);
        // Fond uni sombre tant que le profil n'a pas de fond d'écran.
        racine.setBackgroundColor(0xFF141826);
        sansCoupe(racine);

        // Le fond d'écran (image ou GIF), et la surface vidéo derrière.
        SurfaceView video = new SurfaceView(this);
        video.setId(R.id.video_fond);
        video.setVisibility(View.GONE);
        racine.addView(video, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        ImageView image = new ImageView(this);
        image.setId(R.id.image_fond);
        racine.addView(image, new FrameLayout.LayoutParams(-1, -1));

        // FETES {
        decor = new VueFete(this, normal, semiGras);
        racine.addView(decor, new FrameLayout.LayoutParams(-1, -1));

        // FETES }
        // En haut à gauche : salutation, heure + météo, date.
        colonne = new LinearLayout(this);
        colonne.setOrientation(LinearLayout.VERTICAL);
        sansCoupe(colonne);
        salut = new TexteOmbre(this, normal, 28);
        salut.setAlpha(0.8f);
        colonne.addView(salut);

        LinearLayout ligne = new LinearLayout(this);
        ligne.setOrientation(LinearLayout.HORIZONTAL);
        ligne.setGravity(Gravity.CENTER_VERTICAL);
        sansCoupe(ligne);
        heure = new TexteOmbre(this, semiGras, 128);
        heure.coiffe = true; // FETES
        heure.setLetterSpacing(-0.03f);
        heure.setFontFeatureSettings("tnum");
        ligne.addView(heure);

        trait = new VueIcone.Trait(this);
        LinearLayout.LayoutParams lt = new LinearLayout.LayoutParams(Echelle.ipx(2), Echelle.ipx(88));
        lt.leftMargin = Echelle.ipx(40);
        lt.rightMargin = Echelle.ipx(36);
        ligne.addView(trait, lt);

        iconeMeteo = new VueIcone(this, Echelle.ipx(64));
        ligne.addView(iconeMeteo, new LinearLayout.LayoutParams(Echelle.ipx(64), Echelle.ipx(64)));

        temperature = new TexteOmbre(this, normal, 56);
        temperature.setFontFeatureSettings("tnum");
        LinearLayout.LayoutParams ltp = new LinearLayout.LayoutParams(-2, -2);
        ltp.leftMargin = Echelle.ipx(18);
        ligne.addView(temperature, ltp);
        afficherMeteo("", 0);

        LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(-2, -2);
        ll.topMargin = -Echelle.ipx(6);
        colonne.addView(ligne, ll);

        date = new TexteOmbre(this, normal, 32);
        LinearLayout.LayoutParams ld = new LinearLayout.LayoutParams(-2, -2);
        ld.topMargin = -Echelle.ipx(4);
        colonne.addView(date, ld);

        FrameLayout.LayoutParams lc = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START);
        lc.leftMargin = Echelle.ipx(MARGE_COTE);
        lc.topMargin = Echelle.ipx(MARGE_HAUT);
        // FETES {
        // Gardée en image pendant les fêtes (voir majHeure) : il faut y loger les ombres et le chapeau.
        int bordure = Echelle.ipx(40);
        colonne.setPadding(bordure, bordure, bordure, bordure);
        lc.leftMargin -= bordure;
        lc.topMargin -= bordure;
        // FETES }
        racine.addView(colonne, lc);

        // En haut à droite : icônes d'état, et la rangée cachée qui s'ouvre à leur place.
        haut = new VueHaut(this, normal);
        haut.setRetires(Reglages.boutonsRetires(this));
        racine.addView(haut, new FrameLayout.LayoutParams(-1, Echelle.ipx(260), Gravity.TOP));

        // Le dock, toujours visible.
        dock = new VueDock(this, semiGras);
        appliquerAffichage();
        dock.setEcouteur(new VueDock.Ecouteur() {
            @Override
            public void iconeManquante(Appli a) {
                icones.demander(a, MainActivity.this::redessiner);
            }

            @Override
            public void banniereManquante(Appli a, int largeur, int hauteur, float rayon) {
                icones.demanderBanniere(a, largeur, hauteur, rayon, MainActivity.this::redessiner);
            }
        });
        racine.addView(dock, new FrameLayout.LayoutParams(-1, Echelle.ipx(560), Gravity.BOTTOM));

        // La bibliothèque, par-dessus.
        bibliotheque = new VueBibliotheque(this, normal, semiGras);
        bibliotheque.setEcouteur(new VueBibliotheque.Ecouteur() {
            @Override
            public void iconeManquante(Appli a) {
                icones.demander(a, MainActivity.this::redessiner);
            }

            @Override
            public void fermee() {
                // Rien d'autre à faire.
                decor.setPause(false); // FETES
                decorApplis.demarrer(Fete.AUCUNE, false); // FETES
            }
        });
        racine.addView(bibliotheque, new FrameLayout.LayoutParams(-1, -1));
        // FETES {
        decorApplis = new VueFete(this, normal, semiGras).lente();
        racine.addView(decorApplis, new FrameLayout.LayoutParams(-1, -1));
        // FETES }

        // Les popups, tout en haut.
        popupWifi = new PopupWifi(this, normal, semiGras);
        popupWifi.setActions(new PopupWifi.Actions() {
            @Override
            public void changerDeReseau() {
                popupWifi.fermer();
                ouvrirReglage(Settings.ACTION_WIFI_SETTINGS);
            }

            @Override
            public void reglagesWifi() {
                popupWifi.fermer();
                if (!ouvrirReglage(Settings.ACTION_WIRELESS_SETTINGS)) ouvrirReglage(Settings.ACTION_WIFI_SETTINGS);
            }
        });
        ajouterPopup(racine, popupWifi);

        popupMeteo = new PopupMeteo(this, normal, semiGras);
        popupMeteo.setActions(new PopupMeteo.Actions() {
            @Override
            public void choisirVille() {
                popupMeteo.fermer();
                ouvrirPopup(popupTelephone, VueHaut.METEO);
            }

            @Override
            public void ouvrirWeather() {
                popupMeteo.fermer();
                ouvrirPaquet(Meteo.PAQUET, "Weather");
            }
        });
        ajouterPopup(racine, popupMeteo);

        popupFonds = new PopupFonds(this, normal, semiGras);
        popupFonds.setChoix(new PopupFonds.Choix() {
            @Override
            public void choisi(java.io.File f) {
                Fonds.choisir(MainActivity.this, f);
                fond.recharger();
                popupFonds.fermer();
            }

            @Override
            public void fondSupprime(java.io.File remplacant) {
                if (remplacant != null) Fonds.choisir(MainActivity.this, remplacant);
                fond.recharger();
            }
        });
        ajouterPopup(racine, popupFonds);

        popupLiens = new PopupLiens(this, normal, semiGras);
        popupLiens.setActions(lien -> {
            popupLiens.fermer();
            try {
                Liens.ouvrir(MainActivity.this, lien);
            } catch (org.json.JSONException ignore) {
                // Impossible : seulement des textes.
            }
        });
        ajouterPopup(racine, popupLiens);

        popupSources = new PopupSources(this, normal, semiGras);
        popupSources.setActions(new PopupSources.Actions() {
            @Override
            public void ouvrirEntree(String id) {
                popupSources.fermer();
                if (!ouvrirIntention(Sources.intention(id), null)) ouvrirSources();
            }

            @Override
            public void toutesLesSources() {
                popupSources.fermer();
                ouvrirSources();
            }
        });
        ajouterPopup(racine, popupSources);

        popupDistance = new PopupDistance(this, normal, semiGras);
        popupDistance.setActions(new PopupDistance.Actions() {
            @Override
            public void ouvrirRemoteAccess() {
                popupDistance.fermer();
                ouvrirPaquet(PAQUET_DISTANCE, "Remote Access");
            }

            @Override
            public void optionsDeveloppeurs() {
                popupDistance.fermer();
                if (!ouvrirReglage(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)) {
                    Toast.makeText(MainActivity.this, "Options pour les développeurs introuvables",
                            Toast.LENGTH_SHORT).show();
                }
            }
        });
        ajouterPopup(racine, popupDistance);

        popupCasque = new PopupCasque(this, normal, semiGras);
        popupCasque.setActions(new PopupCasque.Actions() {
            @Override
            public void connecterUnAppareil() {
                popupCasque.fermer();
                ouvrirPaquet(PAQUET_CASQUE, "Headphones");
            }

            @Override
            public void reglagesBluetooth() {
                popupCasque.fermer();
                if (!ouvrirReglage(Settings.ACTION_BLUETOOTH_SETTINGS)) ouvrirReglage(Settings.ACTION_SETTINGS);
            }
        });
        ajouterPopup(racine, popupCasque);

        popupParametres = new PopupParametres(this, normal, semiGras);
        popupParametres.setActions(new PopupParametres.Actions() {
            @Override
            public void reglage(String... actions) {
                popupParametres.fermer();
                for (String a : actions) if (ouvrirReglage(a)) return;
                if (!ouvrirReglage(Settings.ACTION_SETTINGS)) {
                    Toast.makeText(MainActivity.this, "Impossible d'ouvrir les paramètres", Toast.LENGTH_SHORT).show();
                }
            }

            @Override
            public void reglagesDeLAccueil() {
                popupParametres.fermer();
                ouvrirPopup(popupReglages, VueHaut.REGLAGES);
            }
        });
        ajouterPopup(racine, popupParametres);

        popupReglages = new PopupReglages(this, normal, semiGras);
        popupReglages.setActions(new PopupReglages.Actions() {
            @Override
            public void affichageChange() {
                appliquerAffichage();
            }

            // FETES {
            @Override
            public void fetesChangees() {
                majHeure();
                // En essai, minuit passe sans que l'horloge de la TV le dise.
                principal.postDelayed(MainActivity.this::majHeure, Fete.MINUIT_ESSAI + 100);
            }

            // FETES }
            @Override
            public void animationsChangees() {
                appliquerAnimations();
            }

            @Override
            public void voirVeille() {
                popupReglages.fermer();
                ouvrirIntention(new Intent(MainActivity.this, ApercuVeille.class), null);
            }

            @Override
            public void voirIntro() {
                if (Intro.fichier(MainActivity.this) == null) {
                    Toast.makeText(MainActivity.this, "Pas d'intro : ajoute-la avec « Régler depuis un téléphone »",
                            Toast.LENGTH_LONG).show();
                    return;
                }
                popupReglages.fermer();
                ouvrirIntention(new Intent(MainActivity.this, Intro.class), null);
            }

            @Override
            public void ajusterVolume() {
                ajustement.commencer(popup);
            }

            @Override
            public void dureeVolumeChangee() {
                ServiceVolume s = ServiceVolume.instance;
                if (s != null) s.apercuDuree();
                else volume.montrer();
            }

            @Override
            public void telephone() {
                popupReglages.fermer();
                ouvrirPopup(popupTelephone, VueHaut.REGLAGES);
            }

            @Override
            public void appareils() {
                popupReglages.fermer();
                ouvrirPopup(popupAppareils, VueHaut.REGLAGES);
            }
        });
        ajouterPopup(racine, popupReglages);

        popupTelephone = new PopupTelephone(this, normal, semiGras);
        ajouterPopup(racine, popupTelephone);

        popupAppareils = new PopupAppareils(this, normal, semiGras);
        ajouterPopup(racine, popupAppareils);

        menu = new MenuAppli(this, semiGras);
        ajouterPopup(racine, menu);

        // « Qui regarde ? », par-dessus tout.
        qui = new VueQui(this, normal, semiGras);
        qui.setChoix(new VueQui.Choix() {
            @Override
            public void choisi(Profils.Profil p) {
                principal.removeCallbacks(apercuFond);
                fondEnApercu = null;
                // D'abord le profil, puis la fin de l'aperçu : le fond montré est déjà le sien, rien ne clignote.
                Profils.passer(MainActivity.this, p.id);
                fond.apercu(null);
            }

            @Override
            public void focus(Profils.Profil p) {
                // Un petit délai : on peut passer sur plusieurs profils d'affilée sans décoder chaque fond.
                fondEnApercu = p.id;
                principal.removeCallbacks(apercuFond);
                principal.postDelayed(apercuFond, Reglages.animationsReduites(MainActivity.this) ? 0 : 220);
            }

            @Override
            public void fermee() {
                principal.removeCallbacks(apercuFond);
                if (fondEnApercu != null) {
                    // Retour : on garde le profil de la TV, donc son fond.
                    fondEnApercu = null;
                    fond.apercu(null);
                }
                cacherAccueil(false);
            }
        });
        racine.addView(qui, new FrameLayout.LayoutParams(-1, -1));

        // La barre de volume, quand le service du volume n'est pas activé (alors seulement sur l'accueil).
        vueVolume = new VueVolume(this, semiGras);
        racine.addView(vueVolume, new FrameLayout.LayoutParams(1, 1, Gravity.END | Gravity.CENTER_VERTICAL));
        // Vérifié à chaque fois : le service peut revenir après le démarrage de l'accueil (installation,
        // redémarrage de la TV) ; sinon les deux barres s'affichaient.
        volume = new Volume(this, (pourcent, muet) -> {
            if (!ServiceVolume.actif()) vueVolume.montrer(pourcent, muet);
        });

        ajustement = new AjustementVolume(this, volume, racine, normal, semiGras);
        return racine;
    }

    private void ajouterPopup(FrameLayout racine, VuePopup p) {
        p.setFermeture(x -> popup = popup == x ? null : popup);
        racine.addView(p, new FrameLayout.LayoutParams(-1, -1));
        popups.add(p);
    }

    private void pleinEcran() {
        PleinEcran.mettre(getWindow());
    }

    private void redessiner() {
        dock.invalidate();
        if (bibliotheque.estOuverte()) bibliotheque.invalidate();
    }

    // ---------------------------------------------------------------- cycle de vie

    @Override
    protected void onStart() {
        super.onStart();
        demarree = true;
        appliquerAnimations();
        relancerVeille();
        if (Profils.version() != versionVue) profilChange();
        quiRegardeSiDemande();
        // Sans le service du volume, l'accueil montre lui-même la barre quand le son change.
        placerVolumeLocal();
        if (!ServiceVolume.actif()) volume.ecouter(this);

        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_TIME_TICK);
        f.addAction(Intent.ACTION_TIME_CHANGED);
        f.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        f.addAction(Intent.ACTION_DATE_CHANGED);
        registerReceiver(horloge, f);
        majHeure();

        fond.demarrer();
        meteo.demarrer();
        reseau.demarrer();
        etat.demarrer();
    }

    @Override
    protected void onStop() {
        super.onStop();
        demarree = false;
        try {
            unregisterReceiver(horloge);
        } catch (IllegalArgumentException ignore) {
            // Pas inscrit.
        }
        // FETES {
        decor.arreterDecor();
        decorApplis.arreterDecor();
        Fete.essayer(Fete.AUCUNE);
        // FETES }
        fond.arreter();
        meteo.arreter();
        reseau.arreter();
        etat.arreter();
        principal.removeCallbacks(veilleSecours);
        principal.removeCallbacks(appuiLong);
        okEnfonce = false;
        volume.plusEcouter();
        ajustement.finir();
        if (dock.enDeplacement()) dock.finirDeplacement(false);
    }

    @Override
    public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus);
        // Retour de l'écran de veille de la TV (la touche qui l'a fermé ne nous arrive pas).
        if (focus) relancerVeille();
    }

    private void relancerVeille() {
        principal.removeCallbacks(veilleSecours);
        principal.postDelayed(veilleSecours, Reglages.delaiVeille(this) + VEILLE_SECOURS_MARGE);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        try {
            unregisterReceiver(paquets);
            unregisterReceiver(rallume);
        } catch (IllegalArgumentException ignore) {
            // Pas inscrit.
        }
        Profils.arreterEcoute(ecouteProfil);
        Reglages.arreterEcoute(ecouteReglages);
        icones.fermer();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        // Touche Accueil alors qu'on est déjà là : retour à l'écran principal, focus sur le dock.
        if (popup != null) popup.fermer();
        if (bibliotheque.estOuverte()) bibliotheque.fermer(false);
        if (dock.enDeplacement()) dock.finirDeplacement(false);
        fermerRangee();
        demandeDeLAppli(intent);
    }

    /** Ce que l'appli Télécommande demande d'ouvrir (extra « ouvrir »). Pour l'instant : la popup Sources. */
    static final String OUVRIR = "ouvrir";

    private void demandeDeLAppli(Intent i) {
        String quoi = i == null ? null : i.getStringExtra(OUVRIR);
        if (!"sources".equals(quoi)) return;
        i.removeExtra(OUVRIR);
        getWindow().getDecorView().postDelayed(() -> {
            if (isFinishing() || ajustement.actif()) return;
            if (qui.estOuverte()) qui.fermer();
            if (popup != null) popup.fermer();
            if (bibliotheque.estOuverte()) bibliotheque.fermer(false);
            haut.placer(VueHaut.SOURCES);
            ouvrirRangee();
            ouvrirPopup(popupSources, VueHaut.SOURCES);
        }, 150);
    }

    @Override
    public void onTrimMemory(int niveau) {
        super.onTrimMemory(niveau);
        if (niveau >= TRIM_MEMORY_UI_HIDDEN && !bibliotheque.estOuverte()) {
            // On garde les icônes du dock, on libère celles de la bibliothèque.
            for (Appli a : toutes) {
                if (!applisDock.contains(a)) a.oublierIcone();
            }
        }
    }

    /** Animations réduites : réglage de l'accueil, ou échelle d'animation de la TV à 0. */
    private void appliquerAnimations() {
        boolean reduites = Reglages.animationsReduites(this);
        dock.animationsReduites = reduites;
        bibliotheque.animationsReduites = reduites;
        haut.animationsReduites = reduites;
        qui.animationsReduites = reduites;
        for (VuePopup p : popups) p.animationsReduites = reduites;
        vueVolume.animationsReduites = reduites;
        majHeure(); // FETES
    }

    /** L'affichage du dock et la taille de ses icônes (redessinées si la taille change, pour rester nettes). */
    private void appliquerAffichage() {
        float zoom = Reglages.grandesIcones(this) ? VueDock.GRAND : 1f;
        if (zoom != dock.zoom()) {
            icones.setZoom(zoom);
            for (Appli a : toutes) a.oublierIcone();
        }
        dock.setAffichage(Reglages.affichage(this), zoom);
    }

    // ---------------------------------------------------------------- profils

    /** Le profil de la TV a changé (ou ses données) : prénom, photo, fond et dock relus si besoin. */
    private void profilChange() {
        if (isDestroyed()) return;
        versionVue = Profils.version();
        Profils.Profil p = Profils.courant(this);
        String id = p == null ? null : p.id;
        boolean autre = id == null ? profilAffiche != null : !id.equals(profilAffiche);
        profilAffiche = id;
        prenom = p == null ? null : p.prenom;
        majHeure();
        haut.setProfil(p, Profils.photo(this, p, Echelle.ipx(56)), semiGras);
        if (autre) {
            // Un autre profil : on referme ce qui montrait l'ancien (fonds, bibliothèque, déplacement).
            // Sauf la fenêtre du code : la page web change de profil, et la fermer couperait le téléphone.
            if (popup != null && popup != popupTelephone) popup.fermer();
            if (bibliotheque.estOuverte()) bibliotheque.fermer(false);
            if (dock.enDeplacement()) dock.finirDeplacement(false);
        }
        if (fond != null) fond.recharger();
        String d = p == null ? null : p.dock;
        if (autre || toutes.isEmpty() || (d == null ? dockCharge != null : !d.equals(dockCharge))) chargerApplis();
    }

    private String dockDuProfil() {
        Profils.Profil p = Profils.courant(this);
        return p == null ? null : p.dock;
    }

    /** « Qui regarde ? », le focus sur le profil de la TV. */
    private void ouvrirQui() {
        if (qui.estOuverte() || ajustement.actif()) return;
        if (popup != null) popup.fermer();
        if (bibliotheque.estOuverte()) bibliotheque.fermer(false);
        if (dock.enDeplacement()) dock.finirDeplacement(false);
        fermerRangee();
        okQui = false;
        qui.ouvrir();
        cacherAccueil(true);
    }

    /** Sortie de veille : « Qui regarde ? » (s'il y a plusieurs profils). */
    private void quiRegardeSiDemande() {
        if (Profils.demanderQuiRegarde() && Profils.nombre(this) > 1 && Reglages.quiAlAllumage(this)
                && !isFinishing()) {
            ouvrirQui();
        }
    }

    /** Pendant « Qui regarde ? », seul le fond d'écran reste (voilé) : l'heure, la rangée et le dock s'effacent. */
    private void cacherAccueil(boolean cacher) {
        long duree = Reglages.animationsReduites(this) ? 0 : 250;
        for (View v : new View[]{colonne, haut, dock}) {
            v.animate().cancel();
            v.animate().alpha(cacher ? 0f : 1f).setDuration(duree).start();
        }
    }

    // ---------------------------------------------------------------- contenu

    private void majHeure() {
        Calendar c = Calendar.getInstance();
        salut.setText(Textes.salutation(c.get(Calendar.HOUR_OF_DAY), prenom));
        heure.setText(Textes.heure(c));
        date.setText(Textes.date(c));
        // FETES {
        long t = c.getTimeInMillis();
        int fete = Fete.active(this);
        if (fete != Fete.AUCUNE) {
            salut.setText(Textes.avecPrenom(Fete.voeu(fete, t), prenom));
            date.setText(Textes.date(c) + Fete.attente(fete, t));
        }
        if (!demarree) return;
        boolean reduites = Reglages.animationsReduites(this);
        Habillage.fete = fete;
        decor.demarrer(fete, reduites);
        // Le décor bouge tout le temps : le reste est gardé en image, au lieu d'être redessiné à chaque flocon.
        int calque = fete == Fete.AUCUNE || reduites ? View.LAYER_TYPE_NONE : View.LAYER_TYPE_HARDWARE;
        for (View v : new View[]{colonne, haut, dock}) v.setLayerType(calque, null);
        if (bibliotheque.estOuverte()) decorApplis.demarrer(fete, reduites);
        // Tout reprend son habit, et recommence à clignoter quand on revient sur l'accueil.
        for (View v : new View[]{heure, dock, haut, bibliotheque, qui, vueVolume}) v.invalidate();
        if (popup != null) popup.invalidate();
        // FETES }
    }

    private void afficherMeteo(String texte, int icone) {
        boolean visible = !texte.isEmpty() && icone != 0;
        int v = visible ? View.VISIBLE : View.GONE;
        trait.setVisibility(v);
        iconeMeteo.setVisibility(v);
        temperature.setVisibility(v);
        if (visible) {
            iconeMeteo.setIcone(icone);
            temperature.setText(texte);
        }
        if (haut != null) haut.setMeteo(icone);
        if (popupMeteo != null) popupMeteo.meteoLue();
    }

    /** Relit les applis installées sur un fil à part, puis met à jour le dock et la bibliothèque. */
    private void chargerApplis() {
        final int g = ++chargement;
        final Context app = getApplicationContext();
        new Thread(() -> {
            List<Appli> liste = Applis.lister(app);
            Profils.Profil p = Profils.courant(app);
            List<Appli> pourDock = Applis.dock(app, liste);
            principal.post(() -> {
                if (g != chargement || isDestroyed()) return;
                dockCharge = p == null ? null : p.dock;
                garderIcones(liste);
                toutes = liste;
                if (dock.enDeplacement()) dock.finirDeplacement(false);
                applisDock = pourDock;
                dock.setApplis(pourDock);
                majBibliotheque();
            });
        }, "applis").start();
    }

    /** Toutes les applis, puis la tuile « Réglages de l'accueil » au bout. */
    private void majBibliotheque() {
        List<Appli> l = new ArrayList<>(toutes);
        l.add(tuileReglages);
        bibliotheque.setApplis(l);
    }

    /** Les icônes déjà dessinées sont reprises, pour ne pas les refaire à chaque installation. */
    private void garderIcones(List<Appli> nouvelles) {
        Map<ComponentName, Appli> avant = new HashMap<>();
        for (Appli a : toutes) avant.put(a.composant, a);
        for (Appli a : nouvelles) {
            Appli ancienne = avant.get(a.composant);
            if (ancienne != null) a.banniere = ancienne.banniere;
            if (ancienne != null && ancienne.icone != null && ancienne.info.packageName.equals(a.info.packageName)) {
                a.icone = ancienne.icone;
                a.pleine = ancienne.pleine;
            }
        }
    }

    // ---------------------------------------------------------------- ouvrir

    private void ouvrir(Appli a, Rect depuis, View vue) {
        if (a == null) return;
        if (a.toutes) {
            bibliotheque.ouvrir();
            // FETES {
            decor.setPause(true);
            majHeure();
            // FETES }
            return;
        }
        if (a.reglages) {
            popup = popupReglages;
            popupReglages.ouvrir(depuis.exactCenterX(), depuis.exactCenterY());
            return;
        }
        try {
            ActivityOptions o = ActivityOptions.makeScaleUpAnimation(vue, depuis.left, depuis.top,
                    depuis.width(), depuis.height());
            startActivity(a.intention(), o.toBundle());
        } catch (RuntimeException e) {
            Toast.makeText(this, "Impossible d'ouvrir " + a.nom, Toast.LENGTH_SHORT).show();
        }
    }

    /** Ouvre une appli par son identifiant (en passant par la liste, sinon par le gestionnaire de paquets). */
    private void ouvrirPaquet(String paquet, String nom) {
        for (Appli a : toutes) {
            if (a.paquet().equals(paquet)) {
                ouvrirIntention(a.intention(), nom);
                return;
            }
        }
        PackageManager pm = getPackageManager();
        Intent i = pm.getLeanbackLaunchIntentForPackage(paquet);
        if (i == null) i = pm.getLaunchIntentForPackage(paquet);
        if (i == null) {
            Toast.makeText(this, nom + " n'est pas installée", Toast.LENGTH_SHORT).show();
            return;
        }
        ouvrirIntention(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), nom);
    }

    private boolean ouvrirIntention(Intent i, String nom) {
        try {
            startActivity(i);
            return true;
        } catch (RuntimeException e) {
            if (nom != null) Toast.makeText(this, "Impossible d'ouvrir " + nom, Toast.LENGTH_SHORT).show();
            return false;
        }
    }

    private boolean ouvrirReglage(String action) {
        return ouvrirIntention(new Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), null);
    }

    /** Le choix des entrées (HDMI…) de la TV ; à défaut, l'appli TV en direct. */
    private void ouvrirSources() {
        if (ouvrirIntention(new Intent(Sources.VOIR_ENTREES).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), null)) return;
        Intent tv = getPackageManager().getLeanbackLaunchIntentForPackage("com.google.android.tv");
        if (tv != null && ouvrirIntention(tv.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), null)) return;
        Toast.makeText(this, "Pas de choix des sources sur cette TV", Toast.LENGTH_SHORT).show();
    }

    /** Un bouton de la rangée du haut. */
    private void activerBouton(int i) {
        switch (i) {
            case VueHaut.PROFIL:
                ouvrirQui();
                break;
            case VueHaut.FOND:
                ouvrirPopup(popupFonds, i);
                break;
            case VueHaut.LIENS:
                ouvrirPopup(popupLiens, i);
                break;
            case VueHaut.SOURCES:
                ouvrirPopup(popupSources, i);
                break;
            case VueHaut.METEO:
                ouvrirPopup(popupMeteo, i);
                break;
            case VueHaut.STORE:
                ouvrirPaquet(PAQUET_STORE, "Play Store");
                break;
            case VueHaut.REGLAGES:
                ouvrirPopup(popupParametres, i);
                break;
            case VueHaut.DISTANCE:
                ouvrirPopup(popupDistance, i);
                break;
            case VueHaut.CASQUE:
                ouvrirPopup(popupCasque, i);
                break;
            case VueHaut.WIFI:
                ouvrirPopup(popupWifi, i);
                break;
            default:
                break;
        }
    }

    // ---------------------------------------------------------------- menu de l'appli (appui long sur OK)

    private void appuiLong() {
        if (!okEnfonce) return;
        if (haut.estOuverte()) {
            if (menuRangee(haut.courant())) okEnfonce = false;
            return;
        }
        Appli a = bibliotheque.estOuverte() ? bibliotheque.courante() : dock.courante();
        // Les tuiles du lanceur (Toutes les applis, Réglages) n'ont pas de menu : l'appui reste un appui court.
        if (a == null || a.speciale()) return;
        okLong = true;
        if (bibliotheque.estOuverte()) menuBibliotheque(a);
        else menuDock(a);
        // Le relâchement d'OK ira au menu, qui l'ignore.
        okEnfonce = false;
    }

    private void menuDock(Appli a) {
        Rect r = dock.rectFocus();
        r.offset(dock.getLeft(), dock.getTop());
        // Au-dessus du nom de l'appli (28 px, 16 px d'écart).
        float ecart = Echelle.px((16 + 28 * 1.3f) * dock.zoom() + 14);
        ecart += Habillage.chapeau(r.height()); // FETES
        menu.preparer(new String[]{"Déplacer", "Retirer du dock", "Infos de l'appli"}, r, ecart, i -> {
            if (i == 0) {
                dock.commencerDeplacement();
            } else if (i == 1) {
                retirerDuDock(a);
            } else {
                infos(a);
            }
        });
        popup = menu;
        menu.ouvrir(r.exactCenterX(), r.top);
    }

    /** Retirer ce bouton de la rangée du haut, ou en remettre un. Faux s'il n'y a rien à proposer. */
    private boolean menuRangee(int bouton) {
        int nb = BoutonsHaut.cles(Reglages.boutonsRetires(this)).size();
        List<String> choix = new ArrayList<>();
        if (bouton != VueHaut.REGLAGES) choix.add("Retirer de la rangée");
        if (nb > 0) choix.add("Boutons retirés (" + nb + ")");
        if (choix.isEmpty()) return false;
        ouvrirMenuRangee(bouton, choix, i -> {
            if (i == 0 && bouton != VueHaut.REGLAGES) changerBouton(bouton, true);
            else menuBoutonsRetires(bouton);
        });
        return true;
    }

    private void menuBoutonsRetires(int bouton) {
        boolean[] retires = Reglages.boutonsRetires(this);
        List<String> noms = new ArrayList<>();
        List<Integer> boutons = new ArrayList<>();
        for (int i = 0; i < retires.length; i++) {
            if (!retires[i]) continue;
            noms.add(haut.nom(i));
            boutons.add(i);
        }
        ouvrirMenuRangee(bouton, noms, i -> changerBouton(boutons.get(i), false));
    }

    private void ouvrirMenuRangee(int bouton, List<String> choix, MenuAppli.Choix suite) {
        Rect r = haut.rectBouton(bouton);
        // Sous le nom du bouton (24 px, 14 px d'écart).
        menu.preparer(choix.toArray(new String[0]), r, Echelle.px(14 + 24 * 1.3f + 14), suite);
        popup = menu;
        menu.ouvrir(r.exactCenterX(), r.bottom);
    }

    private void changerBouton(int bouton, boolean retirer) {
        boolean[] retires = Reglages.boutonsRetires(this);
        retires[bouton] = retirer;
        Reglages.setBoutonsRetires(this, retires);
        haut.setRetires(retires);
        if (!retirer) haut.placer(bouton);
    }

    private void menuBibliotheque(Appli a) {
        Rect r = bibliotheque.rectFocus();
        r.offset(bibliotheque.getLeft(), bibliotheque.getTop());
        boolean dansLeDock = applisDock.contains(a);
        menu.preparer(new String[]{dansLeDock ? "Retirer du dock" : "Ajouter au dock", "Infos de l'appli"}, r,
                Echelle.px(16), i -> {
                    if (i == 0 && dansLeDock) retirerDuDock(a);
                    else if (i == 0) ajouterAuDock(a);
                    else infos(a);
                });
        popup = menu;
        menu.ouvrir(r.exactCenterX(), r.top);
    }

    private void retirerDuDock(Appli a) {
        int i = applisDock.indexOf(a);
        if (i < 0) return;
        List<Appli> l = new ArrayList<>(applisDock);
        l.remove(a);
        enregistrerDock(l);
        dock.focusSur(Math.min(i, l.size() - 1));
        Toast.makeText(this, a.nom + " retirée du dock", Toast.LENGTH_SHORT).show();
    }

    private void ajouterAuDock(Appli a) {
        if (applisDock.contains(a)) return;
        List<Appli> l = new ArrayList<>(applisDock);
        int bout = l.size();
        while (bout > 0 && l.get(bout - 1).speciale()) bout--;
        l.add(bout, a);
        enregistrerDock(l);
        Toast.makeText(this, a.nom + " ajoutée au dock", Toast.LENGTH_SHORT).show();
    }

    private void enregistrerDock(List<Appli> l) {
        applisDock = l;
        Applis.sauver(this, l, toutes);
        dockCharge = dockDuProfil();
        dock.setApplis(l);
    }

    private void validerDeplacement() {
        dock.finirDeplacement(true);
        applisDock = dock.applis();
        Applis.sauver(this, applisDock, toutes);
        dockCharge = dockDuProfil();
    }

    private void infos(Appli a) {
        Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", a.paquet(), null))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        ouvrirIntention(i, "les infos de " + a.nom);
    }

    /**
     * OK sur une tuile : on attend de savoir si c'est un appui court (ouvrir, au relâchement) ou long (menu).
     * Renvoie vrai si c'est un appui court qui vient de finir.
     */
    private boolean appuiCourt(KeyEvent e) {
        if (e.getAction() == KeyEvent.ACTION_DOWN) {
            if (e.getRepeatCount() == 0) {
                okEnfonce = true;
                okLong = false;
                principal.removeCallbacks(appuiLong);
                principal.postDelayed(appuiLong, APPUI_LONG);
            }
            return false;
        }
        principal.removeCallbacks(appuiLong);
        boolean court = okEnfonce && !okLong && !e.isCanceled();
        okEnfonce = false;
        return court;
    }

    // ---------------------------------------------------------------- réglage de la barre de volume

    private void placerVolumeLocal() {
        int[] v = Reglages.volume(this);
        vueVolume.setTaille(v[0], v[1]);
        FrameLayout.LayoutParams lv = new FrameLayout.LayoutParams(vueVolume.largeurFenetre(),
                vueVolume.hauteurFenetre(), Gravity.END | Gravity.CENTER_VERTICAL);
        lv.rightMargin = Echelle.ipx(v[2] - VueVolume.MARGE);
        lv.topMargin = Math.max(0, Echelle.ipx(2 * v[3]));
        lv.bottomMargin = Math.max(0, -Echelle.ipx(2 * v[3]));
        vueVolume.setLayoutParams(lv);
    }

    private void ouvrirPopup(VuePopup p, int bouton) {
        popup = p;
        p.ouvrir(haut.centreX(bouton), haut.centreY());
    }

    private void ouvrirRangee() {
        haut.ouvrir();
        dock.setActif(false);
    }

    private void fermerRangee() {
        if (!haut.estOuverte()) return;
        haut.fermer();
        dock.setActif(true);
    }

    // ---------------------------------------------------------------- télécommande

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        int code = e.getKeyCode();
        boolean appui = e.getAction() == KeyEvent.ACTION_DOWN;
        boolean premier = appui && e.getRepeatCount() == 0;
        boolean relache = e.getAction() == KeyEvent.ACTION_UP && !e.isCanceled();
        relancerVeille();

        // 0. Le réglage de la barre de volume prend tout (sauf le volume, réglé par la TV).
        if (ajustement.actif() && !Volume.estTouche(code)) {
            ajustement.touche(e, code, appui, premier, relache);
            return true;
        }

        // 0 bis. « Qui regarde ? » : gauche/droite, OK choisit, Retour garde le profil de la TV.
        if (qui.estOuverte()) {
            switch (code) {
                case KeyEvent.KEYCODE_DPAD_LEFT:
                    if (appui) qui.deplacer(-1);
                    return true;
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                    if (appui) qui.deplacer(1);
                    return true;
                case KeyEvent.KEYCODE_DPAD_UP:
                case KeyEvent.KEYCODE_DPAD_DOWN:
                    return true;
                default:
                    break;
            }
            if (Touches.estOk(code)) {
                // Le relâchement d'un OK enfoncé avant (bouton « Changer de profil ») ne compte pas.
                if (premier) okQui = true;
                else if (relache && okQui) qui.valider();
                return true;
            }
            if (Touches.estRetour(code)) {
                if (relache) qui.fermer();
                return true;
            }
            return super.dispatchKeyEvent(e);
        }

        // 1. Une popup ouverte prend tout. Retour la referme (elle rentre dans son bouton).
        if (popup != null && popup.estOuverte()) {
            if (Touches.estRetour(code)) {
                if (relache && !popup.retour()) popup.fermer();
                return true;
            }
            if (popup.touche(e)) return true;
            return isFleche(code) || super.dispatchKeyEvent(e);
        }

        // 2. La bibliothèque.
        if (bibliotheque.estOuverte()) {
            switch (code) {
                case KeyEvent.KEYCODE_DPAD_LEFT:
                    if (appui) bibliotheque.deplacer(-1, 0);
                    return true;
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                    if (appui) bibliotheque.deplacer(1, 0);
                    return true;
                case KeyEvent.KEYCODE_DPAD_UP:
                    if (appui) bibliotheque.deplacer(0, -1);
                    return true;
                case KeyEvent.KEYCODE_DPAD_DOWN:
                    if (appui) bibliotheque.deplacer(0, 1);
                    return true;
                default:
                    break;
            }
            if (Touches.estOk(code)) {
                if (premier) bibliotheque.pulser();
                if (appuiCourt(e)) ouvrir(bibliotheque.courante(), bibliotheque.rectFocus(), bibliotheque);
                return true;
            }
            if (Touches.estRetour(code)) {
                if (relache) bibliotheque.fermer(false);
                return true;
            }
            return super.dispatchKeyEvent(e);
        }

        // 3. La rangée du haut.
        if (haut.estOuverte()) {
            switch (code) {
                case KeyEvent.KEYCODE_DPAD_LEFT:
                    if (appui) haut.deplacer(-1);
                    return true;
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                    if (appui) haut.deplacer(1);
                    return true;
                case KeyEvent.KEYCODE_DPAD_UP:
                    return true;
                case KeyEvent.KEYCODE_DPAD_DOWN:
                    if (appui) fermerRangee();
                    return true;
                default:
                    break;
            }
            if (Touches.estOk(code)) {
                if (premier) haut.pulser();
                if (appuiCourt(e)) activerBouton(haut.courant());
                return true;
            }
            if (Touches.estRetour(code)) {
                if (relache) fermerRangee();
                return true;
            }
            return super.dispatchKeyEvent(e);
        }

        // 4. Le dock en mode « Déplacer » : gauche/droite bougent la tuile, OK la pose, Retour annule.
        if (dock.enDeplacement()) {
            switch (code) {
                case KeyEvent.KEYCODE_DPAD_LEFT:
                    if (appui) dock.deplacerTuile(-1);
                    return true;
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                    if (appui) dock.deplacerTuile(1);
                    return true;
                case KeyEvent.KEYCODE_DPAD_UP:
                case KeyEvent.KEYCODE_DPAD_DOWN:
                    return true;
                default:
                    break;
            }
            if (Touches.estOk(code)) {
                if (premier) okEnfonce = true;
                else if (relache && okEnfonce) {
                    okEnfonce = false;
                    validerDeplacement();
                }
                return true;
            }
            if (Touches.estRetour(code)) {
                if (relache) dock.finirDeplacement(false);
                return true;
            }
            return super.dispatchKeyEvent(e);
        }

        // 5. Le dock.
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_LEFT:
                if (appui) dock.deplacer(-1);
                return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                if (appui) dock.deplacer(1);
                return true;
            case KeyEvent.KEYCODE_DPAD_UP:
                if (premier) ouvrirRangee();
                return true;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                return true;
            default:
                break;
        }
        if (Touches.estOk(code)) {
            if (premier) dock.pulser();
            if (appuiCourt(e)) ouvrir(dock.courante(), dock.rectFocus(), dock);
            return true;
        }
        if (Touches.estRetour(code)) {
            // Retour ne quitte jamais l'accueil.
            return true;
        }
        return super.dispatchKeyEvent(e);
    }

    private static boolean isFleche(int code) {
        return code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT
                || code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN;
    }

    @Override
    public void onBackPressed() {
        // Retour ne quitte jamais l'accueil.
    }
}
