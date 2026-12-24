package io.github.choulio0.tvaccueil;

import android.content.Context;
import android.content.ContextWrapper;
import android.net.Uri;

import java.io.File;
import java.net.InetAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.concurrent.atomic.AtomicReference;

/** Essais de l'accueil, lancés par outils/test-java.sh (sans TV ni SDK Android). */
public final class Essais {
    private static void egal(Object attendu, Object recu) {
        if (!attendu.equals(recu)) throw new AssertionError("attendu : " + attendu + "\n  reçu    : " + recu);
    }

    /** Envoie ces octets au vrai serveur ; renvoie la première ligne de sa réponse (vide = coupé sans réponse). */
    private static String demander(String demande) throws Exception {
        for (int essai = 0; ; essai++) {
            try (Socket s = new Socket(InetAddress.getLoopbackAddress(), Serveur.PORT)) {
                s.setSoTimeout(10_000);
                s.getOutputStream().write(demande.getBytes(StandardCharsets.UTF_8));
                String r = new String(s.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
                return r.split("\r\n")[0];
            } catch (java.net.ConnectException e) {
                if (essai == 50) throw e;
                Thread.sleep(100); // Le serveur démarre.
            }
        }
    }

    private static void serveur(File racine) throws Exception {
        AtomicReference<Throwable> plantage = new AtomicReference<>();
        // Sur Android, une erreur que personne n'attrape ferme l'accueil et la barre de volume.
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
            plantage.set(e);
            e.printStackTrace();
            if (t.getName().equals("main")) System.exit(1);
        });
        Context c = new ContextWrapper(null) {
            @Override
            public Context getApplicationContext() {
                return this;
            }

            @Override
            public File getExternalFilesDir(String type) {
                return type == null ? racine : new File(racine, type);
            }
        };
        Serveur.demarrer(c);
        egal("HTTP/1.1 400 Bad Request", demander("GET /info?a=%zz HTTP/1.1\r\n\r\n"));
        String json = "{\"a\":" + "[".repeat(60_000);
        egal("HTTP/1.1 400 Bad Request", demander("POST /appairage/debut HTTP/1.1\r\nContent-Length: " + json.length()
                + "\r\n\r\n" + json));
        egal("HTTP/1.1 401 Unauthorized", demander("GET /etat HTTP/1.1\r\n\r\n"));
        if (plantage.get() != null) throw new AssertionError("le serveur a planté", plantage.get());
    }

    private static void menage(File racine) throws Exception {
        File fonds = new File(racine, "fonds"), intro = new File(racine, "intro");
        fonds.mkdirs();
        intro.mkdirs();
        for (String n : new String[]{"mer.jpg", ".film.mp4.envoi", ".Plage.jpg.renomme", ".mer.jpg.renomme"}) {
            Files.write(new File(fonds, n).toPath(), n.getBytes());
        }
        Files.write(new File(intro, ".intro-1234.envoi").toPath(), new byte[1]);
        Files.write(new File(intro, "intro.mp4").toPath(), new byte[1]);
        Fonds.nettoyer(racine);
        // L'envoi coupé part ; un fond arrêté au milieu d'un changement de nom revient, sans rien écraser.
        egal("[.mer.jpg.renomme, Plage.jpg, mer.jpg]", noms(fonds));
        egal("[intro.mp4]", noms(intro));
        egal("mer.jpg", new String(Files.readAllBytes(new File(fonds, "mer.jpg").toPath())));
        Fonds.nettoyer(null); // Stockage pas encore prêt au démarrage.
    }

    private static String noms(File d) {
        String[] l = d.list();
        java.util.Arrays.sort(l);
        return java.util.Arrays.toString(l);
    }

    /** Un fichier envoyé reste dans le flux (300 Mo en mémoire planteraient l'accueil) ; le reste est limité à 64 Ko. */
    private static void envois() throws Exception {
        for (String chemin : new String[]{"/fond/envoyer", "/intro/envoyer", "/web/envoyer", "/web/intro/envoyer"}) {
            Demande d = lireDemande(chemin);
            egal(300_000_000L, d.taille);
            egal(true, d.flux != null);
        }
        egal(true, lireDemande("/web/intro") == null);
    }

    private static Demande lireDemande(String chemin) throws Exception {
        return Demande.lire(new java.io.ByteArrayInputStream(("POST " + chemin
                + "?nom=a.mp4 HTTP/1.1\r\nContent-Length: 300000000\r\n\r\n").getBytes(StandardCharsets.UTF_8)));
    }

    private static void rangeeDuHaut() {
        // Paramètres ne se retire pas, un nom inconnu (autre version) est ignoré.
        boolean[] r = BoutonsHaut.lire(java.util.Arrays.asList("profil", "sources", "wifi", "parametres", "inconnu"));
        egal("[profil, sources, wifi]", BoutonsHaut.cles(r).toString());
        egal(VueHaut.METEO, BoutonsHaut.suivant(r, VueHaut.LIENS, 1));
        egal(VueHaut.LIENS, BoutonsHaut.suivant(r, VueHaut.METEO, -1));
        egal(-1, BoutonsHaut.suivant(r, VueHaut.CASQUE, 1));
        egal(-1, BoutonsHaut.suivant(r, VueHaut.FOND, -1));
        egal(7, BoutonsHaut.aDroite(r, -1));
        egal(0, BoutonsHaut.aDroite(r, VueHaut.CASQUE));
        java.util.Arrays.fill(r, true);
        r = BoutonsHaut.lire(BoutonsHaut.cles(r));
        egal(1, BoutonsHaut.aDroite(r, -1));
        egal(VueHaut.REGLAGES, BoutonsHaut.suivant(r, -1, 1));
    }

    /** Affichage « Horizon » : au repos, chaque tuile a sa place, entière (à un demi-pas au moins du bout de la boucle). */
    private static void horizon() {
        float pas = 140, grand = 252;
        for (int n = 1; n <= 12; n++) {
            float tour = (n - 1) * pas + grand, decal = n % 2 == 0 ? pas / 2 : 0;
            for (int focus = 0; focus < n; focus++) {
                java.util.TreeSet<Integer> places = new java.util.TreeSet<>();
                for (int i = 0; i < n; i++) {
                    float milieu = i * pas + (i == focus ? 112 : i < focus ? 56 : 56 + 112);
                    float s = Dessin.surAnneau(milieu - (focus * pas + 112), tour, decal);
                    if (i == focus) egal(0f, s);
                    if (tour / 2 - Math.abs(s - decal) < pas / 2) throw new AssertionError("tuile coupée : " + n + ", " + i);
                    places.add(Math.round(s));
                }
                egal(n, places.size());
            }
        }
        // La boucle continue dans les deux sens.
        egal(-50f, Dessin.surAnneau(950, 1000, 0));
        egal(50f, Dessin.surAnneau(-2950, 1000, 0));
    }

    private static void lien(String origine, String attendu) {
        egal(attendu, Liens.normaliser(Uri.parse(origine)).toString());
    }

    private static void meteo() throws Exception {
        String jours = "\"time\":[\"2026-12-24\",\"2026-12-25\",\"2026-12-26\"],\"weather_code\":[3,61,null],"
                + "\"temperature_2m_max\":[11.6,-0.4,null],\"temperature_2m_min\":[7,-3.5,null],"
                + "\"precipitation_probability_max\":[20,null,null]";
        Previsions p = new Previsions("{\"current\":{\"temperature_2m\":10.6,\"apparent_temperature\":8.2,"
                + "\"weather_code\":3,\"is_day\":0,\"wind_speed_10m\":23.7},\"daily\":{" + jours + "}}");
        egal("11 8 24 3 false", p.degres + " " + p.ressenti + " " + p.vent + " " + p.code + " " + p.jour);
        egal(2, p.jours.size()); // Le dernier jour, incomplet, n'est pas montré.
        Previsions.Jour j = p.jours.get(1);
        egal("Aujourd'hui, Vendredi 61 0 -3 -1",
                p.jours.get(0).nom + ", " + j.nom + " " + j.code + " " + j.max + " " + j.min + " " + j.pluie);
        try {
            new Previsions("{\"error\":true}");
            throw new AssertionError("réponse illisible acceptée");
        } catch (org.json.JSONException attendu) {
            // Bien refusée.
        }
        egal("Ciel dégagé, Quelques nuages, Couvert, Brouillard, Bruine, Pluie, Neige, Averses, Neige, Orage",
                java.util.stream.IntStream.of(0, 1, 3, 48, 55, 66, 71, 80, 86, 99).mapToObj(Previsions::ciel)
                        .collect(java.util.stream.Collectors.joining(", ")));

        org.json.JSONObject v = Previsions.ville(new org.json.JSONObject(
                "{\"ville\":\" Ici \",\"latitude\":1.5,\"longitude\":-120,\"autre\":1}"));
        egal("Ici", v.getString("ville"));
        egal(false, v.has("autre"));
        egal(true, Previsions.adresse(v).startsWith("https://api.open-meteo.com/v1/forecast?latitude=1.5000&longitude=-120.0000&"));
        for (String faux : new String[]{"{}", "{\"ville\":\"Ici\"}", "{\"ville\":\"Ici\",\"latitude\":91,\"longitude\":0}",
                "{\"ville\":\"\",\"latitude\":1,\"longitude\":1}"}) {
            egal(true, Previsions.ville(new org.json.JSONObject(faux)) == null);
        }

        egal("48 Mbit/s", Textes.vitesse(6_000_000, 1000));
        egal("3,4 Mbit/s", Textes.vitesse(425_000, 1000));
        egal("10 Mbit/s", Textes.vitesse(1_249_000, 1000));
    }

    // FETES {
    private static long le(int annee, int mois, int jour, int heure, int minute) {
        return new java.util.GregorianCalendar(annee, mois - 1, jour, heure, minute).getTimeInMillis();
    }

    /** Noël les 24 et 25, Nouvel An du 31 à 6 h au 1er à midi, cette année seulement. */
    private static void fetes() {
        egal(Fete.AUCUNE, Fete.auCalendrier(le(2026, 12, 23, 23, 59)));
        egal(Fete.NOEL, Fete.auCalendrier(le(2026, 12, 24, 0, 0)));
        egal(Fete.NOEL, Fete.auCalendrier(le(2026, 12, 25, 23, 59)));
        egal(Fete.AUCUNE, Fete.auCalendrier(le(2026, 12, 26, 0, 0)));
        egal(Fete.AUCUNE, Fete.auCalendrier(le(2026, 12, 31, 5, 59)));
        egal(Fete.NOUVEL_AN, Fete.auCalendrier(le(2026, 12, 31, 6, 0)));
        egal(Fete.NOUVEL_AN, Fete.auCalendrier(le(2027, 1, 1, 11, 59)));
        egal(Fete.AUCUNE, Fete.auCalendrier(le(2027, 1, 1, 12, 0)));
        egal(Fete.AUCUNE, Fete.auCalendrier(le(2027, 12, 24, 12, 0)));

        egal("Bon réveillon", Fete.voeu(Fete.NOEL, le(2026, 12, 24, 20, 0)));
        egal("Joyeux Noël", Fete.voeu(Fete.NOEL, le(2026, 12, 25, 0, 0)));
        egal("Bon réveillon", Fete.voeu(Fete.NOUVEL_AN, le(2026, 12, 31, 23, 59)));
        egal("Bonne année 2027", Fete.voeu(Fete.NOUVEL_AN, le(2027, 1, 1, 0, 0)));
        egal("  ·  2027 dans 5 h 08", Fete.attente(Fete.NOUVEL_AN, le(2026, 12, 31, 18, 52)));
        egal("  ·  2027 dans 1 h", Fete.attente(Fete.NOUVEL_AN, le(2026, 12, 31, 23, 0)));
        egal("  ·  2027 dans 1 min", Fete.attente(Fete.NOUVEL_AN, le(2026, 12, 31, 23, 59)));
        egal("", Fete.attente(Fete.NOUVEL_AN, le(2027, 1, 1, 0, 0)));
        egal("", Fete.attente(Fete.NOEL, le(2026, 12, 24, 12, 0)));

        // Le décor : des images régulières à 60 et 50 Hz, et 20 par seconde quand la TV ne suit pas.
        for (float ecran : new float[]{1000f / 60, 20}) {
            for (long attente : new long[]{VueFete.Rythme.NORMALE, VueFete.Rythme.LENTE}) {
                for (int dessin = 0; dessin < 9; dessin++) {
                    egal(attente == VueFete.Rythme.NORMALE ? 2 : 3, (int) ((dessin + attente) / ecran) + 1);
                }
            }
        }
        VueFete.Rythme suit = new VueFete.Rythme(), peine = new VueFete.Rythme();
        for (int i = 1; i < 400; i++) {
            suit.image(i * 40L);
            peine.image(i * 60L);
        }
        egal(VueFete.Rythme.NORMALE, suit.attente);
        egal(VueFete.Rythme.LENTE, peine.attente);
    }

    // FETES }
    public static void main(String[] args) throws Exception {
        rangeeDuHaut();
        horizon();
        meteo();
        fetes(); // FETES
        egal("Joyeuses Fêtes", Textes.nomDuTitre("Version 98 (Joyeuses Fêtes)"));
        egal("", Textes.nomDuTitre("Version 97"));
        File racine = Files.createTempDirectory("essais").toFile();
        menage(racine);
        serveur(racine);
        envois();

        egal(false, Fonds.depasse(1920, 1080));
        egal(false, Fonds.depasse(1080, 1920)); // Vidéo de téléphone, debout.
        egal(false, Fonds.depasse(1920, 1088));
        egal(true, Fonds.depasse(3840, 2160));
        egal(true, Fonds.depasse(1920, 1440));

        lien("https://youtu.be/abc?t=5", "https://www.youtube.com/watch?v=abc&t=5");
        lien("https://m.youtube.com/shorts/abc", "https://www.youtube.com/watch?v=abc");
        lien("https://www.crunchyroll.com/fr/series/GRMG8ZQZR/one-piece", "crunchyroll://series/GRMG8ZQZR");
        lien("https://www.primevideo.com/x?gti=amzn1.dv.gti.1", "https://app.primevideo.com/detail?gti=amzn1.dv.gti.1");
        lien("https://www.netflix.com/title/1", "https://www.netflix.com/title/1");

        // La même signature que dans l'appli (outils/tests/telecommande).
        egal("66b0a1469cbbf4455c6acae861ff093c25b4940b1a3164fdb6af7719289b7be8",
                Appareils.signer("cle".getBytes(), "POST", "/lien?a=1", "123",
                        "{\"é\":1}".getBytes(StandardCharsets.UTF_8)));
        System.out.println("Accueil : OK");
        System.exit(0);
    }
}
