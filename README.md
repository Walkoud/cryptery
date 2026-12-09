# Cryptery

Galerie **chiffrée, 100 % hors ligne** pour Android (Kotlin + Jetpack Compose).

Toutes les photos et vidéos sont chiffrées sur l'appareil, dans le stockage privé de
l'application. On y accède uniquement après saisie d'un **code PIN**. Aucune connexion
réseau n'est possible : le manifeste ne demande **même pas la permission INTERNET**.

---

## Fonctionnalités

| Fonction | Détail |
|---|---|
| Coffre chiffré | AES-256-GCM, conteneur par blocs de 64 Ko, lecture/seek aléatoire |
| Code d'accès | PIN 4–8 chiffres, PBKDF2-HMAC-SHA256 (150 000 itérations) → clé de données aléatoire |
| Import | Sélecteur de photos système (aucune permission), SAF, ou **« Partager vers Cryptery »** depuis n'importe quelle galerie |
| Montage vidéo | Fusion de plusieurs vidéos, rognage, découpe (split), réordonnancement — rendu local via Media3 Transformer |
| Tags | Ajout / retrait en masse sur la sélection |
| Description | Par média, ou appliquée à toute la sélection (remplacer ou ajouter) |
| Albums | Création, renommage, suppression ; plusieurs albums par média. Onglet **Tags** : chaque tag devient un album automatique |
| Dates | Date d'origine conservée (EXIF, MediaStore, métadonnées vidéo) et utilisée pour le tri et l'affichage |
| Recherche | Nom, tags, **nom d'album**, description, **nom de personne** — insensible aux accents |
| Filtres avancés | Type (images seules / vidéos seules), tags inclus, **tags exclus**, **personnes exclues**, **durée des vidéos** (plus/moins de X s), tri |
| Sélection multiple | Appui long, puis glisser le doigt sur les voisins ; « Tout sélectionner » sur le résultat filtré |
| Visages | Détection ML Kit + empreinte FaceNet (TFLite), regroupement local par similarité — **désactivable** dans Réglages |
| Personnes | Sélection multiple (appui long) → fusionner des groupes, taguer, ranger en album, supprimer |
| Auto-rangement | « 1 album par personne » / « Taguer avec son nom » |
| Lecture vidéo | ExoPlayer branché sur un `DataSource` qui déchiffre à la volée (aucun fichier en clair) ; panneau d'infos masqué pour ne pas gêner les contrôles |
| Export | Vers `Download/Cryptery` (Android 10+) |
| Vie privée | `FLAG_SECURE` (captures d'écran bloquées), verrouillage automatique en arrière-plan |
| Bouton retour | Ne quitte jamais l'application : il remonte l'historique interne (vidéo → galerie → filtres → accueil) |

## Sécurité, en deux mots

```
PIN ──PBKDF2(salt, 150k)──> KEK ──AES-GCM──> DEK (256 bits, aléatoire)
                                              │
                        ┌─────────────────────┴──────────────────────┐
                    médias (blocs 64 Ko)              métadonnées (JSON chiffré)
```

* Le PIN n'est **jamais** stocké : seule une clé enveloppée sert de vérificateur
  (un mauvais PIN échoue sur l'authentification GCM).
* Changer le PIN ne ré-chiffre que 32 octets (la DEK est ré-emballée) → instantané.
* Les vignettes et les recadrages de visages sont eux aussi chiffrés.
* Les métadonnées (tags, albums, descriptions, empreintes faciales) sont dans un blob
  JSON chiffré, écrit de façon atomique.
* Une clé perdue = données définitivement illisibles. C'est le prix du chiffrement local.

## Que se passe-t-il quand on ajoute un média ?

**C'est une copie, pas un déplacement.** Le fichier d'origine reste dans la galerie du
téléphone ; Cryptery en chiffre une copie dans son stockage privé (AES-256-GCM).
Conséquences :

* le média est **en double** sur le téléphone (galerie + coffre) tant que vous ne
  supprimez pas l'original ;
* supprimer un média dans Cryptery ne touche jamais la galerie d'origine, et inversement ;
* l'import ne demande **aucune permission** : l'accès aux fichiers choisis (partage,
  sélecteur système) est accordé par le système, média par média.

Le seul cas où Cryptery supprime l'original, c'est si vous cochez explicitement
**« Supprimer les originaux de ma galerie »** dans l'assistant d'après-import. La
suppression passe alors par `MediaStore.createDeleteRequest` : **Android affiche sa propre
fenêtre de confirmation** (« Autoriser Cryptery à supprimer 3 photos ? »), et rien n'est
supprimé sans votre accord. Ce n'est proposé que pour les médias que le système accepte de
supprimer (URI MediaStore brutes) et à partir d'Android 11.

## Assistant juste après l'import

Dès qu'un import se termine (partage, sélecteur photos ou fichiers), une fenêtre propose :

* un champ **Tags** (avec les tags existants en un clic) ;
* **Ajouter à un album** (album existant ou nouveau, créé à la volée) ;
* la case **Supprimer les originaux de ma galerie** quand c'est possible ;
* deux boutons : **Appliquer** ou **Plus tard** (les médias sont déjà dans le coffre,
  on pourra les ranger depuis la sélection multiple).

## Partager vers Cryptery

Une image ou une vidéo partagée depuis la galerie du téléphone (ou toute autre application)
arrive en `ACTION_SEND` / `ACTION_SEND_MULTIPLE`. Comportement :

* coffre **verrouillé** → l'écran de code indique « N média(s) reçu(s) par partage », et
  l'import se lance automatiquement juste après le déverrouillage ;
* coffre **ouvert** → import immédiat, avec la barre de progression habituelle.

## Filtres avancés

Le bouton **Filtres** (à côté des puces rapides) ouvre un panneau avec :

* **Type de média** : Tout / Images / Vidéos (recherche limitée à un seul type) ;
* **Tags inclus** : le média doit avoir tous ces tags ;
* **Sans ces tags (exclus)** : un média portant l'un de ces tags est écarté — c'est la
  négation, combinable avec la recherche texte ;
* **Sans ces personnes (exclues)** : retire les médias où figure un visage sélectionné ;
* **Durée des vidéos** : curseur début/fin (0 à 10 min) et raccourcis « plus de / moins
  de 5 s, 15 s, 30 s, 1 min, 3 min ». Dès qu'une borne est posée, seules les vidéos
  correspondantes restent (les photos sont écartées) ;
* **Tri** : récents, anciens, nom, taille.

Les exclusions actives apparaissent sous forme de puces « ≠ … » retirables d'un tap, et le
bouton affiche le nombre de filtres actifs. « Tout effacer » remet tout à zéro.

## Sélections

**Galerie — sélection au glissement :** appui long sur un média puis, sans relâcher, glissez
le doigt sur les médias voisins : ils sont ajoutés à la sélection (et retirés si vous avez
démarré sur un média déjà sélectionné). Un simple appui ouvre le média ; dès qu'une
sélection existe, un appui coche/décoche.

**Visages — sélection multiple :** appui long sur une personne, puis appui sur les autres
(ou « tout sélectionner »). La barre du bas propose :

* **Fusionner** : regroupe plusieurs groupes de visages en un seul (le plus gros garde son
  nom) — utile quand la même personne a été scindée en deux groupes ;
* **Taguer** : applique le nom de chaque personne sélectionnée comme tag sur ses médias ;
* **Album** : range tous les médias des personnes sélectionnées dans un album existant ou
  un nouvel album ;
* **Supprimer** : supprime les groupes (les médias restent dans le coffre).

## Albums et albums de tags

L'onglet Albums a deux volets (onglets en haut) :

* **Albums** : les collections manuelles. Le bouton « ＋ Nouvel album » est en haut de la
  liste, toujours visible même avec des dizaines d'albums (et en pied fixe dans le
  sélecteur d'album des dialogues, y compris dans l'assistant d'après-import) ;
* **Tags** : **chaque tag est un album automatique** (vignette de couverture, nombre de
  médias, tri par nombre). Un tap ouvre la galerie filtrée sur ce tag ; le menu ⋮ permet
  de renommer le tag partout dans le coffre ou de le retirer de tous les médias.

## Éditeur vidéo

Bouton **Éditer** de la barre de sélection (dès qu'au moins une vidéo est sélectionnée) ou
**Éditer** dans la fiche d'une vidéo.

* Les clips sont placés **du plus ancien au plus récent** (ordre d'import) et restent
  réordonnables avec ↑ ↓.
* **Aperçu en direct** : chaque extrait affiche l'image de la vidéo à l'instant où se trouve
  le curseur manipulé (début ou fin), décodée à la volée depuis le coffre (débounce 70 ms).
  **Un tap sur cette vignette lit la vidéo** (depuis le début de l'extrait) dans une fenêtre
  de lecture.
* **Rognage** : deux curseurs par extrait. **Découpe** (✂) : la fenêtre de coupe montre
  l'image exacte du point de coupe ; on valide, puis on retire une moitié ou on réordonne.
* **Fusion** : rendu local (Media3 Transformer) avec ré-encodage H.264/AAC, puis le
  résultat est **chiffré et ajouté au coffre** sous le nom `Montage_AAAAMMJJ_HHMMSS.mp4`.
  L'original n'est pas modifié.
* Pendant le rendu, un fichier temporaire en clair existe dans le cache **privé** de
  l'application, puis il est supprimé. Les sources, elles, ne sont jamais déchiffrées sur
  disque : le Transformer lit le coffre via le même `DataSource` que le lecteur.

## Paramètres d'affichage

Bouton **⚙ Paramètres** dans la barre du haut (aussi dans le menu ⋮ → Réglages) :

* **Grouper les médias par jour** (activé par défaut) : la galerie insère un **en-tête de
  date** (« Aujourd'hui », « Hier », puis « Dimanche 6 décembre 2026 ») suivi du nombre de
  médias, et **espace les groupes** de 16 dp. Le groupement suit la date réelle des médias
  (`takenAt`) et ne s'applique que si le tri est par date.
* **Taille des vignettes** : Compact (grille plus dense), Normal (défaut), Grand
  (vignettes ~150 dp).
* **Bouton « remonter en haut »** : dès que la galerie est descendue, un bouton rond avec une
  flèche apparaît au centre en bas ; un tap ramène en haut de la liste (animation).
  Il disparaît tout seul une fois en haut.
* **Reconnaissance des visages** : activable/désactivable (voir plus bas).

Les trois réglages sont persistés (`SharedPreferences` « cryptery_settings ») et appliqués
immédiatement.

## Verrouillage automatique

Réglages → **Verrouillage automatique** : `Immédiat` (défaut, comportement historique),
`30 s`, `1 min`, `5 min`, `Jamais`. Le délai s'applique au passage de l'app en
arrière-plan : au retour, si le temps écoulé dépasse la limite, le coffre se reverrouille
(passerelles système comme le sélecteur de fichiers restent exemptées).

## Masquer des tags / albums par défaut

Réglages → **Masquer par défaut dans la galerie** : on choisit des tags et/ou des albums ;
les médias correspondants **disparaissent de la galerie par défaut**. Ils restent
accessibles : une recherche texte, l'ouverture de l'album/tag concerné, le bouton
« N masqué(s) » dans la galerie, ou « Tout réafficher » dans les réglages.

## Reconnaissance des visages (local)

**Optionnelle.** Menu ⋮ → **Réglages** → interrupteur « Reconnaissance des visages »
(également présent dans l'écran Visages). Désactivée : plus aucune analyse à l'import,
l'onglet **Visages** disparaît de la barre du bas, le modèle 23 Mo n'est pas chargé
(imports plus rapides, moins de mémoire). Les groupes déjà créés sont conservés et
reviennent si vous réactivez.

* **Détection** : ML Kit Face Detection, modèle **embarqué** dans l'APK (pas de Play Services,
  pas de téléchargement).
* **Empreinte** : `facenet.tflite` (~23 Mo) embarqué dans `app/src/main/assets/`.
  La taille d'entrée, le type de tenseur et la dimension de sortie sont lus au chargement :
  le modèle peut être remplacé par un autre `.tflite` sans changer le code.
* **Regroupement** : similarité cosinus avec les centroïdes existants, seuil réglable
  (0,40 – 0,85, défaut 0,62) et bouton « Regrouper à nouveau ». On peut renommer une
  personne, fusionner deux groupes, taguer ou ranger automatiquement en album.

## Compiler

Pré-requis : JDK 17, Android SDK (plateforme 35 + build-tools 35).

```bat
REM local.properties  ->  sdk.dir=C:/Android/sdk
cd Cryptery
gradlew.bat assembleDebug
REM APK : app\build\outputs\apk\debug\app-debug.apk
```

Un APK déjà compilé et signé (clé de debug) est fourni à la racine :
**`Cryptery-debug.apk`** (Android 8.0+ / minSdk 26).

```bat
adb install -r Cryptery-debug.apk
```

Tests unitaires (format chiffré, recherche) :

```bat
gradlew.bat testDebugUnitTest
```

Pour une version signée « release », créez un keystore et complétez `signingConfigs`
dans `app/build.gradle.kts`, puis `gradlew.bat assembleRelease`.

## Structure

```
app/src/main/java/com/cryptery/vault/
├── crypto/
│   ├── Crypto.kt        PBKDF2 + AES-GCM
│   ├── VaultFormat.kt   conteneur chiffré à blocs, VaultReader (accès aléatoire)
│   └── Keyring.kt       PIN → KEK → DEK (SharedPreferences)
├── data/
│   ├── Model.kt         entités, embeddings, moteur de recherche
│   ├── MetaStore.kt     métadonnées chiffrées (StateFlow + écriture atomique)
│   ├── VaultStore.kt    import, vignettes, miniatures de visages, MediaDataSource
│   └── Repo.kt          import, tags, albums, visages, export
├── faces/FaceEngine.kt  ML Kit + FaceNet TFLite
├── media/
│   ├── VaultDataSource.kt   DataSource ExoPlayer déchiffrant
│   ├── VideoPlayer.kt       lecteur vidéo
│   └── VideoComposer.kt     montage (Transformer) : concat, trim, rendu
├── ui/                  Compose : LockScreen, Gallery, Detail, Albums, Faces,
│                        VideoEditor, dialogs
├── VaultViewModel.kt    état, déverrouillage, imports, travaux longs
└── MainActivity.kt      FLAG_SECURE + verrouillage automatique
app/src/test/java/...    tests JVM (round-trip chiffrement, lecture aléatoire, recherche)
```

## Ce qui a été vérifié

* `gradlew assembleDebug` et les 8 tests unitaires passent.
* Sur un émulateur Android 14 : création du PIN, verrouillage/déverrouillage, import de
  5 photos + 1 vidéo via le sélecteur système, vignettes, détail, tags en masse,
  recherche, détection de visages (1 personne regroupée sur 2 portraits), renommage,
  création automatique d'album, lecture vidéo depuis le conteneur chiffré.
* **Partage** depuis l'app Fichiers vers Cryptery : écran de code avec « 1 média reçu par
  partage », puis import automatique après déverrouillage.
* **Montage** : 2 vidéos sélectionnées → éditeur ordonné (ancien → récent), découpe du
  premier clip en deux, fusion des 3 extraits → nouveau média chiffré de 0:07, lu
  immédiatement dans le lecteur (H.264 décodé depuis le conteneur).
* **Lecteur vidéo** : ouverture sans panneau d'infos en bas (les contrôles du lecteur restent
  accessibles) ; le panneau s'ouvre avec « Infos ». Sur une image, il reste affiché.
* **Bouton retour** : détail → galerie, puis reste dans l'application (activité toujours
  au premier plan) ; retour depuis l'éditeur → écran précédent.
* **Assistant d'après-import** : après un import, la fenêtre s'ouvre ; un clic sur un tag
  suggéré + « Nouvel album… » + nom + « Appliquer » crée l'album et applique le tag
  (vérifié : 2 albums, recherche retrouvant le média par son tag).
* **Sélection au glissement** : appui long sur le 1er média puis glissement vers la
  droite → 3 sélectionnés ; depuis une sélection complète (9), le même geste en retire 3
  (6 restants).
* **Filtres avancés** : exclusion du tag « vacances… » → 3 / 9 médias, puce « ≠ vacances… »
  affichée et badge « Filtres (1) ».
* **Filtre de durée** : « plus de 5 s » → 2 / 11 médias (les deux montages de 0:07 et 0:10),
  puce « Vidéo >= 5s » ; test unitaire couvrant plus de / moins de / intervalle.
* **Aperçu de coupe** : éditeur ouvert sur une vidéo → vignette d'aperçu à l'instant du
  curseur, puis « Couper » → « Image à 0:01 » dans la fenêtre de découpe.
* **Albums** : bouton « Nouvel album » toujours visible en haut de la liste ; dans
  l'assistant d'après-import, « ＋ Nouvel album… » est le **premier** élément du menu.
  Onglet **Tags** : le tag « vacances… » apparaît comme album automatique (6 médias) et
  l'ouvrir filtre la galerie (6 / 10).
* **Dates d'origine** : une photo dont l'EXIF indique 2019 est affichée
  « 04/05/2019 12:34 · importé le 06/12/26 » et se range à sa place chronologique.
* **Aperçu de l'éditeur** : un tap sur la vignette ouvre « Lecture · … » avec le lecteur.
* **Aperçu du montage complet** : bouton « Aperçu » → les extraits sont enchaînés dans le
  lecteur (playlist ExoPlayer avec clipping), durée totale affichée, sans aucun rendu.
* **Après fusion** : fenêtre « Montage enregistré » avec tags + album pour le montage et la
  case « Ranger les 2 clips utilisés dans l'album « trash_edited » » (cochée par défaut) ;
  appliqué → album **trash_edited** créé avec les clips d'origine (vérifié : 3 albums,
  trash_edited = 2 médias, 11 médias au total). Une troisième case cochée par défaut,
  « Et les retirer de leurs albums », les sort de tous leurs autres albums (y compris celui
  du montage) avant de les ranger dans `trash_edited`.
* **Tags hérités** : le champ tags du dialogue est pré-rempli avec la réunion des tags des
  clips fusionnés (« Tags repris des clips fusionnés (modifiables) »), librement modifiable
  avant d'appliquer — vérifié : montage sorti avec « tagtest, vacancesvacances ».
* **Clips nettoyés** : seconde case « Et leur retirer leurs autres tags » (cochée par
  défaut) → les clips sources ne gardent que le tag `trash_edited` et ne polluent plus
  recherches/filtres — vérifié : filtre tag « tagtest » → 2 / 14 (montage + photo), le clip
  source n'apparaît plus.
* **Dernière image d'une vidéo** : lecteur → Infos → « Dernière image » ; la dernière frame
  (durée − 150 ms, décodage précis) est enregistrée comme nouvelle photo chiffrée, avec les
  tags et albums de la vidéo — vérifié : 2 images créées, 480×270 (résolution de la vidéo),
  contenu réel (moyenne RGB 124, 11 582 couleurs, pas une frame noire).
* **Plein écran sur une image** : un tap sur la photo masque la barre du haut et le panneau
  d'infos (il ne reste que l'image), un second tap les ramène — vérifié par la hiérarchie UI
  (plus aucun bouton Retour/Tags/Infos en plein écran).
* **Verrouillage automatique** : réglé sur 30 s → 4 s en arrière-plan laisse le coffre
  ouvert (galerie 14/14 au retour), 36 s le reverrouille (écran « Coffre verrouillé »).
* **Masquage par défaut** : tag `trash_edited` masqué → galerie **13 / 14 médias** avec une
  puce « 1 masqué » ; un tap sur la puce → « Masqués affichés » et 14 / 14.
* **Remonter en haut** : après deux glissements vers le bas → bouton « Remonter en haut »
  centré en bas (x 511-572 pour un écran de 1080) ; un tap → retour au premier média
  (« Hier ») et le bouton disparaît.
* **Groupement par jour** : en-têtes « Hier · 1 média » puis « Dimanche 6 décembre ·
  12 médias », désactivation → grille continue ; taille « Grand » → 2 colonnes de 524 px,
  « Normal » → 3 colonnes de 346 px (mesuré dans la hiérarchie UI de l'émulateur).
* **Visages désactivables** : Réglages → off → l'onglet Visages disparaît (barre réduite à
  Albums + Galerie) ; réactivation → l'onglet revient.
* **Défilement** : après lecture d'un média, le retour conserve la position de la grille.
* **Visages multi-sélection** : seuil à 0,84 + « Regrouper à nouveau » → 4 personnes ;
  appui long sur deux d'entre elles → barre d'actions (« 2 personnes sélectionnées »,
  « 2 médias concernés ») ; « Fusionner » → 3 personnes.
* Non vérifié : rendu visuel exact (l'émulateur était sans écran, donc pas de capture),
  et le comportement sur un vrai téléphone avec de gros volumes.

## Limites connues / pistes

* Le montage ré-encode (pas de copie de flux) : sur un long montage, c'est lent et cela
  peut réduire la qualité. Vivement une option « copie sans ré-encodage » quand les
  clips partagent le même codec.
* Les médias partagés restent aussi dans la galerie d'origine (les supprimer demanderait
  une permission système ; ce n'est pas fait).

* Pas de déverrouillage biométrique (ajoutable : emballer la DEK avec une clé Keystore
  `setUserAuthenticationRequired`).
* Import par lots limité à la limite du sélecteur système (souvent 150 par session).
* Les vidéos ne sont analysées que sur une image (1 s) pour les visages.
* Pas de tri/dédoublonnage par date EXIF ni de « corbeille ».
* Sauvegarde impossible par design : `android:allowBackup="false"`. Perdre le téléphone
  ou le PIN = perdre les fichiers (c'est le principe).
