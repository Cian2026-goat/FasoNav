# Feuille de route

Objectif : un MVP démontrable en quelques jours, périmètre volontairement réduit.

## Plan sur 5 jours

| Jour | Objectif | Livrables | Jalon |
|---|---|---|---|
| 1 | Application Android avec position GPS et carte | Projet Kotlin/Compose, MapLibre, première APK | J1 |
| 2 | Données et routage hors-ligne sur un secteur de Ouagadougou | Script d'extraction OSM, audit qualité, GraphHopper | J2 |
| 3 | Paquet signé et états de fraîcheur | Format de paquet, vérification, bandeau, tests d'expiration | J3 |
| 4 | Guidage vocal et signalement hors-ligne | Moteur d'annonces, TTS embarqué, file locale | J4 |
| 5 | Finition et publication | Design soigné, README à jour, démo vidéo, benchmark urbain | J5 |

## Déjà fait
- [x] Cadrage, cahier des charges, architecture, ADR 0001 à 0007
- [x] Pipeline Python : machine d'états de fraîcheur et paquet signé, avec tests
- [x] Dépôt GitHub professionnel : CI, modèles, documentation

## Laissé de côté pour tenir les délais
- Serveur de synchronisation réel (simulé par export/import de fichier)
- Map-matching avancé (version simple d'abord)
- Benchmark sur l'axe Ouaga–Bobo (après le benchmark urbain)

## Après le MVP
- Phase 2 : corridors régionaux, profils de routes, voix locale
- Phase 3 : multi-régions, fraîcheur adaptative, voie IA encadrée
