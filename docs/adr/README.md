# Architecture Decision Records (ADR)

Chaque décision structurante de FasoNav est consignée ici, une page par décision.
Règle : on ne réécrit jamais un ADR accepté ; on en ajoute un nouveau qui le remplace.
Modèle : [0000-template.md](0000-template.md).

| N° | Décision | Statut |
|---|---|---|
| [0001](0001-fraicheur-bornee-degradation-gracieuse.md) | Fraîcheur bornée avec dégradation gracieuse | Proposé |
| [0002](0002-corridor-tampon.md) | Corridor tampon plutôt que carte complète | Proposé |
| [0003](0003-moteur-de-routage-existant.md) | Moteur de routage existant plutôt que maison | Remplacé par 0009 |
| [0004](0004-guidage-vocal-deterministe.md) | Guidage vocal déterministe, séparé de l'IA | Proposé |
| [0005](0005-android-natif-kotlin.md) | Android natif (Kotlin + Compose) plutôt que PWA ou Flutter | Proposé |
| [0006](0006-paquets-signes-ed25519.md) | Paquets signés (Ed25519) avec checksum | Proposé |
| [0007](0007-signalements-store-and-forward.md) | Signalements en store-and-forward, anonymisés | Proposé |
| [0008](0008-localisation-fusionnee-avec-repli.md) | Localisation fusionnée (Google) avec repli sur les fournisseurs Android | Proposé |
| [0009](0009-routeur-embarque-sur-graphe-compact.md) | Routeur embarqué maison sur graphe compact | Remplacé |
| [0010](0010-mode-hybride-en-ligne-et-hors-ligne.md) | Mode hybride, en ligne par défaut, hors-ligne facultatif | Proposé |