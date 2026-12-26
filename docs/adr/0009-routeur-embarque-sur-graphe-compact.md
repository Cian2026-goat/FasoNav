# ADR 0009 : Routeur embarqué maison sur graphe compact (remplace l'option GraphHopper de l'ADR 0003)

- **Statut :** Proposé
- **Date :** 2026-12-21
- **Remplace :** ADR 0003 (moteur de routage existant plutôt que maison)
- **Exigences liées :** EF-06, EF-07, EF-08, EN-01, EN-02, EN-03

## Contexte
L'ADR 0003 retenait GraphHopper (JVM) comme moteur embarqué, avec Valhalla en repli. En vérifiant
avant d'intégrer, il apparaît que le routage hors-ligne de GraphHopper sur Android n'est plus
officiellement supporté : la démonstration Android a été retirée dans la version 2.0, et la
communauté signale des difficultés avec le stockage restreint d'Android récent. Dépendre d'un
composant sans support officiel sur la plateforme cible est un risque pour le MVP.

Par ailleurs, le périmètre du MVP est volontairement petit (un secteur urbain, puis un corridor). Un
graphe routier de cette taille, une fois compressé de jonction à jonction, tient en quelques Mo.

## Décision
- Le pipeline Python construit un **graphe compact** à partir d'OpenStreetMap : tronçons de jonction
  à jonction, avec géométrie, longueur, vitesse, revêtement et sens unique (`osm_graph.py`).
- Le client Android charge ce graphe (charge utile du paquet signé, ADR 0006) et le parcourt avec un
  **routeur A\* écrit en Kotlin**, dont le comportement est validé contre le routeur de référence
  Python (mêmes itinéraires, mêmes temps).
- Le coût est le **temps de trajet** ; les routes non revêtues sont pénalisées (facteur 0,7), ce qui
  prépare les profils saisonniers.
- GraphHopper et Valhalla restent des **références de comparaison** pour le benchmark, pas des
  dépendances du client.

## Alternatives écartées
- **GraphHopper embarqué :** hors support officiel sur Android, risque d'intégration.
- **Valhalla embarqué :** intégration native lourde (C++), disproportionnée pour le MVP.
- **Routage côté serveur :** contraire à l'objectif hors-ligne.

## Conséquences
- **Positif :** aucune dépendance fragile, contrôle total du format (signature, fraîcheur,
  pénalités), routeur simple à tester et à expliquer ; bon sujet de démonstration algorithmique.
- **Négatif :** pas de restrictions de virage, pas de hiérarchies de contraction : le passage à
  l'échelle (axe Ouaga–Bobo, puis régions) demandera des optimisations ou un nouvel ADR.
- **À mesurer :** temps de chargement du graphe, mémoire et temps de calcul sur le Pixel ; seuils
  au-delà desquels il faut changer de stratégie (taille du graphe, hiérarchies).
