# Architecture

## Vue d'ensemble

```mermaid
flowchart LR
    OSM[OpenStreetMap] --> P[Pipeline Python]
    P -->|paquet signé .fnpkg| S[Serveur de distribution]
    S -->|téléchargement en ligne| A[Client Android]
    A -->|signalements différés| S
    subgraph Client Android
      A1[Vérification signature + checksum]
      A2[Machine d'états de fraîcheur]
      A3[Moteur de routage local]
      A4[Map-matching]
      A5[Guidage vocal déterministe]
      A6[File de signalements chiffrée]
    end
```

## Composants

| Composant | Rôle | Techno prévue | Statut |
|---|---|---|---|
| Pipeline | Extraction OSM, découpe de corridor, paquet signé | Python | Squelette + tests (fraîcheur, paquet) |
| Serveur | Distribution des paquets, API de signalements, agrégation | Python (FastAPI) | Planifié |
| Client Android | Routage, fraîcheur, voix, signalements | Kotlin + Compose, MapLibre, GraphHopper | À démarrer |
| Dashboard web | Administration, démo publique | Page légère | Plus tard |

## Flux principaux

1. **Compilation** : le pipeline découpe un corridor tampon, calcule le checksum, signe le manifeste (ADR 0002, 0006).
2. **Téléchargement** : le client récupère le paquet en ligne, vérifie la signature et ancre l'âge fiable (ADR 0001).
3. **Navigation hors-ligne** : routage local, map-matching, état de fraîcheur affiché, voix déterministe (ADR 0003, 0004).
4. **Signalement** : l'événement entre dans une file locale chiffrée, puis part au retour du réseau (ADR 0007).

## États de fraîcheur

```mermaid
stateDiagram-v2
    [*] --> PROFILE_ASSISTED: paquet installé / revalidé
    PROFILE_ASSISTED --> TOPOLOGY_ONLY: âge > 8 h
    TOPOLOGY_ONLY --> STALE_WARNING: âge > 7 jours
    PROFILE_ASSISTED --> TOPOLOGY_ONLY: redémarrage (temps inconnu)
    TOPOLOGY_ONLY --> PROFILE_ASSISTED: mise à jour du paquet
    STALE_WARNING --> PROFILE_ASSISTED: mise à jour du paquet
```

## Principes
- **Hors-ligne par défaut** : routage, voix et signalement n'exigent jamais le réseau.
- **Honnêteté** : le système n'annonce jamais plus que ce qu'il sait.
- **Dégradation gracieuse** : jamais de coupure brutale.
- **Séparation critique / conversationnel** : la sécurité ne dépend pas de l'IA.
