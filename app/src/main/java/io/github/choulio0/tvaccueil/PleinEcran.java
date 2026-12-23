package io.github.choulio0.tvaccueil;

import android.app.Activity;
import android.graphics.Point;
import android.graphics.Rect;
import android.os.Build;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;

/** Le plein écran et la taille de l'écran, avec l'ancienne façon de faire pour Android 9 et 10. */
final class PleinEcran {
    private PleinEcran() {
    }

    @SuppressWarnings("deprecation")
    static void mettre(Window w) {
        if (Build.VERSION.SDK_INT < 30) {
            w.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
            return;
        }
        w.setDecorFitsSystemWindows(false);
        WindowInsetsController c = w.getInsetsController();
        if (c == null) return;
        c.hide(WindowInsets.Type.systemBars());
        c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
    }

    @SuppressWarnings("deprecation")
    static Rect taille(Activity a) {
        if (Build.VERSION.SDK_INT >= 30) return a.getWindowManager().getCurrentWindowMetrics().getBounds();
        Point p = new Point();
        a.getWindowManager().getDefaultDisplay().getRealSize(p);
        return new Rect(0, 0, p.x, p.y);
    }
}
