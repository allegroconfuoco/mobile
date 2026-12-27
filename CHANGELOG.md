# Changelog

Toutes les modifications notables de **Fuoco** sont documentées dans ce fichier.

Le format est basé sur [Keep a Changelog](https://keepachangelog.com/fr/1.1.0/),
et ce projet suit le [Semantic Versioning](https://semver.org/lang/fr/).

## [Unreleased]

## [4.2.0] - 2026-12-27

Un lecteur en feu, une carte de sa musique où tracer des playlists, et le même volume d'un morceau à l'autre.

### Added

- Le lecteur prend feu : un visualiseur de flammes suit la musique, les graves au centre et les aigus sur les bords, avec des étincelles sur les aigus. La pause le laisse retomber en braises. Avant Android 13, une silhouette plus simple le remplace ; si les animations du téléphone sont désactivées, le feu reste en braises.
- « Carte sonore », dans l'onglet Playlists : chaque morceau est une braise, placée selon son son. En haut l'intense, en bas le calme, à gauche le sombre, à droite le brillant, et les morceaux qui se ressemblent côte à côte. On se déplace d'un doigt, on agrandit à deux, et toucher une braise lance le morceau, suivi de ceux qui sonnent comme lui. La première ouverture écoute toute la bibliothèque en quelques minutes, sur le téléphone et sans rien envoyer ; ensuite, seulement les nouveaux titres.
- « Tracer », sur la carte sonore : on dessine un chemin au doigt, il s'enflamme, puis le feu le parcourt et embrase un à un jusqu'à 20 morceaux. On peut les écouter dans l'ordre ou en faire une playlist.
- Volume égalisé : tous les morceaux s'entendent à peu près aussi fort, sans toucher au bouton du volume. Fuoco mesure une fois le volume perçu de chaque titre, sur le téléphone, en commençant par ceux qui vont être joués ; les fichiers ne sont pas modifiés. Un morceau calme n'est jamais monté au point de saturer.

### Changed

- L'écran de lecture n'affiche plus la pochette : le feu prend sa place, avec le titre (sur deux lignes si besoin) et l'artiste en grand. Glisser devant le feu change toujours de morceau. Les pochettes restent dans les listes, le mini-lecteur et la notification.
- L'application pèse 7,5 Mo au lieu de 3 : elle embarque le modèle qui reconnaît les sons (YAMNet, de Google) pour la carte sonore. Elle ne s'installe plus que sur les téléphones 64 bits.

## [4.1.0] - 2026-12-25

Des playlists composées avec l'IA de son choix, et un lecteur qui répond dès le premier geste.

### Added

- « Créer avec une IA », dans l'onglet Playlists : partage ou enregistre la liste des titres avec la consigne pour l'assistant de son choix, puis colle sa réponse (ou ouvre le fichier rendu) pour créer les playlists. Un aperçu montre les titres reconnus et absents avant de créer quoi que ce soit ; favoris et nombre d'écoutes ne sont joints que si on le demande.

### Fixed

- Faire glisser la pochette ou le mini-lecteur change la musique dès le premier geste. Un geste court changeait l'image et le titre sans changer le morceau joué.
- L'écran de lancement montre le logo rond en entier, avec de la marge : son contour était coupé et la clé de sol touchait le bord.
- L'icône de l'application a un fond sombre, sur lequel le logo rond se détache. Son fond crème se confondait avec le logo et donnait un rectangle clair sur les téléphones à icônes carrées.

## [4.0.0] - 2026-12-25

Fuoco est réécrite en application Android native. Les écrans et les gestes restent ceux de la 3.0.0, avec une application huit fois plus légère.

La mise à jour s'installe par-dessus la 3.0.0 et garde les favoris, les playlists et les écoutes. Il faut seulement se reconnecter une fois pour retrouver la synchronisation.

### Added

- Sauvegarde dans un fichier (favoris, playlists, écoutes et dossiers) et restauration, depuis les Réglages. La restauration ajoute ce qui manque et n'efface rien : on peut désinstaller puis réinstaller sans rien perdre.

### Changed

- Application réécrite en Kotlin : l'APK passe de 24 Mo à 3 Mo.
- Le compte devient facultatif : l'application s'ouvre directement sur la bibliothèque, et la connexion, dans les Réglages, ne sert qu'à synchroniser les playlists et les écoutes.

## [3.0.0] - 2026-11-11

Retour aux basiques : l'application se concentre sur l'écoute, les playlists et les statistiques, et devient plus rapide.

### Added

- Barre d'onglets en bas de l'écran : Morceaux, Playlists, Artistes (avec un sélecteur Artistes / Albums) et Écoutes. Elle reste visible sur tous les écrans, et toucher à nouveau l'onglet actif remonte la liste en haut.
- Recherche globale, accessible par la loupe de chaque onglet : un seul champ cherche à la fois dans les titres, les artistes, les albums et les playlists, sans tenir compte des accents.
- Le bouton « + » de chaque morceau ouvre directement « Ajouter à » : Nouvelle playlist, Favoris, puis les playlists, celles qui contiennent déjà le titre étant cochées. Le même bouton existe sur le mini-lecteur et l'écran de lecture.
- Dans l'écran de lecture, toucher le titre propose d'aller à l'album, à l'artiste ou à la playlist d'où vient la lecture.
- Playlist automatique « Récemment ajoutés », à côté des Favoris.
- Boutons « Lire » et « Aléatoire » en tête des pages artiste, album et playlist, et bouton « Aléatoire » sur toute la bibliothèque.
- Au lancement, le mini-lecteur affiche la dernière écoute à l'endroit où elle s'était arrêtée : un appui sur lecture la reprend.

### Changed

- Le lancement d'un morceau est instantané : l'application ne relit plus le chemin de chaque fichier de la file avant de jouer.
- Démarrage et défilement plus légers : les regroupements par artiste et par album ne sont calculés qu'à l'ouverture de l'onglet Artistes, et les tris sont plus rapides.
- Animations complètes : glisser le mini-lecteur fait défiler les morceaux comme des pages (le titre en cours sort entièrement, le suivant entre à sa place), l'écran de lecture se ferme en le tirant vers le bas, les feuilles d'actions se ferment en les tirant, et les boutons lecture, favori et onglets réagissent avec des transitions continues.
- L'appui long sur un morceau ouvre directement la sélection multiple, dont les actions valent aussi pour un seul titre. En playlist et dans les Favoris, elle propose aussi de retirer les titres.
- L'application affiche uniquement les informations présentes dans les fichiers (titre, artiste, album, pochette). Pour corriger un titre, on corrige le fichier sur ordinateur : la correction apparaît au scan suivant, y compris dans les statistiques et l'historique.

### Removed

- Identification et correction des métadonnées via MusicBrainz, réécriture des tags dans les fichiers et nettoyage des titres. Les corrections enregistrées dans l'application sont effacées à la mise à jour.
- Menu latéral et page d'accueil à tuiles, remplacés par les onglets.
- Playlists automatiques « En boucle » et « Top de l'année », badges, carte de partage des statistiques et écoute privée.
- Permission d'accès à tous les fichiers, qui ne servait qu'à la réécriture des tags.

## [2.3.0] - 2026-08-13

### Added

- Nouvel accueil : une grille de 6 accès rapides (Reprendre, Favoris, En boucle, Top de l'année, puis les playlists les plus récemment modifiées). Le corps de la tuile ouvre la destination, le bouton lecture la joue directement.
- Menu latéral à la place de la barre d'onglets : il regroupe Accueil, Morceaux, Artistes, Albums, Playlists, Favoris, Écoutes et Réglages. Il s'ouvre par le bouton hamburger ou par un glissement depuis le bord gauche de l'écran.
- Glisser une ligne de morceau vers la droite l'ajoute à « Lire ensuite ».
- Bouton d'ajout rapide à droite de chaque morceau : un appui l'ajoute aux favoris, un second ouvre le choix des playlists, un appui long le retire des favoris.
- La sélection multiple est disponible sur tous les écrans de morceaux (artiste, album, playlist, favoris) et plus seulement dans la vue Morceaux. Elle propose six actions groupées : Playlist, Lire ensuite, File d'attente, Favoris, Exclure et Supprimer du téléphone.
- Bouton pour supprimer du téléphone tous les titres exclus d'un coup (Réglages > Bibliothèque), avec un seul dialogue de confirmation du système.
- « Reprendre » restaure maintenant toute la file d'attente, et plus seulement le morceau interrompu : fermer l'application ne fait plus perdre la liste en cours. Les fichiers entre-temps supprimés sont simplement sautés.
- Bandeau d'information sur l'accueil quand l'application n'arrive pas à joindre le serveur, pour distinguer une synchronisation en retard d'un vrai problème.
- Raccourcis recherche et réglages directement dans l'en-tête de l'accueil, la recherche s'ouvrant clavier déployé.
- Icône monochrome pour les icônes thématisées d'Android 13+.

### Changed

- L'APK passe d'environ 100 Mo à 19,7 Mo : une seule architecture processeur au lieu de quatre (les trois autres ne servaient qu'aux émulateurs et aux téléphones d'avant 2016), minification activée, dépendances et polices inutilisées retirées.
- Le bouton de tri ouvre une feuille de choix au lieu de faire défiler les critères un par un : n'importe quel tri est atteignable en un appui.
- La rangée « Récemment ajoutés » de l'accueil met toute la rangée en file d'attente au lieu du seul titre choisi.
- Le mini-lecteur reste affiché en bas de tous les écrans, y compris ceux qui n'étaient pas des onglets auparavant.
- La durée d'un morceau s'affiche en fin de sous-titre (« artiste · album · 3:42 ») pour libérer la place du bouton d'ajout rapide.
- La session reste valide plus longtemps côté serveur, ce qui réduit fortement le nombre de renouvellements de connexion.

### Fixed

- Plus de déconnexions intempestives : une coupure réseau au mauvais moment effaçait la session alors que celle-ci restait valide. L'application s'ouvre désormais sur la bibliothèque locale même en mode avion, au lieu de l'écran de connexion.
- Le tri « Ajouts récents » affichait en réalité l'ordre alphabétique. La date d'ajout est maintenant enregistrée par l'application elle-même, et elle est préservée quand un fichier est renommé ou re-tagué.
- L'icône de l'application s'affichait sur une tuile noire au lieu d'un simple médaillon, et se faisait rogner par les masques circulaires de certains lanceurs.
- Les derniers morceaux mis en favori remontent bien en tête de la liste des favoris.

### Removed

- La reprise de lecture d'un appareil à l'autre est retirée. La synchronisation des playlists et de l'historique d'écoute entre appareils, elle, reste en place.

## [2.2.0] - 2026-07-14

### Added

- Bouton favori (cœur) directement dans le mini-lecteur, sans avoir à ouvrir l'écran Lecture.
- Nouvelle action « Supprimer du téléphone » sur un morceau (doublons, titres qu'on n'aime pas) : passe par le dialogue de confirmation du système Android.

### Changed

- La revue avant gravure des tags (en lot) affiche désormais un résumé des champs qui vont changer sur chaque carte repliée, pour ne déplier que les morceaux qui demandent une vérification.
- Les morceaux avec plusieurs artistes (ex. « Fred again.. & Baby Keem ») sont désormais rattachés à l'artiste principal dans la vue Artistes, au lieu de former une entrée séparée.

### Fixed

- Le raccourci « Tout mettre en MusicBrainz » de la revue avant gravure applique maintenant aussi la pochette proposée (elle restait inchangée auparavant).
- Amélioration de la fiabilité du bouton « titre suivant » dans la notification et sur l'écran verrouillé.

## [2.1.0] - 2026-07-14

### Added

- Nouvel outil « Associer les artistes inconnus » (Réglages > Métadonnées & fichiers, et depuis la page d'un artiste inconnu) : passe en revue les titres sans artiste un par un, avec des propositions MusicBrainz classées par popularité et un geste de swipe pour valider ou passer au suivant. Le fichier en cours peut être écouté directement depuis l'écran.

### Changed

- Les recherches MusicBrainz par titre seul (utilisées par la nouvelle revue) sont désormais classées par popularité réelle de l'artiste plutôt que par ordre aléatoire, pour proposer l'artiste le plus probable en premier.

## [2.0.0] - 2026-07-13

### Added

- Sélection multiple dans la bibliothèque (« Sélectionner » depuis le menu d'un morceau) pour ajouter plusieurs titres à une playlist, les lire ensuite ou les mettre en file d'un coup.
- Ajout de plusieurs titres à la fois à une playlist, y compris directement depuis l'écran de la playlist (recherche + sélection).

### Changed

- L'application répond plus vite dans l'ensemble : changement d'onglet instantané, moins de ralentissements pendant la lecture, tableau de bord des écoutes affiché sans délai.
- En-tête des playlists harmonisé avec celui des albums/artistes ; le menu d'actions sur un morceau est réorganisé (actions courantes d'abord, options avancées dans un sous-menu « Métadonnées »).
- Le réglage « Écoute privée » a déménagé des Écoutes vers les Réglages (Confidentialité).
- Tirer pour rafraîchir relance maintenant à la fois le scan de la bibliothèque et la synchronisation, sur tous les écrans concernés.
- Un appui long sur le mini-lecteur ouvre directement la file d'attente.
- Le bac « Album inconnu » propose désormais un bouton clair pour ranger ses titres via MusicBrainz.

### Fixed

- Réordonner une playlist ou la file d'attente ne fait plus brièvement « sauter » la liste à l'ancien ordre après le lâcher.

## [1.0.0] - 2026-07-12

### Added

- **Lecture** : lecture locale en arrière-plan (notification, écran verrouillé), file d'attente réordonnable par glisser-déposer, lecture aléatoire, répétition (file/piste), minuteur de sommeil, reprise intelligente du morceau précédent.
- **Bibliothèque** : scan du stockage local (pistes/artistes/albums/playlists), tags ID3 + pochettes, recherche et tri, exclusion de dossiers ou fichiers individuels.
- **Playlists & favoris** : création/renommage/suppression/réordonnancement des playlists, favoris locaux.
- **Compte & synchronisation** : inscription/connexion, synchronisation multi-appareils des playlists et de l'historique d'écoute, reprise de lecture entre appareils.
- **Enrichissement MusicBrainz** : récupération automatique de pochettes/métadonnées, correction manuelle, identification d'album (ordre de pistes correct multi-disque, pistes manquantes affichées en fantôme).
- **Édition des fichiers** : gravure des métadonnées corrigées directement dans les MP3 (ID3, restaurable), outils d'édition en lot (associer un artiste, dissocier un album, nettoyer les titres).
- **Statistiques d'écoute** : tableau de bord (temps d'écoute, tops titres/artistes/albums, tendance, heatmap d'habitudes), badges, export des données, carte de partage.
- **Réglages** : vidage du cache, préférences de lecture, gestion du compte.
- **Distribution** : publication de l'APK signé sur les releases GitHub à chaque tag, vérification de version au lancement (mise à jour recommandée ou obligatoire selon la version installée).

[Unreleased]: https://github.com/allegroconfuoco/mobile/compare/v4.2.0...HEAD
[4.2.0]: https://github.com/allegroconfuoco/mobile/releases/tag/v4.2.0
[4.1.0]: https://github.com/allegroconfuoco/mobile/releases/tag/v4.1.0
[4.0.0]: https://github.com/allegroconfuoco/mobile/releases/tag/v4.0.0
[3.0.0]: https://github.com/allegroconfuoco/mobile/releases/tag/v3.0.0
[2.3.0]: https://github.com/allegroconfuoco/mobile/releases/tag/v2.3.0
[2.2.0]: https://github.com/allegroconfuoco/mobile/releases/tag/v2.2.0
[2.1.0]: https://github.com/allegroconfuoco/mobile/releases/tag/v2.1.0
[2.0.0]: https://github.com/allegroconfuoco/mobile/releases/tag/v2.0.0
[1.0.0]: https://github.com/allegroconfuoco/mobile/releases/tag/v1.0.0
