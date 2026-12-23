package io.github.choulio0.tvaccueil;

import android.service.notification.NotificationListenerService;

/**
 * Ne lit aucune notification. Android ne laisse commander le lecteur d'une autre appli (Disney+, Spotify…)
 * qu'à une appli qui a « l'accès aux notifications » : ce service vide sert seulement à ça (voir {@link Media}).
 * Autorisé une fois par adb (tvac : cmd notification allow_listener).
 */
public final class EcouteMedia extends NotificationListenerService {
}
