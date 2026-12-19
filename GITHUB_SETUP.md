# Publier ce dépôt sur GitHub (guide pas à pas)

## 1. Personnaliser (2 minutes)
- `README.md` : remplacer `<your-username>` par ton pseudo GitHub (3 occurrences).
- `LICENSE` : remplacer `<Your Full Name>` par ton nom.
- Garder `GITHUB_SETUP.md` dans le dépôt ou le supprimer après lecture.

## 2. Créer le dépôt sur GitHub
Sur github.com, **New repository** :
- Nom : `fasonav`
- Description : *Offline-first road navigation with bounded data freshness, built for Burkina Faso*
- Public, **sans** README, .gitignore ni licence (ils existent déjà).

## 3. Premier envoi
```bash
cd fasonav
git init -b main
git add .
git commit -m "chore: initial project structure, docs, ADRs and pipeline skeleton"
git remote add origin https://github.com/<your-username>/fasonav.git
git push -u origin main
```

Conseil : pour un historique plus lisible, découpe en plusieurs commits
(`docs:`, `feat(pipeline):`, `chore(ci):`) plutôt qu'un seul.

## 4. Configurer le dépôt
- **About** (roue dentée à droite du dépôt) : description + topics
  `offline-first`, `navigation`, `android`, `kotlin`, `openstreetmap`, `burkina-faso`, `routing`.
- **Settings > Branches** : règle de protection sur `main` (Pull Request + CI obligatoires).
- Épingler le dépôt sur ton profil.

## 5. Labels, jalons et issues automatiques
```bash
gh auth login
./scripts/bootstrap_github.sh
```
Puis créer un tableau **Projects** (Kanban : À faire / En cours / Terminé) et y ajouter les issues.

## 6. Ensuite, au fil de l'avancement
- Une branche par fonctionnalité, Pull Request, fusion dans `main`.
- Commits petits et fréquents (Conventional Commits).
- Mettre à jour `CHANGELOG.md`, les chiffres du README et passer les ADR de « Proposé » à « Accepté ».
- Créer la release `v0.1.0` avec l'APK de démonstration dès que le premier build tourne.
