package io.github.choulio0.tvaccueil;

import android.service.dreams.DreamService;

/**
 * L'économiseur d'écran de la TV : lancé par la TV après 5 minutes sans toucher (réglé par tvac), aussi par-dessus
 * une appli en pause, jamais pendant qu'une vidéo joue. N'importe quelle touche le ferme.
 */
public final class Veille extends DreamService {
    private VueVeille vue;

    @Override
    public void onAttachedToWindow() {
        super.onAttachedToWindow();
        setInteractive(false);
        setFullscreen(true);
        setScreenBright(true);
        vue = new VueVeille(this);
        setContentView(vue);
    }

    @Override
    public void onDreamingStarted() {
        super.onDreamingStarted();
        if (vue != null) vue.demarrer();
    }

    @Override
    public void onDreamingStopped() {
        super.onDreamingStopped();
        if (vue != null) vue.arreter();
    }
}
