package io.github.choulio0.tvaccueil;

import android.content.Context;
import android.content.Intent;
import android.media.tv.TvContract;
import android.media.tv.TvInputInfo;
import android.media.tv.TvInputManager;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Les entrées HDMI (et AV…) de la TV, pour la popup Sources et pour l'appli Télécommande (GET /sources).
 * Un appareil HDMI-CEC prend le nom qu'il se donne (« PlayStation 5 »), une entrée renommée dans la TV garde ce
 * nom, sinon « HDMI 2 ». Les ports d'abord (HDMI par numéro), chacun remplacé par les appareils branchés dessus.
 * Pas de ligne TV (antenne).
 */
final class Sources {
    static final String VOIR_ENTREES = "com.android.tv.action.VIEW_INPUTS";

    static final class Entree {
        String id, parent, nom, port;
        boolean hdmi, branche, veille;

        /** « Branché », « Rien de branché »… précédé du port s'il diffère du nom. */
        String detail() {
            String etat = !branche ? "Rien de branché" : veille ? "Branché, en veille" : "Branché";
            return port.isEmpty() || port.equalsIgnoreCase(nom) ? etat : port + " · " + etat;
        }

        String titre() {
            return nom.isEmpty() ? port : nom;
        }
    }

    private Sources() {
    }

    /** Les entrées dans l'ordre de la popup (vide si la TV ne donne pas la liste). */
    static List<Entree> lister(Context c) {
        List<Entree> toutes = new ArrayList<>();
        try {
            TvInputManager tim = c.getSystemService(TvInputManager.class);
            if (tim != null) {
                for (TvInputInfo info : tim.getTvInputList()) {
                    if (!info.isPassthroughInput() || info.isHidden(c)) continue;
                    Entree e = new Entree();
                    e.id = info.getId();
                    e.parent = info.getParentId();
                    CharSequence label = info.loadLabel(c);
                    CharSequence perso = info.loadCustomLabel(c);
                    e.port = label == null ? "" : label.toString();
                    e.nom = perso != null && perso.length() > 0 ? perso.toString() : e.port;
                    e.hdmi = info.getType() == TvInputInfo.TYPE_HDMI;
                    int etat = tim.getInputState(e.id);
                    e.branche = etat != TvInputManager.INPUT_STATE_DISCONNECTED;
                    e.veille = etat == TvInputManager.INPUT_STATE_CONNECTED_STANDBY;
                    toutes.add(e);
                }
            }
        } catch (RuntimeException ignore) {
            // Pas de liste des entrées.
        }

        List<Entree> ports = new ArrayList<>();
        for (Entree e : toutes) if (e.parent == null) ports.add(e);
        ports.sort((a, b) -> {
            if (a.hdmi != b.hdmi) return a.hdmi ? -1 : 1;
            int pa = numero(a.port), pb = numero(b.port);
            if (pa != pb) return Integer.compare(pa, pb);
            return a.nom.compareToIgnoreCase(b.nom);
        });
        List<Entree> resultat = new ArrayList<>();
        for (Entree port : ports) {
            boolean appareil = false;
            for (Entree d : toutes) {
                if (!port.id.equals(d.parent)) continue;
                appareil = true;
                d.port = port.port;
                d.branche = true;
                resultat.add(d);
            }
            if (!appareil) resultat.add(port);
        }
        return resultat;
    }

    /** L'intention qui passe la TV sur cette entrée. */
    static Intent intention(String id) {
        return new Intent(Intent.ACTION_VIEW, TvContract.buildChannelUriForPassthroughInput(id))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }

    /** Vrai si cette entrée existe sur la TV. */
    static boolean existe(Context c, String id) {
        if (id == null) return false;
        for (Entree e : lister(c)) if (id.equals(e.id)) return true;
        return false;
    }

    /** 2 pour « HDMI 2 » ou « HDMI2 » ; très grand sans numéro. */
    private static int numero(String label) {
        String chiffres = label.toLowerCase(Locale.ROOT).replaceAll("[^0-9]", "");
        if (chiffres.isEmpty()) return Integer.MAX_VALUE;
        try {
            return Integer.parseInt(chiffres.length() > 3 ? chiffres.substring(0, 3) : chiffres);
        } catch (NumberFormatException e) {
            return Integer.MAX_VALUE;
        }
    }
}
