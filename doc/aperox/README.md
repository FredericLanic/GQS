# aperOX : GQS

Présentation « GQS : juger un projet à l'abri, avec Claude Code », sur le modèle de l'aperOX de Ladybug.

- `aperox-gqs.json` : la présentation (26 pages, avec les notes de l'orateur).
- `aperox-gqs.pdf` : le PDF sans les notes.
- `aperox-gqs-avec-notes.pdf` : le PDF avec les notes de l'orateur sous chaque page.

Elle se lit et se modifie avec OX Slides : ouvrir `editor/index.html` (servi en HTTP local, Chrome refuse `file://`),
puis passer en édition (Ctrl+L) et charger le JSON (Ctrl+O, ou la zone « drop JSON »).

Régénérer les PDF, depuis le dossier d'OX Slides (`--comments=on` et les options avant les chemins ; si Puppeteer n'a pas
son Chrome, pointer `PUPPETEER_EXECUTABLE_PATH` vers celui du poste) :

```sh
node generator/pdf.js aperox-gqs.json aperox-gqs.pdf
node generator/pdf.js --comments=on aperox-gqs.json aperox-gqs-avec-notes.pdf
```

À compléter avant la présentation : la date dans le pied de page et le contact de la dernière page. Les chiffres sont ceux du
21/12/2026 (341 tests, 9 étapes sur 13, 36 décisions, essai sur Ladybug : 97,1 %, 18 482 lignes).
