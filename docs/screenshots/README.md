# Captures d'écran

Captures réelles prises sur un Pixel 6 Pro (Android), au campus de 2iE, Ouagadougou.
Les images sont organisées par jalon de la [feuille de route](../roadmap.md).

## Jour 1 : position en direct et carte

| Fichier | Ce qu'elle montre |
|---|---|
| `day1/01-permission-dialog.jpg` | Demande de permission de localisation (précise, pendant l'utilisation) |
| `day1/02-offline-gps-without-map.jpg` | **Sans internet** : le GPS fonctionne mais la carte reste vide. C'est le problème que FasoNav veut résoudre (image « avant ») |
| `day1/03-map-burkina-faso.jpg` | Carte chargée avec internet, vue Burkina Faso |
| `day1/04-map-africa-europe.jpg` | Carte dézoomée, Afrique de l'Ouest et Europe |
| `day1/05-map-ouagadougou.jpg` | Vue de Ouagadougou et de ses axes (N1, N5) |
| `day1/06-final-fused-location.jpg` | **Version finale du Jour 1** : position fusionnée (Google), source et âge affichés, cercle de précision |

## Débogage : position ancienne présentée comme fraîche

Dossier `day1/debugging/` : captures de la première version, qui écoutait le GPS brut. En intérieur,
les coordonnées restaient figées, le marqueur devenait gris (position ancienne) et la précision affichée
(±8 m) venait d'un ancien point. Cette observation a conduit à l'[ADR 0008](../adr/0008-localisation-fusionnee-avec-repli.md)
et à l'affichage de la source et de l'âge de la position.

## Conventions
- Nom de fichier : `dayN-` ou numéro d'ordre, puis une description courte en anglais.
- Format JPEG, environ 50 à 125 Ko par image : pas de fichiers lourds dans Git.
- Pas de données personnelles visibles (photo de profil, notifications, compte).
