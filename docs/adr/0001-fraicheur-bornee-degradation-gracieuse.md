# ADR 0001 : Fraîcheur bornée des paquets avec dégradation gracieuse

- **Statut :** Proposé
- **Date :** 2026-12-19
- **Exigences liées :** EF-03, EF-11, EF-12, EF-13, EN-06

## Contexte
FasoNav doit fonctionner sans réseau. Un paquet routier téléchargé vieillit :
travaux, inondations, déviations et fermetures changent plus vite que la fréquence
de mise à jour possible en zone à connectivité instable. Le système doit donc décider
ce qu'il peut encore promettre à l'utilisateur selon l'âge de ses données, sans
connexion pour les revalider.

Contrainte importante : hors-ligne, les « données de trafic » sont des profils
historiques et horaires embarqués, pas du trafic en temps réel. Les nommer
« trafic frais » serait trompeur.

## Décision
Chaque paquet porte `issued_at` et `expires_at`. Le client déduit un état de
fraîcheur, affiché en permanence :

| État | Condition (hypothèse initiale) | Comportement |
|---|---|---|
| `PROFILE_ASSISTED` | âge ≤ 8 h | Routage avec profils horaires embarqués, contournements expliqués avec l'horodatage du paquet. Aucune promesse de temps réel. |
| `TOPOLOGY_ONLY` | âge > 8 h | Promesses « anti-embouteillage » désactivées, routage sur la géométrie seule, bandeau « Trafic non vérifié – géométrie seule ». |
| `STALE_WARNING` | âge > 7 jours | Avertissement fort de mise à jour ; routage toujours possible. |

Les transitions sont graduelles : aucune coupure brutale du service. L'âge est
calculé avec une horloge monotone ancrée à la dernière validation fiable, pour ne
pas dépendre de l'heure système modifiable. Après un redémarrage de l'appareil
(le temps écoulé devient inconnu), l'état est conservateur (`TOPOLOGY_ONLY`)
jusqu'à la prochaine revalidation réseau.

Implémentation de référence : `pipeline/src/fasonav_pipeline/freshness.py`.

## Alternatives écartées
- **Expiration dure (paquet inutilisable après 8 h) :** rejeté, l'utilisateur
  se retrouverait sans navigation au pire moment alors que la géométrie du réseau
  reste valable bien plus longtemps.
- **Aucune notion de fraîcheur (carte hors-ligne classique) :** rejeté, c'est
  précisément ce qui ne distingue pas FasoNav de l'existant.
- **Se fier à l'horloge système :** rejeté, une horloge fausse ou modifiée
  fausserait l'état.

## Conséquences
- **Positif :** honnêteté envers l'utilisateur, service maintenu en mode dégradé,
  différenciateur clair et démontrable.
- **Négatif :** logique d'état supplémentaire à tester ; seuils arbitraires tant
  qu'ils ne sont pas validés ; le redémarrage de l'appareil dégrade l'état par prudence.
- **À valider :** les seuils de 8 h et 7 jours sont des hypothèses, à ajuster après
  le benchmark terrain via un ADR qui remplace celui-ci si nécessaire.
- **Tests :** transitions d'état, redémarrage simulé, modification de l'heure système
  (`pipeline/tests/test_freshness.py`).
