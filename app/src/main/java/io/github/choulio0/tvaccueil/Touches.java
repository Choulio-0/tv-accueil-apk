package io.github.choulio0.tvaccueil;

import android.view.KeyEvent;

/** Les touches de la télécommande qu'on traite pareil. */
final class Touches {
    private Touches() {
    }

    static boolean estOk(int code) {
        return code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER
                || code == KeyEvent.KEYCODE_NUMPAD_ENTER || code == KeyEvent.KEYCODE_BUTTON_A;
    }

    static boolean estRetour(int code) {
        return code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_ESCAPE || code == KeyEvent.KEYCODE_BUTTON_B;
    }
}
