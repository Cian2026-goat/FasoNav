# FasoNav

**Un système de navigation offline-first qui sait quand il ne sait plus.**
Conçu pour le Burkina Faso, où la connectivité est instable et où les conditions de circulation changent vite.

## Le problème
Les cartes en ligne cessent de fonctionner quand le réseau tombe. Les cartes hors-ligne classiques
continuent, mais ne disent jamais **à quel point leurs données sont encore fiables**. Entre inondations
saisonnières, travaux, marchés et déviations, ce silence est un enjeu de sécurité.

## L'idée
Chaque paquet routier porte une date d'émission et une expiration. L'application en déduit un
**état de fraîcheur**, toujours visible, et **se dégrade en douceur** au lieu de couper :

| État | Âge du paquet | Ce que l'application promet |
|---|---|---|
| `PROFILE_ASSISTED` | ≤ 8 h | Routage avec profils historiques/horaires embarqués. Jamais de « trafic temps réel ». |
| `TOPOLOGY_ONLY` | > 8 h | Promesses anti-embouteillage désactivées. Géométrie seule, bandeau explicite. |
| `STALE_WARNING` | > 7 jours | Invitation forte à mettre à jour. Routage toujours possible. |

Les seuils sont des hypothèses documentées, validées ensuite par benchmark terrain
([ADR 0001](adr/0001-fraicheur-bornee-degradation-gracieuse.md)).

## Fonctionnalités visées (MVP)
- Routage hors-ligne sur un **corridor tampon**
- **Paquets signés** (Ed25519 + SHA-256), vérifiés avant chargement
- **Horloge d'âge fiable**, insensible au changement d'heure système
- **Guidage vocal déterministe** hors-ligne (français d'abord)
- **Signalements hors-ligne** en store-and-forward, anonymisés et agrégés

## Documentation
- [Cahier des charges](cahier-des-charges.md)
- [Architecture](architecture.md)
- [ADR](adr/README.md)
- [Feuille de route](roadmap.md)
- [Limites assumées](limits.md)
- [Protocole de benchmark](benchmark/README.md)
