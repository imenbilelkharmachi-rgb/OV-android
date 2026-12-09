---
type: schema
title: Formats Markdown du module Advice
---

# Schémas des fichiers `.md` (source unique du contenu)

Tout le **texte** des conseils et du wiki provient exclusivement de fichiers Markdown
sous `core/advice/src/main/resources/advice`. Kotlin ne définit que la grille contextuelle
déterministe (axes et variantes) ; aucun texte de conseil n'est codé en dur.

## 1. Knowledge — `advice/knowledge/<lang>/<scope>.md`

- `<lang>` ∈ {fr, ar, en} ; `<scope>` = `base` (dictionnaire commun) ou une clé de module.
- Frontmatter obligatoire : `type: knowledge`, `lang`, `scope`.
- `# Dictionary` : tableau `| key | text |`. Une entrée par ligne, clés **uniques**.
- `# Templates` : une section `## <module.famille>` par modèle, avec `### title` (une ligne)
  puis `### body` (lignes jointes par `\n`). Modèles **uniques**, titre et corps non vides.
- Emplacements `{slot}` résolus depuis les paramètres de la famille ; les valeurs non
  numériques sont traduites via le dictionnaire (base + module fusionnés).
- Règle anti-doublon : chaque modèle doit exploiter **tous** les axes de sa grille, sinon
  des variantes rendent un texte identique. Les traductions d'un même axe doivent être
  distinctes entre elles.

## 2. Wiki — `advice/wiki/...`

- `manifest.md` : frontmatter `type: wiki-manifest` ; tables `# Sections` et `# Articles`
  (`| id | order |`). Identifiants neutres, communs aux trois langues.
- `<lang>/index.md` : `type: wiki-index`, introduction de l'accueil.
- `<lang>/<section>/_section.md` : `title`, `category`, description.
- `<lang>/<section>/<article>.md` : frontmatter `type: wiki-article`, `id`, `lang`, `title`,
  `summary`, `category`, `modules`, `priority`, `sources`, `related` ; corps Markdown.
- Ajouter un article = 3 fichiers (fr/ar/en) + 1 ligne au manifeste. Les liens `related`
  et les liens relatifs doivent pointer vers des identifiants existants.

## 3. Rendu et direction

- Sous-ensemble Markdown rendu : titres 1–6, paragraphes, listes (puces/ordonnées, chiffres
  arabo-indiens acceptés), citations, tableaux (pipes échappés `\|`), code, séparateurs ;
  gras/italique/code/liens en ligne.
- Direction pilotée par la langue de CONTENU : ar → RTL, fr/en → LTR (`AdviceDirection`).
  Les blocs de code restent en LTR. La recherche est normalisée (diacritiques/chiffres
  arabes, casse, espaces) via `TextNormalizer`, sans jamais altérer le stockage.