package io.github.choulio0.tvaccueil;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;

/** Les pictogrammes dessinés en code (ceux qui changent : le Wi-Fi et ses barres). */
final class Pictos {
    private Pictos() {
    }

    /**
     * L'éventail Wi-Fi dans le carré (x, y, côté). barres : 0 à 3. Barré quand il n'est pas connecté.
     * alpha : opacité générale (0 à 255).
     */
    static void wifi(Canvas c, float x, float y, float cote, boolean connecte, int barres, int alpha) {
        float u = cote / 24f;
        float cx = x + cote / 2f, cy = y + 19.5f * u;
        Paint arc = new Paint(Paint.ANTI_ALIAS_FLAG);
        arc.setStyle(Paint.Style.STROKE);
        arc.setStrokeCap(Paint.Cap.ROUND);
        arc.setStrokeWidth(2.3f * u);
        int allume = Color.argb(alpha, 255, 255, 255);
        int eteint = Color.argb(Math.round(alpha * 0.3f), 255, 255, 255);
        RectF r = new RectF();
        float[] rayons = {5.2f, 10.2f, 15.2f};
        for (int i = 0; i < 3; i++) {
            float ray = rayons[i] * u;
            r.set(cx - ray, cy - ray, cx + ray, cy + ray);
            arc.setColor(connecte && barres > i ? allume : eteint);
            c.drawArc(r, 225, 90, false, arc);
        }
        Paint point = new Paint(Paint.ANTI_ALIAS_FLAG);
        point.setColor(connecte ? allume : eteint);
        c.drawCircle(cx, cy, 1.9f * u, point);
        if (!connecte) {
            arc.setColor(allume);
            c.drawLine(cx - 9 * u, cy - 15 * u, cx + 9 * u, cy + 1.5f * u, arc);
        }
    }
}
