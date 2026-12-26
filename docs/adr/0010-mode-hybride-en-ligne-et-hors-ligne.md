# ADR 0010 : Mode hybride, en ligne par défaut, hors-ligne par téléchargement facultatif

- **Statut :** Proposé
- **Date :** 2026-12-26
- **Complète :** ADR 0001 (fraîcheur), ADR 0002 (corridor tampon), ADR 0009 (routeur embarqué)
- **Exigences liées :** EF-01, EF-05, EF-09, EF-11, EF-13 (modifiées) ; EF-25 à EF-28, EN-11, EN-12 (nouvelles)

## Contexte
Les premières versions du cahier des charges supposaient qu'il fallait télécharger un paquet avant de
naviguer. Or la connectivité varie : une partie des utilisateurs a un réseau suffisant et attend
une application qui fonctionne tout de suite, comme Google Maps ; une autre partie n'a pas assez de
réseau et a besoin de préparer son trajet à l'avance. Imposer le téléchargement à tous serait une
barrière d'entrée inutile pour les premiers.

## Décision
L'application a deux modes, choisis automatiquement et toujours affichés à l'utilisateur :

1. **En ligne (par défaut).** L'utilisateur touche une destination, l'application demande
   l'itinéraire à un service de routage FasoNav et l'affiche immédiatement. Aucun téléchargement
   préalable n'est exigé.
2. **Hors-ligne (facultatif).** Après avoir calculé un itinéraire, ou depuis une zone choisie,
   l'utilisateur peut appuyer sur « Télécharger pour le hors-ligne ». L'application récupère un
   paquet signé (corridor tampon autour de l'itinéraire, ADR 0002) avec sa date d'expiration
   (ADR 0001). Ensuite, le calcul et le recalcul fonctionnent sans réseau, dans ce corridor.

Règles de choix du moteur :
- Pas de réseau : routeur local si un paquet couvre le départ et la destination, sinon message clair
  (« hors réseau et zone non téléchargée »).
- Réseau lent ou instable (délai dépassé, seuil configurable) : bascule vers le paquet local s'il
  existe, avec message explicite.
- Réseau suffisant : service de routage.

Les deux moteurs utilisent le **même modèle de coût** (temps de trajet, pénalité de revêtement) et
sont validés l'un contre l'autre par des tests de parité (ADR 0009).

Honnêteté des données : le service en ligne ne connaît pas non plus le trafic en temps réel ; il
affiche la **date de ses données OpenStreetMap**. Les états de fraîcheur de l'ADR 0001 s'appliquent
aux paquets téléchargés.

Vie privée : le service ne conserve ni positions ni identifiant d'utilisateur ; les journaux ne
contiennent pas de coordonnées (EN-12).

## Alternatives écartées
- **Téléchargement obligatoire :** barrière d'entrée pour les utilisateurs bien connectés.
- **Tout en ligne (sans mode hors-ligne) :** supprime le différenciateur de FasoNav.
- **API de routage publique de tiers pour le mode en ligne :** les serveurs de démonstration ne
  sont pas faits pour une application en production (limites d'usage, disponibilité). Acceptable
  pour un prototype, pas comme dépendance.

## Conséquences
- **Positif :** accueil immédiat sans configuration, mode hors-ligne conservé comme avantage, et le
  paquet devient une conséquence naturelle d'un itinéraire déjà calculé.
- **Négatif :** un service à héberger (coût, disponibilité, mises à jour des données), deux chemins
  de code à tester, une API à versionner.
- **À mesurer :** latence du service contre le calcul local, seuil de bascule en réseau lent,
  taille du corridor selon la marge, coût d'hébergement.

## Exigences ajoutées ou modifiées
- **EF-01 (modifiée)** : le téléchargement d'un paquet est toujours facultatif et déclenché par l'utilisateur.
- **EF-25** : calcul d'itinéraire par le service FasoNav lorsque le réseau est suffisant.
- **EF-26** : téléchargement hors-ligne proposé depuis un itinéraire calculé ou depuis une zone.
- **EF-27** : bascule automatique vers le paquet local si le réseau est absent ou trop lent, avec message explicite.
- **EF-28** : le mode courant (En ligne ou Hors-ligne) et l'âge des données sont visibles en permanence.
- **EN-11** : latence du service de routage mesurée et publiée (p50 et p95).
- **EN-12** : le service ne stocke ni positions ni identifiants ; aucune coordonnée dans les journaux.
