# Cahier des charges – FasoNav

**Navigation routière offline-first à fraîcheur bornée pour le Burkina Faso**

Version 1.0 – 19 décembre 2026 – Statut : référence pour le MVP

---

## 1. Contexte et problématique

Au Burkina Faso, la navigation routière souffre de deux ruptures : la connectivité mobile instable ou coûteuse, et la volatilité des conditions de circulation (travaux, inondations saisonnières, marchés, déviations, feux en panne). Les applications en ligne deviennent inutilisables dès que le réseau chute. Les cartes hors-ligne classiques fonctionnent, mais ne disent pas à l'utilisateur **quand leurs données ne sont plus fiables**.

**FasoNav** apporte une réponse ciblée : une navigation qui fonctionne sans réseau, qui sait **quand elle ne sait plus**, et qui le dit honnêtement.

## 2. Objectifs

- **O1** : calculer et suivre un itinéraire hors-ligne sur un corridor pré-téléchargé.
- **O2** : exposer l'état de fraîcheur des données (trois états) et dégrader les promesses en conséquence.
- **O3** : guider par la voix de façon déterministe, sans réseau.
- **O4** : collecter des signalements hors-ligne et les synchroniser au retour du réseau.
- **O5** : produire des preuves mesurables (benchmark, tests, ADR).

## 3. Périmètre

### Inclus dans le MVP
- Corridor pilote : zone urbaine de Ouagadougou, puis axe Ouagadougou ↔ Bobo-Dioulasso.
- Client Android avec persistance locale du graphe et de la file de signalements.
- Pipeline de compilation de paquets signés.
- Routage local sur sous-graphe, map-matching simple.
- Guidage vocal en français (synthèse embarquée).
- Signalement hors-ligne ; synchronisation simulée par export/import au MVP.
- Observabilité de base et tests de non-régression sur l'expiration.

### Hors périmètre du MVP
- Couverture nationale, Afrique de l'Ouest, monde (feuille de route).
- Trafic temps réel provenant de sources externes.
- Voix en langues locales, navigation piétonne, transports en commun, péages.
- Assistant conversationnel IA, application iOS.

## 4. Utilisateurs

| Acteur | Besoin principal |
|---|---|
| Conducteur / chauffeur | Itinéraire fiable sans réseau, annonces vocales claires |
| Transporteur interurbain | Axe Ouaga–Bobo avec alertes de coupure et déviations |
| Contributeur communautaire | Signaler rapidement un incident sans réseau |
| Administrateur | Compiler, signer, publier des paquets, modérer |
| Évaluateur (recruteur, jury, ONG) | Preuves : démo, benchmark, ADR, limites |

## 5. Concepts clés

### 5.1 Paquet routier (corridor tampon)
Itinéraire cible + marge latérale + nœuds alternatifs (départ : 5 à 15 km sur axe interurbain, à valider). Métadonnées : `package_id`, `region`, `issued_at`, `expires_at`, `format_version`, `payload_sha256`, signature.

### 5.2 États de fraîcheur

| État | Condition (hypothèse) | Comportement |
|---|---|---|
| `PROFILE_ASSISTED` | âge ≤ 8 h | Profils horaires/congestion historiques embarqués ; jamais de « temps réel » |
| `TOPOLOGY_ONLY` | âge > 8 h | Promesses anti-embouteillage désactivées ; bandeau « Trafic non vérifié – géométrie seule » |
| `STALE_WARNING` | âge > 7 jours | Avertissement fort de mise à jour ; routage toujours possible |

Seuils = hypothèses à justifier par ADR ([ADR 0001](adr/0001-fraicheur-bornee-degradation-gracieuse.md)). Transition graduelle, jamais brutale.

## 6. Exigences fonctionnelles

### Gestion des paquets
- **EF-01** Télécharger un paquet pour un corridor choisi (origine, destination, marge).
- **EF-02** Vérifier checksum et signature avant chargement ; rejeter un paquet invalide.
- **EF-03** Afficher date d'émission, expiration et état de fraîcheur de chaque paquet.
- **EF-04** Appliquer un quota de stockage ; proposer purge ou archivage.
- **EF-05** Proposer la mise à jour d'un paquet dès qu'une connexion est disponible.

### Routage
- **EF-06** Plus court chemin pondéré sur le sous-graphe local, hors-ligne.
- **EF-07** Pénalités (profils horaires, revêtement, segments signalés) selon l'état de fraîcheur.
- **EF-08** Recalcul automatique en cas de sortie d'itinéraire, sur le corridor tampon.
- **EF-09** Indiquer explicitement la sortie de corridor et proposer un repli.
- **EF-10** Map-matching local (recalage de la position GPS sur la route).

### Fraîcheur
- **EF-11** Bascule automatique entre états, basée sur une horloge fiable (EN-06).
- **EF-12** En `TOPOLOGY_ONLY`, toute mention de gain de temps lié au trafic est désactivée.
- **EF-13** État courant visible en permanence.

### Guidage vocal
- **EF-14** Annonces de manœuvre par moteur déterministe local.
- **EF-15** Synthèse vocale embarquée en français, sans réseau.
- **EF-16** Alertes de sécurité (sortie d'itinéraire, perte de couverture, paquet expiré).
- **EF-17** La voie conversationnelle IA (plus tard) n'intervient jamais dans la voie critique.

### Signalements
- **EF-18** Formulaire rapide hors-ligne (route barrée, inondation, travaux, ralentissement, obstacle).
- **EF-19** File locale bornée et chiffrée ; synchronisation au retour du réseau.
- **EF-20** Serveur : déduplication, agrégation, publication après seuil de confirmations.
- **EF-21** Expiration automatique de chaque incident publié.

### Compilation (backend)
- **EF-22** Découpe d'un corridor tampon à partir d'une extraction OpenStreetMap.
- **EF-23** Injection `issued_at`/`expires_at`, checksum, signature.
- **EF-24** Pipeline reproductible (même entrée → même paquet, hors horodatage).

## 7. Exigences non fonctionnelles

- **EN-01 Performance** : calcul d'itinéraire local < 2 s, recalcul < 1 s sur Android d'entrée de gamme (cibles à confirmer).
- **EN-02 Taille** : paquet Ouaga–Bobo avec marge < 100 Mo (à mesurer).
- **EN-03 Autonomie réseau** : routage, voix et signalement fonctionnent à 100 % sans réseau.
- **EN-04 Sobriété** : batterie et mémoire documentées ; données mobiles limitées au téléchargement et à la synchronisation.
- **EN-05 Intégrité** : paquets signés ; aucune donnée non vérifiée n'est chargée.
- **EN-06 Fiabilité du temps** : l'expiration ne dépend pas uniquement de l'horloge système ; horloge monotone, revalidation au prochain contact réseau.
- **EN-07 Vie privée** : position des signalements anonymisée, aucun identifiant persistant, collecte minimale, consentement explicite.
- **EN-08 Robustesse** : GPS imprécis, stockage plein, paquet corrompu, téléchargement interrompu.
- **EN-09 Accessibilité** : lisible en plein soleil, grands éléments tactiles, usage à une main.
- **EN-10 Maintenabilité** : code testé, CI, dépôt documenté.

## 8. Architecture et choix technologiques

Voir [architecture.md](architecture.md) et les [ADR](adr/README.md).

- Client : Kotlin + Jetpack Compose, MapLibre (tuiles hors-ligne) – ADR 0005.
- Routage : GraphHopper (JVM), Valhalla en repli – ADR 0003.
- Pipeline : Python – paquets signés Ed25519 – ADR 0006.
- Serveur : Python (FastAPI), plus tard.
- Données : OpenStreetMap, avec audit de qualité préalable.

## 9. Sécurité et vie privée

- Signature des paquets ; clé privée jamais dans le dépôt.
- File de signalements chiffrée localement et bornée ; transmission chiffrée.
- Anonymisation et agrégation spatiale ; pas de suivi individuel des trajets.
- Anti-spam : seuil de confirmations, limitation de débit, expiration, modération.

## 10. Évaluation et critères d'acceptation

Protocole : [benchmark/README.md](benchmark/README.md).

- **CA-01** Itinéraire complet calculé et suivi sans aucun réseau.
- **CA-02** Trois états de fraîcheur démontrés, y compris après modification de l'horloge système.
- **CA-03** Paquet altéré rejeté.
- **CA-04** Sortie d'itinéraire dans le corridor : recalcul sans réseau.
- **CA-05** Signalement hors-ligne synchronisé, dédoublonné et publié après seuil.
- **CA-06** Tests automatisés d'expiration TTL passants en CI.
- **CA-07** Benchmark terrain exécuté, documenté et reproductible.

## 11. Preuves attendues (portfolio)

ADR courts, dépôt public avec README ouvrant sur démo et chiffres, démo vidéo de 90 secondes, article technique, section « Limites » honnête ([limits.md](limits.md)), retours de 5 à 10 utilisateurs réels.

## 12. Risques

| Risque | Mesure |
|---|---|
| Qualité OSM insuffisante | Audit initial, corrections ciblées, zone pilote restreinte |
| Démarrage à froid des signalements | Valeur principale = fraîcheur bornée |
| Complexité du map-matching | Version simple d'abord, algorithme éprouvé ensuite |
| Horloge système peu fiable | Horloge monotone, revalidation réseau |
| Dérive de périmètre | Gel du MVP, phases 2 et 3 en simple feuille de route |
| Faux signalements | Seuil, expiration, modération |
| Paquets trop volumineux | Mesure, compression, marge ajustable |

## 13. Évolutions futures

- **Phase 2** : fédération de corridors régionaux, profils de routes hétérogènes (bitume, latérite, saison des pluies), voix locale si des modèles existent.
- **Phase 3** : multi-régions, fraîcheur adaptative, interopérabilité avec des moteurs ouverts, voie IA encadrée.

## 14. Glossaire

**Offline-first** : le mode sans réseau est le cas nominal. **Corridor tampon** : itinéraire + marge + alternatives. **TTL** : durée avant bascule d'état. **Map-matching** : recalage GPS sur la route. **Store-and-forward** : stockage local puis envoi différé. **ADR** : note courte justifiant un choix structurant.
