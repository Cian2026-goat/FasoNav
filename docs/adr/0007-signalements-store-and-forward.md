# ADR 0007 : Signalements en store-and-forward, anonymisés et agrégés

- **Statut :** Proposé
- **Date :** 2026-12-19
- **Exigences liées :** EF-18, EF-19, EF-20, EF-21, EN-07

## Contexte
Les incidents routiers (route barrée, inondation, travaux) sont signalés sur le terrain,
souvent hors couverture. Les signalements communautaires risquent le spam, les erreurs
et l'atteinte à la vie privée (position précise liée à une personne).

## Décision
- Les signalements sont stockés dans une **file locale chiffrée et bornée**, puis envoyés
  automatiquement au retour du réseau.
- Aucun identifiant utilisateur persistant ; la position est arrondie/agrégée spatialement.
- Côté serveur : **déduplication**, publication d'un incident seulement après un
  **seuil de confirmations concordantes**, et **expiration automatique** de chaque incident.
- Au MVP, la synchronisation est simulée par export/import de fichier ; le serveur vient ensuite.

## Alternatives écartées
- **Publication immédiate de chaque signalement :** rejeté, spam et faux signalements.
- **Comptes utilisateurs obligatoires :** rejeté, frein à l'adoption et risque pour la vie privée.

## Conséquences
- **Positif :** fonctionne hors-ligne, limite les abus, protège la vie privée.
- **Négatif :** délai avant publication ; démarrage à froid (peu de contributeurs au début).
- **À définir :** seuil de confirmations et durée de vie par type d'incident.
