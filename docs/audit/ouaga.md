# Audit qualité OSM : Ouagadougou

Rapport généré par `fasonav audit`. Les pourcentages sont calculés sur la longueur de route.

| Indicateur | Valeur |
|---|---|
| Nœuds (jonctions) | 12085 |
| Tronçons | 18511 |
| Longueur totale | 1664.5 km |
| Longueur avec tag `surface` | 64.9 % |
| Longueur explicitement non revêtue | 45.0 % |
| Longueur avec tag `maxspeed` | 8.0 % |
| Longueur à sens unique | 11.4 % |
| Composantes connexes | 24 |
| Plus grande composante (nœuds) | 99.4 % |
| Plus grande composante (longueur) | 99.6 % |
| Culs-de-sac (degré 1) | 901 |

## Répartition par classe de route

| Classe | Tronçons | Longueur (km) |
|---|---|---|
| residential | 14305 | 1237.9 |
| primary | 651 | 86.0 |
| service | 970 | 80.2 |
| tertiary | 912 | 80.0 |
| unclassified | 542 | 60.8 |
| secondary | 495 | 44.1 |
| trunk | 349 | 34.8 |
| track | 141 | 24.6 |
| primary_link | 108 | 12.2 |
| trunk_link | 24 | 3.4 |
| tertiary_link | 9 | 0.3 |
| secondary_link | 5 | 0.2 |

## Lecture

- Une plus grande composante bien inférieure à 100 % signale des routes déconnectées
  (données manquantes) : l'itinéraire peut échouer entre deux points pourtant reliés.
- Un faible taux de `surface` ou `maxspeed` limite la précision des temps de trajet.
- À compléter avec les corrections apportées dans OpenStreetMap (avant/après).
