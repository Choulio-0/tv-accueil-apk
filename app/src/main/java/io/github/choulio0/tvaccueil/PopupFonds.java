package io.github.choulio0.tvaccueil;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ImageDecoder;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.media.MediaMetadataRetriever;
import android.os.Handler;
import android.os.Looper;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.KeyEvent;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Popup Fond d'écran : onglets Images et Vidéos, vignettes en 16:9, celle en focus plus grande avec son nom dessous.
 * OK choisit le fond. Rester appuyé sur OK : « Supprimer ce fond » apparaît sur la vignette, OK le supprime
 * (n'importe quelle autre touche annule). Les vignettes sont faites sur un fil à part et oubliées à la fermeture.
 */
final class PopupFonds extends VuePopup {
    interface Choix {
        void choisi(File f);

        /** Le fond affiché vient d'être supprimé : remplacant prend sa place (null : le premier de la liste). */
        void fondSupprime(File remplacant);
    }

    private static final int COLONNES = 4;
    private static final float LARGEUR = 1500, HAUTEUR = 800, HAUT = 196;
    private static final float VIGNETTE_L = 320, VIGNETTE_H = 180, ECART = 40, ECART_Y = 84, RAYON = 18;
    /** La vignette en focus grandit de 22 %. */
    private static final float GRANDIT = 0.22f;
    /** La place du nom sous la vignette en focus. */
    private static final float NOM = 64;
    private static final float ENTETE = 150;
    private static final long APPUI_LONG = 550;
    private static final String[] ONGLETS = {"Images", "Vidéos"};

    private final TextPaint onglet, petit, vide, nom, menu;
    private final Paint voileVignette = Dessin.remplissage();
    private final Paint fondMenu = Dessin.remplissage();
    private final Paint fondOnglet = Dessin.remplissage();
    private final Paint attente = Dessin.remplissage();
    private final Paint bord = Dessin.trait();
    private final Paint marque = Dessin.remplissage();
    private final Paint coche = Dessin.trait();
    private final Path cheminCoche = new Path();
    private final RectF r = new RectF();

    private final ExecutorService fil = Executors.newSingleThreadExecutor(x -> new Thread(x, "vignettes"));
    private final Handler principal = new Handler(Looper.getMainLooper());
    private final Map<String, Vignette> vignettes = new HashMap<>();
    private final Map<String, Boolean> demandees = new HashMap<>();
    private int generation;

    private int ongletActif;
    private boolean surOnglets;
    private List<File> liste = new ArrayList<>();
    private final List<Ressort> focusR = new ArrayList<>();
    private int focus;
    private final Ressort defilement = new Ressort(0, 0.5f);
    private String nomChoisi;
    private Choix choix;

    /** Appui long sur OK : le choix « Supprimer ce fond » sur la vignette en focus. */
    private boolean okEnfonce, menuOuvert, okMenu;
    private final Ressort menuR = new Ressort(0, 0.002f);
    private final Runnable appuiLong = () -> {
        if (!okEnfonce || surOnglets || focus >= liste.size()) return;
        okEnfonce = false;
        menuOuvert = true;
        okMenu = false;
        menuR.cible = 1;
        lancer();
    };

    private static final class Vignette {
        final Bitmap image;
        final Paint peinture = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        final BitmapShader shader;
        final Matrix m = new Matrix();

        Vignette(Bitmap b) {
            image = b;
            shader = new BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            peinture.setShader(shader);
        }
    }

    PopupFonds(Context c, Typeface normal, Typeface semiGras) {
        super(c);
        onglet = texte(semiGras, 28);
        petit = texte(normal, 24);
        petit.setColor(Color.argb(150, 255, 255, 255));
        vide = texte(normal, 28);
        vide.setTextAlign(Paint.Align.CENTER);
        nom = texte(semiGras, 24);
        nom.setTextAlign(Paint.Align.CENTER);
        menu = texte(semiGras, 26);
        voileVignette.setColor(Color.BLACK);
        attente.setColor(Color.argb(20, 255, 255, 255));
        marque.setColor(Color.WHITE);
        coche.setColor(Color.rgb(18, 20, 28));
        coche.setStrokeCap(Paint.Cap.ROUND);
        coche.setStrokeJoin(Paint.Join.ROUND);
    }

    private static TextPaint texte(Typeface police, float taille) {
        TextPaint p = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        p.setTypeface(police);
        p.setTextSize(Echelle.px(taille));
        p.setColor(Color.WHITE);
        return p;
    }

    void setChoix(Choix c) {
        choix = c;
    }

    // ---------------------------------------------------------------- contenu

    @Override
    protected void avantOuverture() {
        File actuel = Fonds.choisi(getContext());
        nomChoisi = actuel == null ? null : actuel.getName();
        ongletActif = actuel != null && Fonds.estVideo(actuel) ? 1 : 0;
        remplir();
        focus = 0;
        if (actuel != null) {
            for (int i = 0; i < liste.size(); i++) if (liste.get(i).getName().equals(nomChoisi)) focus = i;
        }
        surOnglets = liste.isEmpty();
        fermerMenu(true);
        majFocus(true);
    }

    private void remplir() {
        liste = ongletActif == 0 ? Fonds.images(getContext()) : Fonds.videos(getContext());
        focusR.clear();
        for (int i = 0; i < liste.size(); i++) focusR.add(new Ressort(0, 0.001f));
    }

    private void majFocus(boolean sansAnimation) {
        for (int i = 0; i < focusR.size(); i++) {
            float cible = !surOnglets && i == focus ? 1 : 0;
            if (sansAnimation) focusR.get(i).fixer(cible);
            else focusR.get(i).cible = cible;
        }
        float d = cibleDefilement();
        if (sansAnimation) defilement.fixer(d);
        else defilement.cible = d;
        lancer();
    }

    @Override
    protected void apresFermeture() {
        removeCallbacks(appuiLong);
        okEnfonce = false;
        fermerMenu(true);
        generation++;
        vignettes.clear();
        demandees.clear();
    }

    // ---------------------------------------------------------------- vignettes

    private void demander(File f) {
        final String cle = f.getAbsolutePath() + "@" + f.lastModified();
        if (vignettes.containsKey(cle) || demandees.containsKey(cle)) return;
        demandees.put(cle, true);
        final int g = generation;
        final int w = Echelle.ipx(VIGNETTE_L * (1 + GRANDIT)), h = Echelle.ipx(VIGNETTE_H * (1 + GRANDIT));
        fil.execute(() -> {
            if (g != generation) return;
            Bitmap b = fabriquer(f, w, h);
            principal.post(() -> {
                if (g != generation) return;
                if (b != null) vignettes.put(cle, new Vignette(b));
                invalidate();
            });
        });
    }

    private Vignette vignette(File f) {
        return vignettes.get(f.getAbsolutePath() + "@" + f.lastModified());
    }

    /** Une vignette w×h recadrée au centre (comme le fond plein écran). */
    static Bitmap fabriquer(File f, int w, int h) {
        Bitmap brute = null;
        try {
            if (Fonds.estVideo(f)) {
                MediaMetadataRetriever mmr = new MediaMetadataRetriever();
                try {
                    mmr.setDataSource(f.getAbsolutePath());
                    brute = mmr.getScaledFrameAtTime(1_000_000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, w * 2, h * 2);
                    if (brute == null) brute = mmr.getFrameAtTime();
                } finally {
                    try {
                        mmr.release();
                    } catch (Exception ignore) {
                        // Déjà libéré.
                    }
                }
            } else {
                brute = ImageDecoder.decodeBitmap(ImageDecoder.createSource(f), (d, info, s) -> {
                    d.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                    int iw = info.getSize().getWidth(), ih = info.getSize().getHeight();
                    int ech = 1;
                    while (iw / (ech * 2) >= w && ih / (ech * 2) >= h) ech *= 2;
                    d.setTargetSampleSize(ech);
                });
            }
        } catch (Exception | OutOfMemoryError e) {
            return null;
        }
        if (brute == null) return null;
        Bitmap sortie = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        float k = Math.max((float) w / brute.getWidth(), (float) h / brute.getHeight());
        int sw = Math.round(w / k), sh = Math.round(h / k);
        int sx = (brute.getWidth() - sw) / 2, sy = (brute.getHeight() - sh) / 2;
        new Canvas(sortie).drawBitmap(brute, new Rect(sx, sy, sx + sw, sy + sh), new Rect(0, 0, w, h),
                new Paint(Paint.FILTER_BITMAP_FLAG));
        brute.recycle();
        return sortie;
    }

    // ---------------------------------------------------------------- mise en page

    @Override
    protected void placer(int largeur, int hauteur, RectF p) {
        float l = Echelle.px(LARGEUR);
        float x = (largeur - l) / 2f;
        p.set(x, Echelle.px(HAUT), x + l, Echelle.px(HAUT + HAUTEUR));
    }

    private float pasX() {
        return Echelle.px(VIGNETTE_L + ECART);
    }

    private float pasY() {
        return Echelle.px(VIGNETTE_H + ECART_Y);
    }

    private float hautGrille() {
        return Echelle.px(HAUT + ENTETE + 18);
    }

    private float hauteurVisible() {
        return Echelle.px(HAUTEUR - ENTETE - 18 - 30);
    }

    private float cibleDefilement() {
        if (liste.isEmpty()) return 0;
        int rangee = focus / COLONNES;
        int rangees = (liste.size() + COLONNES - 1) / COLONNES;
        float haut = rangee * pasY(), bas = haut + Echelle.px(VIGNETTE_H + NOM);
        float vis = hauteurVisible();
        float actuel = defilement.cible;
        if (bas > actuel + vis) actuel = bas - vis;
        if (haut < actuel) actuel = haut;
        float max = Math.max(0, rangees * pasY() - Echelle.px(ECART_Y) + Echelle.px(NOM) - vis);
        return Math.max(0, Math.min(actuel, max));
    }

    // ---------------------------------------------------------------- dessin

    @Override
    protected boolean dessinerContenu(Canvas c, float dt) {
        boolean bouge = defilement.avancer(dt, animationsReduites);
        bouge |= menuR.avancer(dt, animationsReduites);
        for (Ressort s : focusR) bouge |= s.avancer(dt, animationsReduites);

        // Onglets.
        float x = panneau.left + Echelle.px(44);
        float y = panneau.top + Echelle.px(44);
        float h = Echelle.px(60);
        for (int i = 0; i < ONGLETS.length; i++) {
            float w = onglet.measureText(ONGLETS[i]) + Echelle.px(64);
            r.set(x, y, x + w, y + h);
            boolean actif = i == ongletActif;
            boolean focusOnglet = surOnglets && actif;
            int fondA = focusOnglet ? 255 : actif ? 46 : 0;
            fondOnglet.setColor(Color.argb(fondA, 255, 255, 255));
            c.drawRoundRect(r, h / 2f, h / 2f, fondOnglet);
            onglet.setTextAlign(Paint.Align.CENTER);
            onglet.setColor(focusOnglet ? Color.rgb(18, 20, 28) : Color.argb(actif ? 255 : 140, 255, 255, 255));
            c.drawText(ONGLETS[i], r.centerX(), r.centerY() - (onglet.ascent() + onglet.descent()) / 2f, onglet);
            x += w + Echelle.px(16);
        }
        String compte = liste.size() + (ongletActif == 0 ? (liste.size() > 1 ? " images" : " image")
                : (liste.size() > 1 ? " vidéos" : " vidéo"));
        petit.setTextAlign(Paint.Align.RIGHT);
        c.drawText(compte, panneau.right - Echelle.px(44), y + h / 2f - (petit.ascent() + petit.descent()) / 2f, petit);

        if (liste.isEmpty()) {
            float cy = panneau.top + Echelle.px(ENTETE) + hauteurVisible() / 2f;
            c.drawText(ongletActif == 0 ? "Aucune image dans tes fonds" : "Aucune vidéo dans tes fonds",
                    panneau.centerX(), cy, vide);
            petit.setTextAlign(Paint.Align.CENTER);
            c.drawText("Paramètres → Réglages de l'accueil → Régler depuis un téléphone", panneau.centerX(), cy + Echelle.px(48), petit);
            return bouge;
        }

        // Grille de vignettes (coupée sous les onglets).
        float lv = Echelle.px(VIGNETTE_L), hv = Echelle.px(VIGNETTE_H);
        float largeurGrille = COLONNES * lv + (COLONNES - 1) * Echelle.px(ECART);
        float x0 = panneau.centerX() - largeurGrille / 2f;
        float y0 = hautGrille() - defilement.valeur;
        int sauve = c.save();
        c.clipRect(panneau.left, hautGrille() - Echelle.px(VIGNETTE_H * GRANDIT / 2f + 4), panneau.right,
                panneau.bottom);
        int focusDessine = -1;
        for (int i = 0; i < liste.size(); i++) {
            if (focusR.get(i).valeur > 0.01f) {
                focusDessine = i;
                continue;
            }
            dessinerVignette(c, i, x0, y0, lv, hv);
        }
        // Celles qui grandissent par-dessus les autres.
        for (int i = 0; i < liste.size(); i++) {
            if (focusR.get(i).valeur > 0.01f) dessinerVignette(c, i, x0, y0, lv, hv);
        }
        c.restoreToCount(sauve);
        return bouge || focusDessine >= 0 && !focusR.get(focusDessine).auRepos();
    }

    private void dessinerVignette(Canvas c, int i, float x0, float y0, float lv, float hv) {
        float px = x0 + (i % COLONNES) * pasX();
        float py = y0 + (i / COLONNES) * pasY();
        if (py + hv * 1.2f < panneau.top || py - hv * 0.2f > panneau.bottom) return;
        File f = liste.get(i);
        float t = Math.max(0, Math.min(1, focusR.get(i).valeur));
        float k = 1 + GRANDIT * focusR.get(i).valeur;
        float cx = px + lv / 2f, cy = py + hv / 2f;
        r.set(cx - lv * k / 2f, cy - hv * k / 2f, cx + lv * k / 2f, cy + hv * k / 2f);
        float ray = Echelle.px(RAYON) * k;

        Vignette v = vignette(f);
        if (v == null) {
            demander(f);
            c.drawRoundRect(r, ray, ray, attente);
        } else {
            float e = r.width() / v.image.getWidth();
            v.m.setScale(e, r.height() / v.image.getHeight());
            v.m.postTranslate(r.left, r.top);
            v.shader.setLocalMatrix(v.m);
            c.drawRoundRect(r, ray, ray, v.peinture);
        }
        if (t > 0.01f) {
            float ep = Echelle.px(4);
            bord.setStrokeWidth(ep);
            bord.setColor(Color.argb(Math.round(255 * t), 255, 255, 255));
            c.drawRoundRect(r.left + ep / 2f, r.top + ep / 2f, r.right - ep / 2f, r.bottom - ep / 2f,
                    ray - ep / 2f, ray - ep / 2f, bord);
        }
        if (f.getName().equals(nomChoisi)) {
            // Le fond actuel : une pastille blanche cochée en haut à droite.
            float rc = Echelle.px(16) * k;
            float mx = r.right - Echelle.px(14) * k - rc, my = r.top + Echelle.px(14) * k + rc;
            c.drawCircle(mx, my, rc, marque);
            coche.setStrokeWidth(Echelle.px(3.5f) * k);
            cheminCoche.reset();
            cheminCoche.moveTo(mx - rc * 0.45f, my + rc * 0.02f);
            cheminCoche.lineTo(mx - rc * 0.1f, my + rc * 0.38f);
            cheminCoche.lineTo(mx + rc * 0.48f, my - rc * 0.32f);
            c.drawPath(cheminCoche, coche);
        }
        if (t > 0.01f) {
            // Le nom du fichier (sans l'extension) sous la vignette en focus.
            String n = f.getName();
            int point = n.lastIndexOf('.');
            if (point > 0) n = n.substring(0, point);
            CharSequence court = TextUtils.ellipsize(n, nom, lv * (1 + GRANDIT), TextUtils.TruncateAt.MIDDLE);
            nom.setAlpha(Math.round(255 * t));
            c.drawText(court, 0, court.length(), cx, r.bottom + Echelle.px(14) - nom.ascent(), nom);
        }
        float m = Math.max(0, Math.min(1, menuR.valeur));
        if (i == focus && m > 0.01f) {
            // « Supprimer ce fond » posé sur la vignette, qui s'assombrit.
            voileVignette.setAlpha(Math.round(140 * m));
            c.drawRoundRect(r, ray, ray, voileVignette);
            String s = "Supprimer ce fond";
            float lp = menu.measureText(s) + Echelle.px(64), hp = Echelle.px(64);
            RectF p = new RectF(cx - lp / 2f, cy - hp / 2f, cx + lp / 2f, cy + hp / 2f);
            int sauve = c.save();
            c.scale(Dessin.mix(0.9f, 1f, m), Dessin.mix(0.9f, 1f, m), cx, cy);
            fondMenu.setAlpha(255);
            menu.setAlpha(255);
            c.saveLayerAlpha(p.left - 4, p.top - 4, p.right + 4, p.bottom + 4, Math.round(255 * m));
            pilule(c, p, s, 1f, fondMenu, menu);
            c.restoreToCount(sauve);
        }
    }

    // ---------------------------------------------------------------- supprimer

    private void fermerMenu(boolean sansAnimation) {
        menuOuvert = false;
        okMenu = false;
        if (sansAnimation) menuR.fixer(0);
        else menuR.cible = 0;
        lancer();
    }

    private void supprimer() {
        if (focus >= liste.size()) return;
        File f = liste.get(focus);
        boolean etaitChoisi = f.getName().equals(nomChoisi);
        File remplacant = null;
        if (focus + 1 < liste.size()) remplacant = liste.get(focus + 1);
        else if (focus > 0) remplacant = liste.get(focus - 1);
        String cle = f.getAbsolutePath() + "@" + f.lastModified();
        boolean ok;
        try {
            ok = f.delete();
        } catch (SecurityException e) {
            ok = false;
        }
        fermerMenu(true);
        if (!ok) {
            Toast.makeText(getContext(), "Impossible de supprimer ce fond", Toast.LENGTH_SHORT).show();
            return;
        }
        vignettes.remove(cle);
        demandees.remove(cle);
        remplir();
        if (focus >= liste.size()) focus = Math.max(0, liste.size() - 1);
        if (liste.isEmpty()) surOnglets = true;
        majFocus(true);
        if (etaitChoisi) {
            nomChoisi = remplacant == null ? null : remplacant.getName();
            if (choix != null) choix.fondSupprime(remplacant);
        }
        Toast.makeText(getContext(), "Fond supprimé", Toast.LENGTH_SHORT).show();
    }

    /** Retour ferme d'abord le choix « Supprimer ». */
    @Override
    boolean retour() {
        if (!menuOuvert) return false;
        fermerMenu(false);
        return true;
    }

    // ---------------------------------------------------------------- touches

    @Override
    boolean touche(KeyEvent e) {
        int code = e.getKeyCode();
        boolean appui = e.getAction() == KeyEvent.ACTION_DOWN;
        if (surOnglets) {
            switch (code) {
                case KeyEvent.KEYCODE_DPAD_LEFT:
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                    if (appui) {
                        int n = code == KeyEvent.KEYCODE_DPAD_LEFT ? 0 : 1;
                        if (n != ongletActif) {
                            ongletActif = n;
                            remplir();
                            focus = 0;
                            defilement.fixer(0);
                            majFocus(true);
                        }
                    }
                    return true;
                case KeyEvent.KEYCODE_DPAD_DOWN:
                    if (appui && !liste.isEmpty()) {
                        surOnglets = false;
                        majFocus(false);
                    }
                    return true;
                case KeyEvent.KEYCODE_DPAD_UP:
                    return true;
                default:
                    break;
            }
            if (Touches.estOk(code)) {
                if (appui && e.getRepeatCount() == 0 && !liste.isEmpty()) {
                    surOnglets = false;
                    majFocus(false);
                }
                return true;
            }
            return false;
        }

        if (menuOuvert) {
            if (Touches.estOk(code)) {
                if (appui && e.getRepeatCount() == 0) okMenu = true;
                else if (e.getAction() == KeyEvent.ACTION_UP && okMenu && !e.isCanceled()) supprimer();
                return true;
            }
            // Toute autre touche annule.
            if (appui) fermerMenu(false);
            return true;
        }

        int suivant = focus;
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_LEFT:
                if (appui && focus % COLONNES > 0) suivant = focus - 1;
                break;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                if (appui && focus % COLONNES < COLONNES - 1 && focus + 1 < liste.size()) suivant = focus + 1;
                break;
            case KeyEvent.KEYCODE_DPAD_UP:
                if (appui) {
                    if (focus < COLONNES) {
                        surOnglets = true;
                        majFocus(false);
                        return true;
                    }
                    suivant = focus - COLONNES;
                }
                break;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                if (appui) {
                    if (focus + COLONNES < liste.size()) suivant = focus + COLONNES;
                    else if (focus / COLONNES < (liste.size() - 1) / COLONNES) suivant = liste.size() - 1;
                }
                break;
            default:
                if (Touches.estOk(code)) {
                    // Appui court : choisir (au relâchement) ; appui long : le choix « Supprimer ».
                    if (appui && e.getRepeatCount() == 0) {
                        okEnfonce = true;
                        removeCallbacks(appuiLong);
                        postDelayed(appuiLong, APPUI_LONG);
                    } else if (e.getAction() == KeyEvent.ACTION_UP) {
                        removeCallbacks(appuiLong);
                        boolean court = okEnfonce && !e.isCanceled();
                        okEnfonce = false;
                        if (court && choix != null && focus < liste.size()) {
                            File f = liste.get(focus);
                            nomChoisi = f.getName();
                            invalidate();
                            choix.choisi(f);
                        }
                    }
                    return true;
                }
                return false;
        }
        if (suivant != focus) {
            focus = suivant;
            majFocus(false);
        }
        return true;
    }
}
