# ADR 0004 : Guidage vocal déterministe, séparé de l'assistant IA

- **Statut :** Proposé
- **Date :** 2026-12-19
- **Exigences liées :** EF-14, EF-15, EF-16, EF-17, EN-03

## Contexte
Les annonces de manœuvre et les alertes de sécurité doivent fonctionner sans réseau,
sans latence imprévisible et sans erreur « inventée ». Un modèle génératif serait
non déterministe, dépendant du réseau ou lourd à embarquer.

## Décision
Deux voies séparées :
1. **Voie critique (obligatoire, hors-ligne) :** moteur de règles local qui transforme
   les manœuvres calculées en phrases, lues par la synthèse vocale embarquée (français au MVP).
2. **Voie conversationnelle (optionnelle, plus tard) :** assistant pour les questions non
   urgentes (« pourquoi cet axe est évité ? »). Elle n'intervient jamais dans la voie critique.

## Alternatives écartées
- **Tout confier à un assistant IA :** rejeté, latence, dépendance réseau, risque d'erreurs.
- **Voix en mooré/dioula dès le MVP :** rejeté, quasi aucun modèle de synthèse disponible ;
  prévu en phase ultérieure.

## Conséquences
- **Positif :** comportement prévisible, testable, utilisable à 100 % hors-ligne.
- **Négatif :** phrases moins naturelles ; une seule langue au départ.
- **Tests :** tests unitaires sur la génération de phrases à partir de manœuvres types.
