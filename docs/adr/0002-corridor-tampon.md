# ADR 0002 : Corridor tampon plutôt que carte complète ou simple polyligne

- **Statut :** Proposé
- **Date :** 2026-12-19
- **Exigences liées :** EF-01, EF-08, EF-09, EF-22, EN-02

## Contexte
L'utilisateur télécharge des données avant de partir, avec un réseau limité ou
coûteux. Il peut devoir dévier (route barrée, inondation) sans pouvoir retélécharger.
Télécharger tout le pays est lourd ; ne télécharger que l'itinéraire exact rend
toute déviation impossible hors-ligne.

## Décision
Un paquet contient l'itinéraire cible, une **marge latérale** et des **nœuds
alternatifs** autour des axes critiques. Valeur de départ : 5 à 15 km de part et
d'autre (axes interurbains), marge plus étroite en zone urbaine dense. La marge est
un paramètre du pipeline, ajustable par benchmark. Hors corridor, le client signale
explicitement la perte de couverture (EF-09).

## Alternatives écartées
- **Polyligne seule :** rejeté, aucune déviation possible hors-ligne.
- **Carte nationale complète :** rejeté, taille et temps de téléchargement
  incompatibles avec la connectivité cible ; données moins fraîches car plus rarement mises à jour.

## Conséquences
- **Positif :** déviations absorbées sans réseau, paquets de taille maîtrisée.
- **Négatif :** sortie du corridor = repli nécessaire ; pipeline de découpe plus complexe.
- **À mesurer :** taille du paquet Ouaga–Bobo selon la marge (objectif < 100 Mo),
  taux de fallback hors-corridor lors du benchmark.
