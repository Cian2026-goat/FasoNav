# Limites assumées

Ce projet documente ce qu'il ne fait pas, ou ne fait qu'imparfaitement.

1. **Pas de trafic temps réel hors-ligne.** Sans connexion, seuls des profils historiques et horaires sont disponibles. Le système ne prétend jamais le contraire.
2. **Données OpenStreetMap inégales au Burkina Faso** : pistes en latérite, sens de circulation, noms de rues, revêtements peuvent manquer ou être inexacts. Un audit de qualité précède tout benchmark.
3. **Précision GPS** réduite en zone dense et à l'arrêt ; le map-matching atténue sans supprimer le problème.
4. **Démarrage à froid des signalements** : peu de contributeurs au début, donc peu de valeur communautaire. La valeur principale du MVP repose sur la fraîcheur bornée, pas sur le crowdsourcing.
5. **Biais des signalements communautaires** : zones plus actives surreprésentées, erreurs et malveillance possibles ; atténués par seuil de confirmations et expiration, jamais éliminés.
6. **Horloge d'appareil** : après un redémarrage, le temps écoulé est inconnu ; l'état devient conservateur jusqu'à revalidation réseau.
7. **Rejeu d'ancien paquet valide** : la signature seule ne l'empêche pas ; la fraîcheur et l'identifiant de version le limitent.
8. **Voix limitée au français** au MVP ; pas de modèle de synthèse fiable en mooré ou dioula.
9. **Android uniquement** au MVP ; pas de version iOS.
10. **Seuils (8 h, 7 jours, marge de corridor)** : hypothèses, à valider par benchmark terrain.
11. **Périmètre géographique** : un corridor pilote, pas de couverture nationale.
