# Héliotrope

Portage APK Android du jeu widget Omalauncher **Héliotrope — L'Éveil du Jardin Endormi**.

- Source widget : [Ruraam/DebAI-Launcher `Widgets/Games/99-heliotrope.owl`](https://github.com/Ruraam/DebAI-Launcher/blob/main/Widgets/Games/99-heliotrope.owl)
- Plan : [docs/plan-portage-apk-heliotrope-2026-12-29.md](https://github.com/Ruraam/DebAI-Launcher/blob/docs/audits-muse/docs/plan-portage-apk-heliotrope-2026-12-29.md)

## Lot 1 (ce dépôt, état actuel)
- APK Android Kotlin, 1 Activity, `SurfaceView` + OpenGL ES 2.0, zéro moteur, zéro dépendance lourde.
- Île cristalline facettée rendue en GPU (maillage triangles, éclairage diffus), soleil + rayon lumineux.
- Écran titre fidèle au widget.
- Boucle de jeu continue avec mesure FPS affichée en debug (cible 60 fps soutenus S24+).
- CI GitHub Actions : build APK release, signature permanente (keystore dédiée), artefact + SHA-256.
- Gameplay/équilibrage non modifiés (logique complète au lot 2).

## Build local
```bash
gradle :app:assembleRelease
```
APK : `app/build/outputs/apk/release/app-release.apk`
