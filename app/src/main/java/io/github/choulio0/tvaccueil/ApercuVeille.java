package io.github.choulio0.tvaccueil;

import android.app.Activity;
import android.os.Bundle;
import android.view.KeyEvent;

/**
 * Le même écran de veille, ouvert par l'accueil : bouton « Voir l'écran de veille » des réglages, ou après
 * 5 minutes sans toucher sur l'accueil si la TV n'a pas lancé son économiseur d'écran. N'importe quelle touche
 * pour sortir.
 */
public final class ApercuVeille extends Activity {
    private VueVeille vue;
    /** La touche qui a ouvert l'aperçu se relâche ici : on ne ferme que sur une touche appuyée ici. */
    private boolean appuiVu;

    @Override
    protected void onCreate(Bundle etat) {
        super.onCreate(etat);
        vue = new VueVeille(this);
        setContentView(vue);
        PleinEcran.mettre(getWindow());
    }

    @Override
    protected void onStart() {
        super.onStart();
        vue.demarrer();
    }

    @Override
    protected void onStop() {
        super.onStop();
        vue.arreter();
        finish();
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        // Le volume reste le volume ; tout le reste ferme la veille.
        if (Volume.estTouche(e.getKeyCode())) return super.dispatchKeyEvent(e);
        if (e.getAction() == KeyEvent.ACTION_DOWN) appuiVu = true;
        else if (e.getAction() == KeyEvent.ACTION_UP && appuiVu) finish();
        return true;
    }
}
