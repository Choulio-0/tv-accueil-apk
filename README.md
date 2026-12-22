# TV Accueil

Un écran d'accueil calme et sombre pour les TV Android (Android 9 ou plus récent). Il s'installe depuis un iPhone ou un téléphone Android, sans ordinateur.

**Besoin d'aide ?** Donne le lien de cette page à Claude (ou à un autre assistant) et dis-lui : « Aide-moi à installer ça sur ma TV, une étape à la fois. »

> Pour l'assistant : guide la personne une étape à la fois, en français simple, et attends sa réponse avant de passer à la suite. Donne les commandes telles quelles. Commence par lui demander le modèle de sa TV et son téléphone. Si quelque chose bloque, demande-lui le texte affiché.

## Avant de commencer

- Une TV ou une clé TV sous **Android TV / Google TV**, version 9 ou plus. (Samsung, LG et Apple TV : ça ne marche pas.)
- Un téléphone sur **le même Wi-Fi** que la TV.
- Une appli qui envoie des commandes à la TV (« ADB »). Sur iPhone : [atvTools](https://apps.apple.com/us/app/atvtools/id1661419573), qui sait aussi installer des applis, ou AirHQ, qui envoie seulement des commandes.

## Étape 1 : préparer la TV

Les noms changent un peu selon la marque.

1. Paramètres → Préférences de l'appareil (ou Système) → **À propos**.
2. Vérifie la version d'Android : 9 ou plus.
3. Appuie 7 fois sur **Build** (ou « Version de l'OS »), jusqu'au message qui dit que tu es développeur.
4. Reviens en arrière, ouvre **Options pour les développeurs** et active le **débogage USB** (et « débogage réseau » ou « ADB sans fil » s'il existe).
5. Note l'**adresse IP** de la TV : Paramètres → Réseau et Internet → ton Wi-Fi. Elle ressemble à `192.168.1.20`.

## Étape 2 : connecter le téléphone

1. Dans l'appli, entre l'adresse IP de la TV et connecte-toi.
2. La TV demande d'autoriser le débogage : accepte.

## Étape 3 : installer

Dans l'appli, ouvre la partie où on tape des commandes (« shell » ou « console »). Colle tout ce bloc **en une seule fois**, puis valide :

```sh
A=io.github.choulio0.tvaccueil; D=https://github.com/Choulio-0/tv-accueil-apk/releases; T=/data/local/tmp/appli.apk; i(){ if pm list packages | grep -q "$1"; then echo "DEJA LA : $1"; elif curl -fL -o $T "$2" && pm install -r $T; then echo "INSTALLE : $1"; else echo "PAS INSTALLE : $1"; fi; }; i $A $D/latest/download/tv-accueil.apk; i io.github.sumyabazar1.weather $D/download/applis/weather.apk; i io.github.maxhayim.headphones $D/download/applis/headphones.apk; i io.github.maxhayim.remoteaccess $D/download/applis/remote-access.apk; if pm path $A >/dev/null 2>&1; then appops set $A REQUEST_INSTALL_PACKAGES allow; pm grant $A android.permission.ACCESS_FINE_LOCATION; S=$(settings get secure enabled_accessibility_services); case "$S" in *tvaccueil*ServiceVolume*) ;; ""|null) settings put secure enabled_accessibility_services $A/.ServiceVolume ;; *) settings put secure enabled_accessibility_services "$S:$A/.ServiceVolume" ;; esac; settings put secure accessibility_enabled 1; cmd notification allow_listener $A/$A.EcouteMedia; settings put secure screensaver_components $A/.Veille; settings put secure screensaver_enabled 1; settings put secure screensaver_activate_on_sleep 1; appops set $A WRITE_SETTINGS allow; settings put system screen_off_timeout 300000; pm grant $A android.permission.BLUETOOTH_CONNECT 2>/dev/null; pm grant io.github.maxhayim.headphones android.permission.BLUETOOTH_CONNECT 2>/dev/null; cmd package set-home-activity --user 0 $A/.MainActivity; am start -n $A/.MainActivity; fi; i nuvio https://github.com/NuvioMedia/NuvioTV/releases/download/1.1.1/app-full-armeabi-v7a-release.apk; echo "TERMINE"
```

La commande télécharge et installe TV Accueil, Weather (la météo), Headphones, Remote Access et [Nuvio](https://github.com/NuvioMedia/NuvioTV), puis fait les réglages : écran d'accueil par défaut, barre de volume (service d'accessibilité), accès aux notifications (seulement pour les boutons Précédent et Suivant), écran de veille après 5 minutes. Pour ne pas installer Nuvio, enlève la partie qui commence par `i nuvio` jusqu'au `;` suivant.

Attends `TERMINE` (parfois quelques minutes). Chaque appli affiche :

| Message | Ce que ça veut dire |
|---|---|
| `INSTALLE` | C'est bon. |
| `DEJA LA` | Elle y était déjà, rien n'a changé. |
| `PAS INSTALLE` | Ça a raté : va à « Si ça bloque ». |

Ensuite, efface le fichier temporaire :

```sh
rm -f /data/local/tmp/appli.apk
```

## Étape 4 : finir sur la TV

1. Appuie sur la touche **Accueil** : TV Accueil doit s'ouvrir.
2. Ouvre **Weather** une fois et choisis ta ville, pour voir la météo.
3. Ton prénom, ta photo et tes fonds d'écran se règlent depuis le téléphone : flèche du haut → Paramètres → Réglages de l'accueil → **Régler depuis un téléphone**. La TV affiche une adresse à ouvrir dans Safari et un code.
4. Par sécurité, coupe le **débogage** dans les Options pour les développeurs quand tout marche.

## Mettre à jour

Sur la TV : flèche du haut → Paramètres → Réglages de l'accueil → **Mettre à jour l'accueil**. Confirme quand Android le demande. Les profils et les fonds sont gardés.

## Si ça bloque

- **`curl: not found`** : cette TV ne sait pas télécharger toute seule. Télécharge les APK sur le téléphone, installe-les avec atvTools, puis recolle la commande de l'étape 3 pour les réglages :
  - [tv-accueil.apk](https://github.com/Choulio-0/tv-accueil-apk/releases/latest/download/tv-accueil.apk)
  - [weather.apk](https://github.com/Choulio-0/tv-accueil-apk/releases/download/applis/weather.apk)
  - [headphones.apk](https://github.com/Choulio-0/tv-accueil-apk/releases/download/applis/headphones.apk)
  - [remote-access.apk](https://github.com/Choulio-0/tv-accueil-apk/releases/download/applis/remote-access.apk)
  - [Nuvio](https://github.com/NuvioMedia/NuvioTV/releases/latest) (prends `armeabi-v7a`, ou `universal` si ça refuse)
- **`INSTALL_FAILED_OLDER_SDK`** : la version d'Android de la TV est trop ancienne.
- **La TV ne se connecte pas** : vérifie que le téléphone est sur le même Wi-Fi, que le débogage est activé et que l'adresse IP est la bonne.
- **La touche Accueil ouvre encore l'ancien écran** : certaines marques la bloquent. TV Accueil reste dans la liste des applis.

## Tout enlever

Ce bloc supprime TV Accueil (avec ses profils et ses fonds), Weather, Headphones et Remote Access, et enlève les réglages. Le délai de l'écran de veille se remet dans les paramètres de la TV. Nuvio se désinstalle comme une appli normale.

```sh
S=$(settings get secure enabled_accessibility_services | sed -e 's#:*io.github.choulio0.tvaccueil/[^:]*##g' -e 's#^:##'); case "$S" in ""|null) settings delete secure enabled_accessibility_services; settings put secure accessibility_enabled 0 ;; *) settings put secure enabled_accessibility_services "$S" ;; esac; cmd notification disallow_listener io.github.choulio0.tvaccueil/io.github.choulio0.tvaccueil.EcouteMedia; settings delete secure screensaver_components; settings delete secure screensaver_activate_on_sleep; for p in io.github.choulio0.tvaccueil io.github.sumyabazar1.weather io.github.maxhayim.headphones io.github.maxhayim.remoteaccess; do pm uninstall $p; done; input keyevent KEYCODE_HOME; echo "SUPPRIME"
```

## Crédits

Weather (par Sumyabazar1, modifiée pour donner la météo à TV Accueil), Headphones et Remote Access (par maxhayim) viennent du projet [cleanyourtv](https://github.com/Gathin23/cleanyourtv), licence MIT, © 2026 Gathin. Nuvio est un projet à part, téléchargé depuis sa page officielle.
