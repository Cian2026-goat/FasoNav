# Audit qualité OSM : Pouytenga

Rapport généré par `fasonav audit`. Les pourcentages sont calculés sur la longueur de route.

| Indicateur | Valeur |
|---|---|
| Nœuds (jonctions) | 1614 |
| Tronçons | 2347 |
| Longueur totale | 331.2 km |
| Longueur avec tag `surface` | 9.2 % |
| Longueur explicitement non revêtue | 6.9 % |
| Longueur avec tag `maxspeed` | 3.4 % |
| Longueur à sens unique | 0.0 % |
| Composantes connexes | 5 |
| Plus grande composante (nœuds) | 98.0 % |
| Plus grande composante (longueur) | 97.1 % |
| Culs-de-sac (degré 1) | 210 |

## Répartition par classe de route

| Classe | Tronçons | Longueur (km) |
|---|---|---|
| residential | 2137 | 215.8 |
| tertiary | 53 | 49.9 |
| secondary | 40 | 22.6 |
| primary | 63 | 16.9 |
| unclassified | 9 | 12.8 |
| track | 40 | 12.7 |
| service | 5 | 0.5 |

## Lecture

- Une plus grande composante bien inférieure à 100 % signale des routes déconnectées
  (données manquantes) : l'itinéraire peut échouer entre deux points pourtant reliés.
- Un faible taux de `surface` ou `maxspeed` limite la précision des temps de trajet.
- À compléter avec les corrections apportées dans OpenStreetMap (avant/après).
