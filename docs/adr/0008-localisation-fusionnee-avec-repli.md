# ADR 0008 : Localisation fusionnée (Google) avec repli sur les fournisseurs Android

- **Statut :** Proposé
- **Date :** 2026-12-20
- **Exigences liées :** EF-10, EN-03, EN-08

## Contexte
Lors des premiers tests sur appareil (Pixel 6 Pro, à l'intérieur d'un bâtiment du campus),
l'écoute directe du GPS Android donnait une position figée et décalée : les coordonnées ne
changeaient pas, le marqueur devenait gris (position ancienne) et l'erreur affichée (±8 m) venait
d'une ancienne position précise. Google Maps, sur le même appareil et au même endroit, localisait
correctement le bâtiment, car il s'appuie sur le fournisseur de localisation fusionnée de
Google Play services (GPS, Wi-Fi, antennes, capteurs de mouvement).

## Décision
- Utiliser le **Fused Location Provider** (`play-services-location`) lorsque Google Play services
  est disponible.
- Conserver un **repli** sur `LocationManager` (GPS + réseau) avec sélection du meilleur point,
  pour les appareils sans services Google.
- Toujours afficher la **source** et l'**âge** de la position, et signaler une position ancienne
  (plus de 30 s) au lieu de la présenter comme fiable.

## Alternatives écartées
- **GPS brut seul :** mauvais en intérieur et en zone dense, position facilement périmée.
- **Dépendre uniquement des services Google :** exclut une partie des appareils.
- **Ignorer l'âge de la position :** contraire au principe de FasoNav (ne jamais présenter une
  donnée ancienne comme fraîche).

## Conséquences
- **Positif :** précision comparable à Google Maps, meilleure tenue en intérieur, honnêteté sur l'âge.
- **Négatif :** dépendance à une bibliothèque Google ; deux chemins de code à tester.
- **À mesurer :** précision et latence du premier point, avec et sans services Google, en intérieur
  et à l'extérieur ; consommation de batterie.
