# Fuoco

Lecteur de musique locale pour Android : bibliothèque, playlists, favoris et statistiques d'écoute. L'application marche sans compte ; un compte facultatif synchronise les playlists et les écoutes.

## Installation

Télécharger [`fuoco.apk`](https://github.com/allegroconfuoco/mobile/releases/latest/download/fuoco.apk) sur le téléphone et l'ouvrir. Une version déjà installée est mise à jour sans perdre ses données.

## Développement

Le projet Android (Kotlin, Compose, Media3, SQLDelight) est dans `native/`, à ouvrir avec Android Studio. La variante de développement, « Fuoco Dev », s'installe à côté de l'application publiée.

```bash
cd native
./gradlew installDebug              # installe Fuoco Dev
./gradlew testDebugUnitTest         # tests unitaires
./gradlew connectedDebugAndroidTest # tests sur émulateur
```

L'URL du backend se règle avec la variable d'environnement `EXPO_PUBLIC_API_URL` ou la propriété Gradle `fuoco.apiUrl`. Par défaut : `http://10.0.2.2:8000`, le port 8000 de la machine qui héberge l'émulateur.

## Publication

Un tag `vX.Y.Z` posé sur `main` construit l'APK signé et publie la release GitHub.

## Ancienne version

L'application React Native (1.0 à 3.0.0) est conservée sous le tag `archive/react-native`.
