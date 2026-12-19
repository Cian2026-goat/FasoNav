# Protocole de benchmark

Objectif : produire des chiffres reproductibles sur un trajet réel, avec coupure réseau.

## Trajet
- MVP : trajet urbain à Ouagadougou (reproductible en une journée).
- Étape suivante : axe Ouagadougou ↔ Bobo-Dioulasso.

## Scénarios
1. **Nominal** : itinéraire A → B, réseau coupé (mode avion) avant le départ.
2. **Détour imprévu** : déviation volontaire dans le corridor ; mesure du recalcul.
3. **Sortie de corridor** : vérification de l'alerte et du repli.
4. **Fraîcheur** : paquet vieilli (8 h, 7 jours) ; vérification des états et bandeaux.
5. **Horloge modifiée** : changement de l'heure système ; l'état ne doit pas changer.

## Mesures
| Mesure | Méthode |
|---|---|
| Temps de calcul initial | Journal horodaté dans l'application |
| Temps de recalcul | Idem, après déviation |
| Taille du paquet | Taille du fichier `.fnpkg` |
| Taux de fallback hors-corridor | Nombre de sorties / durée du trajet |
| Consommation batterie | Pourcentage consommé sur durée donnée, écran allumé |
| Précision du map-matching | Écart entre trace GPS et route recalée, échantillon annoté |

## Référence
Comparaison avec une application hors-ligne existante (par exemple Organic Maps) sur le même trajet
et le même appareil, sur les mêmes critères.

## Publication
Résultats, scripts, traces anonymisées et appareil utilisé dans ce dossier, pour reproduction.

## Résultats
_À remplir._
