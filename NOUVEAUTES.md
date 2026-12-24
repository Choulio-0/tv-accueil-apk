# Les nouveautés de TV Accueil

Ce qui change à chaque version, la plus récente en haut. Le journal commence à la version 92.

- **Tu utilises l'accueil tel quel ?** Sur la TV : **Réglages de l'accueil** → **Mettre à jour l'accueil**.
- **Tu as ta propre version (« fork ») ?** Dis à ton Claude : « Récupère les nouveautés de Choulio-0/tv-accueil-apk sans perdre mes changements. » Il lit cette page et te dit ce qu'il y a de nouveau avant de changer ta version.

Les numéros sont ceux des versions d'ici. Ta copie a les siens, qui n'ont rien à voir.

## Version 113 (Joyeuses Fêtes) : 24/12/2026

**Nouveau**

- **Le décor des fêtes est plus fluide** : la neige, le traîneau et les feux d'artifice avancent de façon régulière, et on passe plus vite d'une appli à l'autre. Rien ne change à l'écran, à part ça.

**À faire après la mise à jour** : rien. Si ça saccade encore : Réglages de l'accueil → « Décorations des fêtes » → Jamais.

**Pour ton Claude**

- Fichiers changés : `VueFete`, `Habillage`, `MainActivity`, `VueVeille`, `outils/tests/app/Essais.java`.
- `VueFete.Rythme` choisit l'attente entre deux images (30 par seconde, 20 si la TV ne suit pas).
- `Habillage.poser` garde chaque morceau de l'habit en image : pour changer un dessin, changer `neige`, `guirlande`, `peindreSucre`, `etoile`, `bonnet` ou `cone`, pas `poser`.
- Pendant les fêtes, l'heure (`colonne`) et la rangée du haut sont gardées en image, comme le dock : ce qui dépasse de leur vue est coupé.

## Version 111 (Joyeuses Fêtes) : 24/12/2026

**Nouveau**

- **La météo a sa fenêtre** : le bouton Météo de la rangée du haut montre le temps maintenant, le ressenti, le vent, et 6 jours de prévisions avec le risque de pluie. Avant, il ouvrait l'appli Weather.
- **La fenêtre Wi-Fi est refaite**, avec **Mesurer la vitesse** d'Internet (10 Mo au plus, seulement quand on appuie).
- **La page « Régler depuis un téléphone » en fait plus** : choisir la ville de la météo, ajouter, ouvrir, renommer, ranger et supprimer **Mes liens** (l'appli Télécommande n'est plus nécessaire pour ça), et renommer un fond d'écran.

**À faire après la mise à jour** : choisir ta ville. Réglages de l'accueil → **Régler depuis un téléphone**, puis « La ville de la météo ». Sans ça, la température continue de venir de Weather, sans les prévisions.

**Pour ton Claude**

- Nouveaux fichiers : `Previsions` (lit la réponse d'Open-Meteo), `PopupMeteo`, `Vitesse` (la mesure, chez Cloudflare).
- Fichiers changés : `MainActivity`, `Maj`, `Meteo`, `PopupLiens`, `PopupListe`, `PopupWifi`, `Reglages`, `ServeurWeb`, `Textes`, `AndroidManifest.xml`, `res/raw/telephone.html`, `outils/tests/app/Essais.java`.
- L'accueil va maintenant sur Internet tout seul dans un cas : la météo, et seulement si une ville est choisie. Sans ville, rien ne change.
- `PopupListe` a `hauteurLibre()` et `dessinerLibre()` pour un dessin à soi sous le sous-titre ; `PopupWifi` utilise des lignes au lieu de boutons.
- Nouvelles routes de la page web, toutes avec le code affiché sur la TV : `/web/renommer`, `/web/liens`, `/web/ouvrir`, `/web/ville`. Conflit possible dans `telephone.html` si la personne a changé la page.

## Version 107 (Joyeuses Fêtes) : 24/12/2026

**Nouveau**

- **La barre de volume garde son décor des fêtes partout**, même par-dessus YouTube ou Netflix : la neige à Noël, le bord doré et les étoiles au Nouvel An. Avant, c'était seulement sur l'accueil.

**À faire après la mise à jour** : rien.

**Pour ton Claude**

- Fichiers changés : `VueVolume`, `Habillage`, `MainActivity`, `Dessin`, `PopupReglages`, `Reglages`, `TexteOmbre`, `VueAnimee`, `VueBibliotheque`, `VueDock`, `VueHaut`, `VuePopup`, `VueQui`, `VueVeille`, `outils/tests/app/Essais.java`.
- `Habillage.surAccueil` n'existe plus : `VueVolume.montrer` lit la fête du jour elle-même.
- Dans les autres fichiers, rien ne change à l'écran : ce qui sert aux fêtes est marqué `// FETES` (une ligne) ou `// FETES {` … `// FETES }` (un bloc), pour être retiré facilement en janvier. En cas de conflit, garde ces marques.

## Version 104 (Joyeuses Fêtes) : 24/12/2026

**Nouveau**

- **Le décor des fêtes est plus léger** : moins de flocons, de paillettes et d'étincelles, pour que l'accueil saccade moins, surtout avec une vidéo en fond d'écran.
- La petite neige qui partait des icônes quand on se déplaçait est retirée.

**À faire après la mise à jour** : rien. Si ça saccade encore : Réglages de l'accueil → « Décorations des fêtes » → Jamais.

**Pour ton Claude**

- Fichiers changés : `VueFete`, `VueDock`, `MainActivity`.
- `VueDock.Ecouteur.focusArrive` et `VueFete.secouer` n'existent plus.

## Version 101 (Joyeuses Fêtes) : 24/12/2026

**Nouveau**

- **Les versions ont un nom** : celle-ci s'appelle « Joyeuses Fêtes ». Il s'affiche sur la TV dans Réglages de l'accueil → « Mettre à jour l'accueil », et les prochaines fois aussi pendant le téléchargement.

**À faire après la mise à jour** : rien. Les décorations de Noël et du Nouvel An (version 97) sont dedans et se lancent toutes seules.

**Pour ton Claude**

- Fichiers changés : `Maj`, `Textes`, `AndroidManifest.xml`, `app/build.gradle.kts`, `outils/tests/app/Essais.java`.
- Dans un fork, les versions gardent seulement leur numéro. Pour leur donner un nom : `"-Pnom=…"` dans la commande Gradle de `construire-apk.yml`, et le titre de la version sous la forme `Version 12 (Nom)`.

## Version 97 (23/12/2026)

**Nouveau**

- **L'accueil fête Noël**, les 24 et 25 décembre 2026 : la neige tombe, le traîneau du Père Noël passe, les applis sont enneigées avec une guirlande, et celle choisie porte un bonnet.
- **Et le Nouvel An**, du 31 décembre à 6 h au 1er janvier à midi : feux d'artifice, applis dorées, le temps qui reste à côté de la date, un compte à rebours au milieu de l'écran la dernière minute, puis « Bonne année 2027 ».
- **Partout sur l'accueil** : rangée du haut, fenêtres, « Qui regarde ? », Toutes les applis, heure, barre de volume, et une guirlande en haut de l'écran. Le décor est aussi sur l'écran de veille. Après les fêtes, tout redevient normal tout seul.
- Pour l'essayer avant, ou ne pas en vouloir : Réglages de l'accueil → « Décorations des fêtes ».

**À faire après la mise à jour** : rien.

**Pour ton Claude**

- Nouveaux fichiers : `Fete` (dates, textes, essai), `Habillage` (tuiles, fenêtres, chapeaux, guirlandes), `VueFete` (neige, traîneau, feux d'artifice, compte à rebours).
- Fichiers changés : `MainActivity`, `VueDock`, `Dessin`, `VueVeille`, `PopupReglages`, `Reglages`, `Textes`, `VueAnimee`, `VueBibliotheque`, `VueHaut`, `VuePopup`, `VueQui`, `VueVolume`, `TexteOmbre`, et `outils/tests/app/Essais.java`.
- `PopupReglages` : une ligne de plus, à la fin (les numéros des autres ne changent pas), et des lignes un peu moins hautes (58 au lieu de 62) pour que la fenêtre tienne à l'écran.
- `Dessin.tuile` appelle maintenant `Habillage.tuile` : si la personne a changé le dessin des tuiles, garder cet appel à la fin.

## Version 92 (23/12/2026)

**Nouveau**

- **Trois affichages de l'accueil**, dans les Réglages de l'accueil → « Affichage de l'accueil ». Seules les applis du bas changent :
  - **Classique** : comme avant. C'est celui de départ.
  - **Style Apple TV** : des cartes larges dans une barre, le nom dessous.
  - **Horizon** : les applis posées sur une courbe qui tourne en boucle, celle choisie toujours au milieu.
- **Taille des icônes** : Normales ou Grandes, dans les trois affichages. Juste en dessous dans les Réglages de l'accueil.

**À faire après la mise à jour** : rien. L'accueil reste comme avant tant qu'on ne change pas ces réglages.

**Pour ton Claude**

- Fichiers changés : `VueDock` (surtout), `PopupReglages`, `Reglages`, `MainActivity`, `Icones`, `Appli`, `Dessin`, et `outils/tests/app/Essais.java`.
- Si la personne a changé son dock (taille des tuiles, place, dessin), le conflit sera dans `VueDock` : l'ancien dessin est maintenant dans `dessinerRangee`.
- Si elle a ajouté une ligne aux Réglages de l'accueil : deux lignes sont arrivées en haut, donc les numéros des suivantes ont changé dans `PopupReglages`.
- Comment ça marche : `CLAUDE.md`, « Les affichages de l'accueil ».
