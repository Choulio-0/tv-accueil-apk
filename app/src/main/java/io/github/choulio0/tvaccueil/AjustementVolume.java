package io.github.choulio0.tvaccueil;

import android.content.Context;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/** Réglage de la place et de la taille de la barre de volume, à la croix, pour la poser sur celle de la TV. */
final class AjustementVolume {
    private final Context ctx;
    private final Volume volume;
    private final Handler principal = new Handler(Looper.getMainLooper());
    private final LinearLayout aide;
    private final TextView titre, texte;
    private boolean actif, taille;
    /** La barre de la TV reste affichée pendant le réglage. */
    private final Runnable barreTv = new Runnable() {
        @Override
        public void run() {
            if (!actif) return;
            volume.montrerBarreTv();
            principal.postDelayed(this, 2000);
        }
    };

    /** Ajoute l'aide (cachée) au centre de l'écran. */
    AjustementVolume(Context c, Volume volume, FrameLayout racine, Typeface normal, Typeface semiGras) {
        ctx = c;
        this.volume = volume;
        aide = new LinearLayout(c);
        aide.setOrientation(LinearLayout.VERTICAL);
        aide.setGravity(Gravity.CENTER_HORIZONTAL);
        MainActivity.sansCoupe(aide);
        titre = new TexteOmbre(c, semiGras, 44);
        aide.addView(titre, new LinearLayout.LayoutParams(-2, -2));
        texte = new TexteOmbre(c, normal, 28);
        LinearLayout.LayoutParams la = new LinearLayout.LayoutParams(-2, -2);
        la.topMargin = Echelle.ipx(14);
        aide.addView(texte, la);
        aide.setVisibility(View.GONE);
        racine.addView(aide, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
    }

    boolean actif() {
        return actif;
    }

    /** Commence le réglage (la popup ouverte se ferme), ou dit de lancer tvac si le service n'est pas actif. */
    void commencer(VuePopup popup) {
        ServiceVolume s = ServiceVolume.instance;
        if (s == null) {
            Toast.makeText(ctx, "La barre de volume n'est pas activée : lance tvac depuis la tablette",
                    Toast.LENGTH_LONG).show();
            return;
        }
        if (popup != null) popup.fermer();
        actif = true;
        taille = false;
        majAide();
        aide.setVisibility(View.VISIBLE);
        s.apercu(true);
        principal.removeCallbacks(barreTv);
        principal.postDelayed(barreTv, 2000);
    }

    void finir() {
        if (!actif) return;
        actif = false;
        principal.removeCallbacks(barreTv);
        aide.setVisibility(View.GONE);
        ServiceVolume s = ServiceVolume.instance;
        if (s != null) s.apercu(false);
        Toast.makeText(ctx, "Barre de volume enregistrée", Toast.LENGTH_SHORT).show();
    }

    private void majAide() {
        titre.setText(taille ? "Taille de la barre de volume" : "Place de la barre de volume");
        texte.setText(taille
                ? "Flèches : plus large, plus haute  ·  OK : place  ·  Retour : terminer"
                : "Flèches : la poser sur celle de la TV  ·  OK : taille  ·  Retour : terminer");
    }

    /** Toutes les touches sauf le volume pendant le réglage : flèches = place ou taille, OK = l'autre, Retour = fin. */
    void touche(KeyEvent e, int code, boolean appui, boolean premier, boolean relache) {
        int dx = 0, dy = 0;
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_LEFT:
                dx = -1;
                break;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                dx = 1;
                break;
            case KeyEvent.KEYCODE_DPAD_UP:
                dy = -1;
                break;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                dy = 1;
                break;
            default:
                break;
        }
        if (dx != 0 || dy != 0) {
            if (!appui) return;
            // Maintenu : on va plus vite.
            int pas = e.getRepeatCount() > 6 ? 12 : 4;
            int[] v = Reglages.volume(ctx);
            if (taille) {
                v[0] += 2 * dx * pas;
                v[1] -= 2 * dy * pas;
            } else {
                v[2] -= dx * pas;
                v[3] += dy * pas;
            }
            Reglages.setVolume(ctx, v);
            ServiceVolume s = ServiceVolume.instance;
            if (s != null) {
                s.appliquerReglages();
                s.apercu(true);
            }
            return;
        }
        if (Touches.estOk(code)) {
            if (premier) {
                taille = !taille;
                majAide();
            }
            return;
        }
        if (Touches.estRetour(code) && relache) finir();
    }
}
