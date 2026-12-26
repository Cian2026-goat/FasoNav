# ADR 0003 : Moteur de routage existant plutôt que moteur maison
- **Statut :** Remplacé par ADR 0009
- **Date :** 2026-12-19
- **Exigences liées :** EF-06, EF-07, EF-08, EN-01

## Contexte
Le routage (plus court chemin pondéré, recalcul) est un problème résolu par des
moteurs éprouvés. Le différenciateur de FasoNav est ailleurs : fraîcheur bornée,
paquets signés, signalements différés. Écrire un moteur complet consommerait le
temps disponible sans valeur distinctive.

## Décision
Utiliser **GraphHopper** (JVM, intégrable directement à une application Kotlin)
comme moteur de routage embarqué. **Valhalla** est l'alternative de repli si
l'empreinte mémoire ou la taille du graphe posent problème. Une couche propre
gère paquets, fraîcheur, pénalités liées aux états et synchronisation. Un
Dijkstra/A* maison peut exister comme composant pédagogique de comparaison
(validation de résultats), sans être sur le chemin critique.

## Alternatives écartées
- **Moteur entièrement maison :** rejeté pour le MVP (temps, risque), peu de valeur distinctive.
- **OSRM :** orienté serveur, moins adapté à l'embarqué Android.
- **Intégrer le moteur d'Organic Maps/OsmAnd :** couplage fort à leurs formats et architectures.

## Conséquences
- **Positif :** gain de temps, algorithmes éprouvés, effort concentré sur le différenciateur.
- **Négatif :** dépendance externe ; empreinte mémoire de GraphHopper sur Android à vérifier.
- **À mesurer (Jour 2-3) :** mémoire et temps de calcul sur le graphe du corridor ; basculer
  vers Valhalla via un nouvel ADR si les seuils (EN-01, EN-02) ne sont pas tenus.
