package io.github.choulio0.tvaccueil;

import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Shader;

/** Une appli installée : son nom, de quoi la lancer, et son icône une fois dessinée. */
final class Appli {
    final String nom;
    final ComponentName composant;
    final String categorie;
    final ActivityInfo info;
    /** Vrai pour la tuile spéciale « Toutes les applis ». */
    final boolean toutes;
    /** Vrai pour la tuile spéciale « Réglages de l'accueil » (au bout de Toutes les applis). */
    final boolean reglages;

    /** L'icône dessinée en carré (null tant qu'elle n'est pas prête). Écrite par le fil des icônes. */
    volatile Bitmap icone;
    /** L'icône remplit-elle toute la tuile (icône adaptative ou carrée opaque) ? */
    volatile boolean pleine;
    volatile boolean enCours;
    /** Vrai quand l'icône n'a pas pu être lue : on ne réessaie pas à chaque image. */
    volatile boolean echec;

    /** L'image large de l'appli, coins déjà arrondis (affichage « Style Apple TV » seulement ; null = pas prête). */
    volatile Bitmap banniere;
    volatile boolean banniereEnCours;
    /** Vrai quand l'appli n'a pas d'image large : on montre son icône. */
    volatile boolean sansBanniere;

    private Paint peinture;
    private BitmapShader shader;
    private Bitmap pourShader;
    private Matrix matrice;

    Appli(String nom, ComponentName composant, String categorie, ActivityInfo info) {
        this.nom = nom;
        this.composant = composant;
        this.categorie = categorie;
        this.info = info;
        this.toutes = false;
        this.reglages = false;
    }

    private Appli(String nom, boolean toutes) {
        this.nom = nom;
        this.composant = null;
        this.categorie = null;
        this.info = null;
        this.toutes = toutes;
        this.reglages = !toutes;
    }

    static Appli toutesLesApplis() {
        return new Appli("Toutes les applis", true);
    }

    static Appli reglagesDeLAccueil() {
        return new Appli("Réglages de l'accueil", false);
    }

    /** Une tuile du lanceur lui-même, pas une vraie appli. */
    boolean speciale() {
        return toutes || reglages;
    }

    String paquet() {
        return composant == null ? "" : composant.getPackageName();
    }

    Intent intention() {
        return new Intent(Intent.ACTION_MAIN)
                .addCategory(categorie)
                .setComponent(composant)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
    }

    /** Une peinture qui remplit une forme avec l'icône (coins arrondis lissés). Null si l'icône n'est pas prête. */
    Paint peinture() {
        Bitmap b = icone;
        if (b == null) return null;
        if (pourShader != b) {
            shader = new BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            peinture = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
            peinture.setShader(shader);
            pourShader = b;
        }
        return peinture;
    }

    /** Place l'icône dans le carré (x, y, taille). À appeler avant de dessiner avec peinture(). */
    void placer(float x, float y, float taille) {
        Bitmap b = icone;
        if (b == null || shader == null) return;
        float k = taille / b.getWidth();
        if (matrice == null) matrice = new Matrix();
        matrice.setScale(k, k);
        matrice.postTranslate(x, y);
        shader.setLocalMatrix(matrice);
    }

    void oublierBanniere() {
        banniere = null;
        sansBanniere = false;
    }

    void oublierIcone() {
        oublierBanniere();
        icone = null;
        echec = false;
        pourShader = null;
        shader = null;
        peinture = null;
    }
}
