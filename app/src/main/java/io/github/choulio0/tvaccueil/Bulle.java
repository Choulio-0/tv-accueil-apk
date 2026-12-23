package io.github.choulio0.tvaccueil;

import android.content.Context;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Un petit message en bas de l'écran pendant 4 s, même par-dessus une autre appli (fenêtre du service
 * d'accessibilité). Sans le service : simple message Android (Toast).
 */
final class Bulle {
    private static final Handler principal = new Handler(Looper.getMainLooper());
    private static TextView vue;
    private static WindowManager fenetres;
    private static final Runnable retirer = Bulle::retirer;

    private Bulle() {
    }

    static void montrer(Context c, String texte) {
        Context app = c.getApplicationContext();
        principal.post(() -> afficher(app, texte));
    }

    private static void afficher(Context app, String texte) {
        ServiceVolume s = ServiceVolume.instance;
        if (s == null) {
            Toast.makeText(app, texte, Toast.LENGTH_LONG).show();
            return;
        }
        retirer();
        Echelle.initialiser(s);
        float f = Echelle.f;
        TextView t = new TextView(s);
        t.setText(texte);
        t.setTextColor(0xFFFFFFFF);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, 28 * f);
        try {
            t.setTypeface(s.getResources().getFont(R.font.inter_regular));
        } catch (RuntimeException e) {
            t.setTypeface(Typeface.DEFAULT);
        }
        t.setMaxWidth(Math.round(1200 * f));
        t.setGravity(Gravity.CENTER);
        int ph = Math.round(36 * f), pv = Math.round(20 * f);
        t.setPadding(ph, pv, ph, pv);
        GradientDrawable fond = new GradientDrawable();
        fond.setColor(0xF212141C);
        fond.setCornerRadius(32 * f);
        fond.setStroke(Math.max(1, Math.round(f)), 0x1AFFFFFF);
        t.setBackground(fond);

        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        lp.y = Math.round(72 * f);
        lp.setTitle("Message");
        try {
            fenetres = s.getSystemService(WindowManager.class);
            fenetres.addView(t, lp);
            vue = t;
            principal.postDelayed(retirer, 4000);
        } catch (RuntimeException e) {
            vue = null;
            Toast.makeText(app, texte, Toast.LENGTH_LONG).show();
        }
    }

    private static void retirer() {
        principal.removeCallbacks(retirer);
        if (vue == null) return;
        try {
            fenetres.removeView(vue);
        } catch (RuntimeException ignore) {
            // Déjà retirée.
        }
        vue = null;
    }
}
