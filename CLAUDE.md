# Fuoco mobile

App Android native (Kotlin, Compose, Media3, SQLDelight), dans `native/`. L'app React Native (1.0 à 3.0.0) est archivée sous le tag `archive/react-native`, son journal dans `docs/journal-react-native.md`.

- Tests : `./gradlew testDebugUnitTest` et, avec un émulateur, `./gradlew connectedDebugAndroidTest`, depuis `native/`.
- La base `fuoco.db` reprend celle des versions React Native : garder la numérotation des migrations et les clés de `app_settings`.
- Release : tag `vX.Y.Z` posé sur `main` (`.github/workflows/release-android.yml`, à ne pas renommer).

## Journal des évolutions

Après chaque évolution mobile, ajouter ici une entrée de 2 phrases (quoi + où), la plus récente en haut, pour garder le suivi d'une conversation à l'autre.

- **Logo rond** (2026-12-25) : le splash réutilise `ic_launcher_foreground` (logo à 62 % de l'image, Android n'en montre que les 2/3 centraux) à la place de `splash_icon.png`, supprimé, et le fond de l'icône passe au sombre de l'app (bordeaux pour Fuoco Dev). La forme extérieure de l'icône appartient au lanceur : un fond transparent n'y change rien, Android le remplit de noir.

- **Glissement du lecteur** (2026-12-25) : dans `ui/player/Playback.kt`, `TrackPager` change de morceau à la fin de l'élan (`TargetedFlingBehavior` qui enveloppe celui du carrousel) et non plus au lever du doigt, où un geste court voyait encore l'ancienne page. Vérifié par `AppTest.chaqueGesteChangeLaMusiqueDesLePremier`, qui échouait avant la correction, et par des gestes `adb` sur émulateur (à partir de 350 px : en dessous, `input swipe` transmet une vitesse nulle).

- **Playlists composées par une IA externe** (2026-12-25) : `playlists/PlaylistExchange.kt` exporte la bibliothèque en texte (consigne, code court par morceau) et relit la réponse JSON, `ui/screens/AssistantScreen.kt` gère partage, collage, fichier et aperçu ; aucune IA ni appel réseau dans l'app, un MCP a été écarté pour l'instant car le serveur ne connaît pas toute la bibliothèque. Le code vient de l'artiste et du titre (`trackCode`, rien en base) et n'est suivi que si le titre annoncé lui ressemble ; vérifié par `PlaylistExchangeTest`, `AppTest` et à la main sur émulateur.

- **Archivage de l'app React Native** (2026-12-25) : code, dépendances et jobs de CI retirés après la publication de la 4.0.0 et la mise à jour réussie du téléphone d'Antonin ; tout reste sous le tag `archive/react-native`. Le journal des versions React Native passe dans `docs/journal-react-native.md`, l'app Kotlin reste dans `native/`.

- **Réécriture Kotlin, lot 5 — CI et release** (2026-12-25) : `release-android.yml` construit désormais `native/` (tests, signature et version lues dans l'environnement par `app/build.gradle.kts`, signature comparée à celle de la dernière release avant publication) et `ci.yml` gagne un job `native` ; ⚠️ ne pas renommer `release-android.yml`, son numéro d'exécution sert de `versionCode`. APK release signé de 3,0 Mo lancé sur émulateur avec 1 534 titres (démarrage à froid : 443 ms en médiane) ; build de test vert sur GitHub (exécution n° 8, même signature que la 3.0.0) et app essayée par Antonin sur son téléphone.

- **Réécriture Kotlin, lot 4 — sauvegarde, compte facultatif et synchronisation** (2026-12-25) : sauvegarde et restauration dans un fichier JSON (`native/app/src/main/kotlin/…/data/Backup.kt`, qui ajoute ce qui manque et n'efface rien), compte et synchronisation des playlists et des écoutes (`account/`, sans bibliothèque réseau) et invite de mise à jour (`update/`) ; l'app s'ouvre sans connexion. Vérifié par 76 tests JVM, 15 tests sur émulateur et à la main contre le backend local : sauvegarder, désinstaller, réinstaller et restaurer rend les mêmes playlists, favoris et écoutes, et une playlist créée hors ligne part au retour du réseau.

- **Réécriture Kotlin, lot 3 — interface complète** (2026-12-25) : tous les écrans de la v3 en Compose sans Material ni bibliothèque de navigation (`native/app/src/main/kotlin/…/ui/` : `App.kt`, `Navigator.kt`, `screens/`, `player/`, `components/`), statistiques calculées dans `history/Stats.kt` et export par le sélecteur de fichiers du système. Vérifié par 57 tests JVM, 13 tests sur émulateur (dont `AppTest`, qui touche l'app comme un doigt) et un tour visuel de chaque écran ; APK release de 3,0 Mo contre 24 Mo en 3.0.0.

- **Réécriture Kotlin, lot 2 — bibliothèque, lecteur et écoutes** (2026-12-25) : scan MediaStore en deux passes, tags ID3, regroupements, favoris, playlists et lecteur Media3 (file, mélange, reprise, minuteur, historique) portés dans `native/app/src/main/kotlin/…/{library,player,playlists,history,data}` ; l'interface et `PlaybackService` partagent directement le même ExoPlayer (`player/Player.kt`), sans file miroir. `modification_time` à NULL signifie désormais « tags à relire », donc un scan interrompu reprend, et `TrackRegistry.relink()` rend les playlists jouables quand les ids MediaStore changent ; vérifié par les tests JVM (`native/app/src/test`) et `PlaybackTest` sur émulateur.

- **Réécriture Kotlin, lot 1 — socle dans `native/`** (2026-12-25) : projet Android natif (Compose, SQLDelight, thème Forge) à côté de l'app React Native, qui reste publiable jusqu'à la bascule ; il ouvre en place `files/SQLite/fuoco.db` (v17, reprise depuis la v8) et garde l'`applicationId`. Vérifié sur émulateur par `LegacyDatabaseTest` (bases produites par le vrai `db.ts` 2.3.0 et 3.0.0) et par une installation par-dessus l'APK React Native de debug ; ⚠️ Compose reste au BOM 2026.09.00 tant que le SDK 37.1 n'est pas installé.
