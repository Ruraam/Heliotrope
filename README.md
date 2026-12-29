# Héliotrope

Portage APK Android du jeu widget Omalauncher **Héliotrope — L'Éveil du Jardin Endormi**.

- Source widget : [Ruraam/DebAI-Launcher `Widgets/Games/99-heliotrope.owl`](https://github.com/Ruraam/DebAI-Launcher/blob/main/Widgets/Games/99-heliotrope.owl)
- Plan : [docs/plan-portage-apk-heliotrope-2026-12-29.md](https://github.com/Ruraam/DebAI-Launcher/blob/docs/audits-muse/docs/plan-portage-apk-heliotrope-2026-12-29.md)

## Lot 2 (état actuel)
- Portage complet de la logique du widget (équilibrage inchangé) : bourgeons de cristal qui éclosent sous le rayon, ombres qui ciblent/fanent les fleurs, rayon qui brûle les ombres, vagues progressives, combos, 3 éclats de vie, score.
- Tactile : un doigt dirige le rayon, relâcher fige le temps du jardin, reprendre relance.
- HUD : vague, fleurs écloses, score, éclats, combo, record.
- Score/meilleur score/vague persistants localement.
- Rendu GPU des fleurs cristallines et des ombres (fidèle à la direction artistique du widget) + île/rayon/soleil GPU.
- CI GitHub Actions : build APK release, signature permanente, artefact + SHA-256.

## Lot 1
- Squelette APK, île GPU, rayon, écran titre, boucle 60 fps + compteur debug.

## Build local
```bash
gradle :app:assembleRelease
```
APK : `app/build/outputs/apk/release/app-release.apk`
