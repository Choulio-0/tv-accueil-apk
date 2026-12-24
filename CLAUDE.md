# TV Accueil : le code

Écran d'accueil pour Android TV (Android 9 ou plus). Java, sans bibliothèque, vues dessinées en code. Ce fichier est pour Claude, quand quelqu'un veut changer son accueil.

- **Ce que l'accueil sait faire, et où ça se règle** : `README.md`, « Tout ce que la TV sait faire ». Lis-le avant de dire qu'une fonction n'existe pas.
- **Ce qui est nouveau à chaque version** : `NOUVEAUTES.md`.
- **Installer sur une TV** : `README.md`, étapes 1 à 6.
- **Faire sa propre version** : `README.md`, « Faire ta propre version ».

## Avec qui tu parles

Souvent quelqu'un qui n'a pas d'ordinateur et ne code pas. Réponds en français simple, une étape à la fois, avec des blocs à copier-coller. Avant un gros changement, demande ce qui n'est pas clair.

## Où travailler

- **Vérifie d'abord que tu es dans la copie (« fork ») de la personne**, pas dans `Choulio-0/tv-accueil-apk` : `git remote get-url origin`. Si c'est l'original, arrête-toi et fais-lui faire un fork (README, « Faire ta propre version »).
- Travaille sur une branche. Pour essayer avant de publier : onglet Actions → « Construire mon APK » → Run workflow → choisir la branche ; l'APK est en bas de la page du build. Mettre dans `main` publie une version que la TV propose dans « Mettre à jour l'accueil » : demande l'accord de la personne avant.
- `versionCode` = numéro du build. Android refuse une version plus ancienne : pour revenir en arrière, annule le changement dans `main` et refais un build.
- **Ne supprime et ne remplace jamais `cle.p12`** (la clé de signature, chiffrée par le secret `CLE_MOT_DE_PASSE`). Sans elle, il faut désinstaller l'accueil et perdre ses profils. Ne demande jamais le mot de passe dans la conversation.
- Ne change pas `applicationId` : les commandes du README, Weather et « Mettre à jour l'accueil » en dépendent.
- Récupérer les nouveautés de l'original, ou « mettre à jour » sa version : voir « Récupérer les nouveautés » juste après.

## Récupérer les nouveautés

Quand la personne demande la mise à jour ou les nouveautés, dans cet ordre :

1. Sur une branche : `git fetch https://github.com/Choulio-0/tv-accueil-apk.git main`.
2. Lis ce qui est nouveau pour elle : `git diff HEAD...FETCH_HEAD -- NOUVEAUTES.md` (les lignes ajoutées sont les versions qu'elle n'a pas ; si le fichier n'existait pas chez elle, tout est nouveau). Lis aussi ce qui a changé dans `README.md` et `CLAUDE.md`.
3. Dis-lui en français simple ce qu'il y a de nouveau, version par version, ce qui touche à ses propres changements, et ce qu'il y aura à faire après. Demande son accord.
4. `git merge FETCH_HEAD`. En cas de conflit, garde les changements de la personne et explique-lui ce qui change. Les parties « Pour ton Claude » de `NOUVEAUTES.md` disent où ça risque de coincer.
5. Vérifie, fais essayer, puis mets dans `main` avec son accord.

Si tu n'as pas accès à l'original : note le dernier commit de `main`, fais-lui utiliser le bouton « Sync fork » sur la page GitHub de sa copie (s'il propose « Discard commits », ne pas l'accepter : ça efface ses changements), puis lis les lignes ajoutées à `NOUVEAUTES.md` depuis ce commit. Attention : « Sync fork » met tout de suite les nouveautés dans `main`, donc publie une version.

`NOUVEAUTES.md` est le journal de l'original : ne le change pas dans un fork, sinon il y aura un conflit à chaque fois.

## Vérifier

- `outils/test-java.sh` compile tout sans le SDK Android et lance les essais (`outils/tests`). Lance-le avant chaque push. Il faut javac 17 ou plus, python3 et curl.
- Le build GitHub fait le vrai APK. Il s'arrête si du code demande un Android plus récent que `minSdk` 28 sans vérifier `Build.VERSION.SDK_INT`.
- Tu ne vois pas la TV : dis ce qui n'est pas essayé, et demande à la personne ce qu'elle voit.
- La page web s'essaie dans un navigateur, avec un faux serveur.

## Règles du projet

- Léger : certaines TV ont moins de 1 Go de mémoire. Pas de flou, pas d'effets lourds, pas de bibliothèque.
- L'accueil ne va sur Internet que pour « Mettre à jour l'accueil » et « Mesurer la vitesse », quand on appuie dessus, et pour la météo (Open-Meteo), seulement si une ville est choisie.
- Le serveur n'accepte que le réseau local, et toute demande porte une signature ou le code affiché sur la TV. Ne retire pas ces vérifications.
- Animations : ressort sans rebond (≈ 0,3 s), qu'on peut interrompre, et rien en « animations réduites ».
- Mesures en pixels pour un écran 1920×1080, converties par `Echelle.px()`.

## Où se trouve quoi

Tout est dans `app/src/main/java/io/github/choulio0/tvaccueil/`.

| Pour changer | Fichiers |
|---|---|
| Écran d'accueil, place des éléments | `MainActivity`, `Echelle` |
| Bonjour, heure, date | `Textes` |
| Météo | `Meteo` (Open-Meteo si une ville est choisie, sinon l'appli Weather), `Previsions` (lit la réponse), `PopupMeteo` |
| Dock et ses trois affichages | `VueDock` ; applis par défaut : `Applis` |
| Les fêtes (Noël, Nouvel An) | `Fete` (dates : `ANNEE`, textes, essai), `Habillage` (tuiles, fenêtres, rangée du haut, chapeaux, guirlandes), `VueFete` (décor) |
| Menu en restant appuyé sur OK | `MenuAppli` |
| Toutes les applis | `VueBibliotheque` |
| Rangée du haut | `VueHaut`, `BoutonsHaut` (boutons retirés) |
| Popups | `VuePopup`, `PopupListe` (base), puis `PopupWifi` (`Vitesse` = la mesure), `PopupSources`, `PopupParametres`, `PopupCasque`, `PopupDistance`, `PopupFonds`, `PopupLiens` |
| Réglages de l'accueil | `PopupReglages`, `Reglages` (valeurs par défaut) |
| Fonds d'écran | `Fonds` (fichiers), `Fond` (affichage) |
| Profils, « Qui regarde ? » | `Profils`, `VueQui` |
| Intro du démarrage | `Intro` |
| Écran de veille | `VueVeille`, `Veille`, `ApercuVeille` |
| Barre de volume | `ServiceVolume`, `VueVolume`, `Volume`, `AjustementVolume` |
| Page « Régler depuis un téléphone » | `ServeurWeb`, `PopupTelephone`, `app/src/main/res/raw/telephone.html` |
| Serveur (port 47800) | `Serveur`, `Demande`, `Reponse`, `ServeurFonds`, `ServeurProfils` |
| Mettre à jour l'accueil | `Maj` (dépôt donné au build par `-Pdepot`) |
| Animations, dessins, icônes | `Ressort`, `VueAnimee`, `Dessin`, `Pictos`, `Icones`, `res/drawable` |

### Les affichages de l'accueil (applis du bas)

- Choisis dans les Réglages de l'accueil, communs à toute la TV : `Reglages.affichage` (Classique par défaut) et `Reglages.grandesIcones`. `MainActivity.appliquerAffichage` les donne au dock, tout de suite. Ils ne se règlent pas depuis la page web.
- Dans `VueDock` : `CLASSIQUE` (`dessinerRangee`), `ETAGERE` = « Style Apple TV » (`dessinerEtagere`), `HORIZON` (`dessinerHorizon`, boucle calculée par `Dessin.surAnneau`).
- Ajouter un affichage : une constante et son nom au bout de `AFFICHAGES` (le numéro est enregistré, donc ne pas changer l'ordre), sa méthode de dessin dans `onDraw`, puis son cas dans `cibleDefilement` et `rectFocus` (le menu et l'ouverture d'une appli partent de là). Essayer aussi « Déplacer », le passage à la rangée du haut et les grandes icônes.
- Grandes icônes : `zoom` (1,25) agrandit tout le dessin du dock. Dans `VueDock`, utiliser `largeur()`, `hauteur()` et `cote()`, pas `getWidth()` / `getHeight()`.
- Style Apple TV montre l'image large de l'appli (`Appli.banniere`, chargée par `Icones.demanderBanniere` seulement dans cet affichage, pour la mémoire), sinon son icône au milieu de la carte.
- `PopupReglages` : les lignes sont repérées par leur numéro ; en ajouter une décale les suivantes (`NOMS`, `valeurs`, `focusR`, `touche`), et la fenêtre est presque aussi haute que l'écran.

Le code parle d'une « appli Télécommande » : une appli à part de l'auteur, qui n'est pas dans ce dépôt. Ses routes (signées) restent dans le serveur ; sans elle, on règle tout ce qui est dans le README. « tvac » est un script de l'auteur, remplacé ici par la commande de l'étape 3 du README.
