# ADR 0005 : Client Android natif (Kotlin + Jetpack Compose)

- **Statut :** Proposé
- **Date :** 2026-12-19
- **Exigences liées :** EF-10, EF-15, EN-01, EN-03, EN-09

## Contexte
Le produit repose sur le GPS continu (écran verrouillé inclus), le stockage de
paquets de plusieurs dizaines de Mo, la synthèse vocale hors-ligne et un moteur
de routage JVM. Au Burkina Faso, Android est la plateforme dominante.

## Décision
Client **Android natif en Kotlin avec Jetpack Compose**, carte via **MapLibre**
(tuiles vectorielles hors-ligne). Un petit site web sert plus tard à l'administration
et à la démonstration publique, pas au guidage.

## Alternatives écartées
- **PWA :** géolocalisation en arrière-plan, stockage et voix hors-ligne trop limités.
- **Flutter :** excellent pour l'interface, mais les parties critiques (GPS, service de
  premier plan, TTS, moteur JVM) passeraient par des canaux natifs ; gain limité ici.
- **iOS d'abord :** part de marché faible dans le contexte cible.

## Conséquences
- **Positif :** accès complet au système, intégration directe de GraphHopper, performance.
- **Négatif :** une seule plateforme au départ ; interface à soigner manuellement.
- **Hypothèse à confirmer :** un téléphone Android de test est disponible (oui).
