package io.github.choulio0.tvaccueil;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.KeyEvent;
import android.view.View;

/**
 * La popup « Connecter un appareil » : le code à 4 chiffres à taper dans l'appli Télécommande.
 * C'est une activité transparente dans sa propre tâche : elle s'ouvre par-dessus n'importe quelle appli
 * (Netflix…) et, une fois fermée, on retrouve l'appli d'avant. Retour = refuser.
 */
public final class CodeAppareil extends Activity {
    private static final Handler principal = new Handler(Looper.getMainLooper());
    private static CodeAppareil ouverte;

    private VueCode vue;
    private final Runnable tropTard = this::refuser;

    static void montrer(Context c, String code, String nom) {
        Intent i = new Intent(c, CodeAppareil.class)
                .putExtra("code", code)
                .putExtra("nom", nom)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        try {
            ServiceVolume.pourLancer(c).startActivity(i);
        } catch (RuntimeException e) {
            Log.w(Serveur.JOURNAL, "popup du code refusée", e);
        }
    }

    /** Le bon code a été tapé : « Appareil connecté », puis la popup se ferme. */
    static void reussi() {
        principal.post(() -> {
            if (ouverte == null) return;
            ouverte.vue.reussi = true;
            ouverte.vue.invalidate();
            CodeAppareil a = ouverte;
            principal.postDelayed(a::finish, 1500);
        });
    }

    static void fermer() {
        principal.post(() -> {
            if (ouverte != null) ouverte.finish();
        });
    }

    @Override
    protected void onCreate(Bundle etat) {
        super.onCreate(etat);
        Echelle.initialiser(this);
        vue = new VueCode(this);
        setContentView(vue);
        lire(getIntent());
        ouverte = this;
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        lire(intent);
    }

    private void lire(Intent i) {
        String code = i.getStringExtra("code");
        vue.code = code == null ? "" : code;
        vue.reussi = false;
        vue.invalidate();
        principal.removeCallbacks(tropTard);
        principal.postDelayed(tropTard, 3 * 60 * 1000L);
    }

    private void refuser() {
        Appareils.refuser();
        finish();
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            refuser();
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    protected void onDestroy() {
        principal.removeCallbacks(tropTard);
        if (ouverte == this) ouverte = null;
        super.onDestroy();
    }

    /** Le dessin de la maquette : voile, carte de 820 px, 4 cases de 124×152, chiffres de 96 px. */
    private static final class VueCode extends View {
        String code = "";
        boolean reussi;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Typeface normal, semiGras;
        private final RectF r = new RectF();

        VueCode(Context c) {
            super(c);
            normal = police(c, R.font.inter_regular, Typeface.DEFAULT);
            semiGras = police(c, R.font.inter_semibold, Typeface.DEFAULT_BOLD);
        }

        private static Typeface police(Context c, int id, Typeface secours) {
            try {
                Typeface t = c.getResources().getFont(id);
                return t != null ? t : secours;
            } catch (RuntimeException e) {
                return secours;
            }
        }

        @Override
        protected void onDraw(Canvas c) {
            float f = Echelle.f;
            int w = getWidth(), h = getHeight();
            c.drawColor(0x80080A10);

            float largeur = 820 * f, marge = 56 * f;
            float hTitre = 48 * f, hSous = 36 * f, hCases = 152 * f, hBas = 32 * f, hIcone = 64 * f;
            float hauteur = reussi
                    ? marge + hIcone + 36 * f + hTitre + marge
                    : marge + hIcone + 36 * f + hTitre + 14 * f + hSous + 36 * f + hCases + 36 * f + hBas + marge;
            float x0 = (w - largeur) / 2f, y0 = (h - hauteur) / 2f;

            // Carte : rgba(18,20,28,0.96), bord blanc 10 %, coins de 32 px.
            r.set(x0, y0, x0 + largeur, y0 + hauteur);
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xF512141C);
            c.drawRoundRect(r, 32 * f, 32 * f, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1, f));
            p.setColor(0x1AFFFFFF);
            c.drawRoundRect(r, 32 * f, 32 * f, p);

            float cx = w / 2f;
            float y = y0 + marge;
            icone(c, cx, y + hIcone / 2f, hIcone, f);
            y += hIcone + 36 * f;

            p.setStyle(Paint.Style.FILL);
            p.setTextAlign(Paint.Align.CENTER);
            p.setColor(0xFFFFFFFF);
            p.setTypeface(semiGras);
            p.setTextSize(40 * f);
            p.setLetterSpacing(-0.01f);
            c.drawText(reussi ? "Appareil connecté" : "Connecter un appareil", cx, ligne(y, hTitre), p);
            p.setLetterSpacing(0);
            if (reussi) return;
            y += hTitre + 14 * f;

            p.setTypeface(normal);
            p.setTextSize(28 * f);
            p.setColor(0xFFC9CCD6);
            c.drawText("Tape ce code dans l'appli Télécommande.", cx, ligne(y, hSous), p);
            y += hSous + 36 * f;

            float caseL = 124 * f, ecart = 20 * f;
            float xc = cx - (4 * caseL + 3 * ecart) / 2f;
            for (int i = 0; i < 4; i++) {
                r.set(xc, y, xc + caseL, y + hCases);
                p.setStyle(Paint.Style.FILL);
                p.setColor(0x12FFFFFF);
                c.drawRoundRect(r, 24 * f, 24 * f, p);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(1.5f * f);
                p.setColor(0x29FFFFFF);
                c.drawRoundRect(r, 24 * f, 24 * f, p);
                p.setStyle(Paint.Style.FILL);
                p.setColor(0xFFFFFFFF);
                p.setTypeface(semiGras);
                p.setTextSize(96 * f);
                p.setFontFeatureSettings("tnum");
                String chiffre = i < code.length() ? String.valueOf(code.charAt(i)) : "";
                c.drawText(chiffre, xc + caseL / 2f, ligne(y, hCases), p);
                p.setFontFeatureSettings(null);
                xc += caseL + ecart;
            }
            y += hCases + 36 * f;

            p.setTypeface(normal);
            p.setTextSize(24 * f);
            p.setColor(0xFFB9BDC9);
            c.drawText("Seulement la première fois · Retour pour refuser", cx, ligne(y, hBas), p);
        }

        /** La ligne de base qui centre le texte courant dans une bande [haut, haut + hauteur]. */
        private float ligne(float haut, float hauteur) {
            Paint.FontMetrics m = p.getFontMetrics();
            return haut + hauteur / 2f - (m.ascent + m.descent) / 2f;
        }

        /** Une petite télécommande (ou une coche quand c'est réussi), trait blanc. */
        private void icone(Canvas c, float cx, float cy, float taille, float f) {
            float k = taille / 24f;
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1.7f * k);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
            p.setColor(0xFFFFFFFF);
            float x = cx - 12 * k, y = cy - 12 * k;
            if (reussi) {
                c.drawCircle(cx, cy, 10 * k, p);
                c.drawLine(x + 7.5f * k, y + 12.5f * k, x + 10.5f * k, y + 15.5f * k, p);
                c.drawLine(x + 10.5f * k, y + 15.5f * k, x + 16.5f * k, y + 9f * k, p);
                return;
            }
            r.set(x + 7 * k, y + 2 * k, x + 17 * k, y + 22 * k);
            c.drawRoundRect(r, 3 * k, 3 * k, p);
            c.drawCircle(x + 12 * k, y + 8 * k, 2 * k, p);
            c.drawLine(x + 10 * k, y + 14 * k, x + 14 * k, y + 14 * k, p);
            c.drawLine(x + 10 * k, y + 17 * k, x + 14 * k, y + 17 * k, p);
        }
    }
}
