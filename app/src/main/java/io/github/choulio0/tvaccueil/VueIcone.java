package io.github.choulio0.tvaccueil;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import android.view.View;

/** Une icône blanche (dessin vectoriel) avec ses ombres. Les ombres débordent : le parent ne doit pas couper. */
final class VueIcone extends View {
    private final int cote;
    private final Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
    private int id;
    private Ombre.Cuite cuite;

    VueIcone(Context c, int cote) {
        super(c);
        this.cote = cote;
        setFocusable(false);
    }

    void setIcone(int id) {
        if (id == this.id) return;
        this.id = id;
        cuite = null;
        if (id != 0) {
            final Drawable d = getContext().getDrawable(id);
            if (d != null) {
                cuite = Ombre.cuire(cote, cote, (c, n) -> {
                    d.setBounds(0, 0, n, n);
                    d.draw(c);
                });
            }
        }
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        if (cuite != null) cuite.dessiner(c, (getWidth() - cote) / 2f, (getHeight() - cote) / 2f, p);
    }

    /** Le trait vertical entre l'heure et la météo (2×88 px, blanc à 35 %), avec ses ombres. */
    static final class Trait extends View {
        private final Paint large = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint serre = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint blanc = new Paint(Paint.ANTI_ALIAS_FLAG);

        Trait(Context c) {
            super(c);
            setFocusable(false);
            int noir = Color.argb(1, 0, 0, 0);
            large.setColor(noir);
            serre.setColor(noir);
            Ombre.large(large, 40, 0.8f);
            Ombre.serree(serre, 1f);
            blanc.setColor(Color.argb(89, 255, 255, 255));
        }

        @Override
        protected void onDraw(Canvas c) {
            c.drawRect(0, 0, getWidth(), getHeight(), large);
            c.drawRect(0, 0, getWidth(), getHeight(), serre);
            c.drawRect(0, 0, getWidth(), getHeight(), blanc);
        }
    }
}
