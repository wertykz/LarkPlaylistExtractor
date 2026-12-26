# LarkPlaylistExtractor

Application Android native en Kotlin qui détecte les playlists audio présentes sur l’appareil, affiche leurs chansons et permet de les exporter en TXT ou JSON.

## Fonctionnalités

- Compatible Android 13 et versions ultérieures.
- Lecture locale via `MediaStore`, sans backend et sans connexion Internet.
- Affichage des playlists et des titres, artistes, albums et durées.
- Export via le sélecteur de fichiers Android.
- Formats d’export : `.txt` et `.json`.

Les playlists affichées sont uniquement celles que le fournisseur `MediaStore.Audio.Playlists`
rend réellement accessibles à l’application. L’application ne déduit pas qu’une playlist vient
de Lark Player et ne peut donc pas confirmer la visibilité des playlists Lark sans observation
sur un appareil concerné. Si Lark Player les publie dans MediaStore, elles apparaîtront ici ;
sinon elles resteront absentes.

## Compiler localement

Prérequis : JDK 17, Android SDK avec Android 13 ou plus récent, et Gradle 8.10.2.

```bash
./gradlew --no-daemon assembleDebug
```

L’APK est généré dans `app/build/outputs/apk/debug/app-debug.apk`.

## GitHub Actions

Le workflow `.github/workflows/build.yml` compile automatiquement l’APK debug sur chaque push vers `main` ou `master`, ainsi que sur les pull requests. L’APK est disponible dans l’artifact `LarkPlaylistExtractor-debug-apk` depuis GitHub → Actions → exécution du workflow → Artifacts. Le fichier téléchargé contient `app-debug.apk`.

Aucune clé, aucun mot de passe et aucune donnée sensible ne sont requis.-
