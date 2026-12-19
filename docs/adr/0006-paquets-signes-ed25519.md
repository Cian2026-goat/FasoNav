# ADR 0006 : Paquets signés (Ed25519) avec checksum

- **Statut :** Proposé
- **Date :** 2026-12-19
- **Exigences liées :** EF-02, EF-23, EN-05

## Contexte
Un paquet routier téléchargé puis stocké pendant des jours peut être corrompu ou
altéré. Charger un graphe falsifié pourrait mener l'utilisateur vers un itinéraire dangereux.

## Décision
Format conteneur (ZIP) : `manifest.json` + `payload.bin` + `signature.sig`.
Le manifeste contient le SHA-256 du payload, les dates `issued_at`/`expires_at`,
l'identifiant et la région. La signature **Ed25519** couvre les octets exacts du manifeste.
Le client vérifie, dans l'ordre : signature, checksum, taille, validité des dates.
Seule la clé publique est embarquée ; la clé privée reste côté pipeline, jamais dans Git.

Implémentation de référence : `pipeline/src/fasonav_pipeline/package.py`.

## Alternatives écartées
- **Checksum seul :** protège contre la corruption, pas contre l'altération volontaire.
- **RSA :** signatures et clés plus lourdes, aucun avantage ici.

## Conséquences
- **Positif :** intégrité et authenticité vérifiables hors-ligne, paquet auto-descriptif.
- **Négatif :** gestion de la clé de signature (rotation, protection) à organiser.
- **Limite connue :** la signature n'empêche pas le rejeu d'un ancien paquet valide ;
  la fraîcheur (ADR 0001) et l'identifiant de version limitent ce risque.
