# Les nouveautés de TV Accueil

Ce qui change à chaque version, la plus récente en haut. Le journal commence à la version 92.

- **Tu utilises l'accueil tel quel ?** Sur la TV : **Réglages de l'accueil** → **Mettre à jour l'accueil**.
- **Tu as ta propre version (« fork ») ?** Dis à ton Claude : « Récupère les nouveautés de Choulio-0/tv-accueil-apk sans perdre mes changements. » Il lit cette page et te dit ce qu'il y a de nouveau avant de changer ta version.

Les numéros sont ceux des versions d'ici. Ta copie a les siens, qui n'ont rien à voir.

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
