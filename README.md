# Cryptery

**Encrypted, 100% offline** gallery for Android (Kotlin + Jetpack Compose).

All photos and videos are encrypted on-device, in the app's private storage. They can only
be accessed after entering a **PIN code**. No network connection is possible: the manifest
doesn't even request the **INTERNET permission**.

---

## Features

| Feature | Details |
|---|---|
| Encrypted vault | AES-256-GCM, 64 KB chunk container, random read/seek |
| Access code | 4–8 digit PIN, PBKDF2-HMAC-SHA256 (150,000 iterations) → random data key |
| Import | System photo picker (no permission), SAF, or **"Share to Cryptery"** from any gallery |
| Video editing | Merge multiple videos, trim, split, reorder — local render via Media3 Transformer |
| Tags | Bulk add / remove on the selection |
| Description | Per media, or applied to the whole selection (replace or append) |
| Albums | Create, rename, delete; multiple albums per media. **Tags** tab: every tag becomes an automatic album |
| Dates | Original date preserved (EXIF, MediaStore, video metadata) and used for sorting and display |
| Search | Name, tags, **album name**, description, **person name** — accent-insensitive |
| Advanced filters | Type (images only / videos only), included tags, **excluded tags**, **excluded people**, **video duration** (more/less than X s), sort |
| Video feed | Full-screen vertical scroll of your videos (one per screen, auto-play, tap to pause), with filters: search, tags, album (searchable), min/max duration, sort |
| Multiple selection | Long press, then drag your finger over neighbours; "Select all" on the filtered result |
| Faces | ML Kit detection + FaceNet embedding (TFLite), local similarity clustering — **can be disabled** in Settings |
| People | Multiple selection (long press) → merge groups, tag, move to album, delete |
| Auto-organise | "1 album per person" / "Tag with their name" |
| Video playback | ExoPlayer connected to a `DataSource` that decrypts on the fly (no plaintext file); info panel hidden so it doesn't get in the way of the controls |
| Export | To `Download/Cryptery` (Android 10+) |
| Backup | **Back up everything** into a single `.cryptery` file encrypted with a password (all media + album names, tags, descriptions, people, faces), and **restore** it from that file |
| Privacy | `FLAG_SECURE` (screenshots blocked), automatic lock in the background |
| Back button | Never quits the app: it walks back through the internal history (video → gallery → filters → home) |

## Security in a nutshell

```
PIN ──PBKDF2(salt, 150k)──> KEK ──AES-GCM──> DEK (256 bits, random)
                                              │
                        ┌─────────────────────┴──────────────────────┐
                    media (64 KB chunks)              metadata (encrypted JSON)
```

* The PIN is **never** stored: only a wrapped key acts as a verifier
  (a wrong PIN fails GCM authentication).
* Changing the PIN only re-encrypts 32 bytes (the DEK is re-wrapped) → instant.
* Thumbnails and face crops are encrypted too.
* Metadata (tags, albums, descriptions, face embeddings) lives in an encrypted JSON blob,
  written atomically.
* A lost key = permanently unreadable data. That's the price of local encryption.

## What happens when a media is added?

**It's a copy, not a move.** The original file stays in the phone's gallery; Cryptery
encrypts a copy into its private storage (AES-256-GCM). Consequences:

* the media is **duplicated** on the phone (gallery + vault) until you delete the original;
* deleting a media in Cryptery never touches the original gallery, and vice versa;
* importing requests **no permission**: access to the chosen files (share, system picker)
  is granted by the system, media by media.

The only case where Cryptery deletes the original is when you explicitly tick
**"Delete the originals from my gallery"** in the post-import assistant. Deletion then goes
through `MediaStore.createDeleteRequest`: **Android shows its own confirmation dialog**
("Allow Cryptery to delete 3 photos?"), and nothing is deleted without your consent. It is
only offered for media the system agrees to delete (raw MediaStore URIs) and from Android 11.

## Assistant right after import

As soon as an import finishes (share, photo picker or files), a window offers:

* a **Tags** field (existing tags in one tap);
* **Add to an album** (existing album or a new one created on the fly), with a
  **search field** and a scrollable list sorted from newest to oldest album;
* the **Delete the originals from my gallery** checkbox when possible;
* two buttons: **Apply** or **Later** (media are already in the vault, they can be
  organised later from multiple selection).

## Share to Cryptery

An image or video shared from the phone's gallery (or any other app) arrives as
`ACTION_SEND` / `ACTION_SEND_MULTIPLE`. Behaviour:

* vault **locked** → the code screen shows "N media received by share", and import starts
  automatically right after unlocking;
* vault **open** → immediate import, with the usual progress bar.

## Advanced filters

The **Filters** button (next to the quick chips) opens a panel with:

* **Media type**: All / Images / Videos (search limited to a single type);
* **Included tags**: the media must have all of these tags;
* **Without these tags (excluded)**: a media carrying one of them is discarded — this is
  negation, combinable with text search;
* **Without these people (excluded)**: removes media where a selected face appears;
* **Video duration**: start/end slider (0 to 10 min) and shortcuts "more than / less than
  5 s, 15 s, 30 s, 1 min, 3 min". As soon as a bound is set, only matching videos remain
  (photos are discarded);
* **Sort**: newest, oldest, name, size.

Active exclusions appear as removable "≠ …" chips (one tap to remove), and the button shows
the number of active filters. "Clear all" resets everything.

## Video feed (Videos tab)

The **Videos** tab at the bottom opens a full-screen vertical feed:

* scroll up/down to move from one video to the next; the visible video plays automatically
  in a loop;
* tap the video to pause / resume;
* bottom overlay: name, duration, date, album and tags of the media, plus a button to open
  the full detail sheet;
* top overlay: **Filters** (search, tags, album with search field, minimum duration,
  maximum duration, sort) and removable chips for every active filter.

## Selections

**Gallery — drag selection:** long press a media then, without lifting, drag your finger
over neighbouring media: they are added to the selection (and removed if you started on an
already selected media). A simple tap opens the media; as soon as a selection exists, a tap
checks/unchecks.

**Faces — multiple selection:** long press a person, then tap the others (or "select all").
The bottom bar offers:

* **Merge**: groups several face clusters into one (the largest keeps its name) — handy when
  the same person was split into two clusters;
* **Tag**: applies each selected person's name as a tag on their media;
* **Album**: files all media of the selected people into an existing album or a new one;
* **Delete**: deletes the clusters (the media stay in the vault).

## Albums and tag albums

The Albums tab has two panes (tabs at the top):

* **Albums**: manual collections. The "＋ New album" button is at the top of the list,
  always visible even with dozens of albums (and pinned at the bottom in the album picker
  of dialogs, including the post-import assistant, which also has a search field);
* **Tags**: **every tag is an automatic album** (cover thumbnail, media count, sorted by
  count). A tap opens the gallery filtered on that tag; the ⋮ menu lets you rename the tag
  everywhere in the vault or remove it from all media.

## Video editor

**Edit** button in the selection bar (as soon as at least one video is selected) or
**Edit** in a video's detail sheet.

* Clips are placed **from oldest to newest** (import order) and remain reorderable with ↑ ↓.
* **Live preview**: each clip shows the video frame at the instant of the slider being
  moved (start or end), decoded on the fly from the vault (70 ms debounce).
  **A tap on this thumbnail plays the video** (from the start of the clip) in a player window.
* **Trimming**: two sliders per clip. **Split** (✂): the split window shows the exact frame
  at the cut point; confirm, then remove one half or reorder.
* **Merge**: local render (Media3 Transformer) with H.264/AAC re-encoding, then the result
  is **encrypted and added to the vault** under the name `Montage_YYYYMMDD_HHMMSS.mp4`.
  The original is untouched.
* During rendering, a temporary plaintext file exists in the app's **private** cache, then
  is deleted. Sources are never decrypted to disk: the Transformer reads the vault through
  the same `DataSource` as the player.

## Display settings

**⚙ Settings** button in the top bar (also in the ⋮ menu → Settings):

* **Group media by day** (enabled by default): the gallery inserts a **date header**
  ("Today", "Yesterday", then "Sunday 6 December 2026") followed by the media count, and
  **spaces groups** by 16 dp. Grouping follows the media's actual date (`takenAt`) and only
  applies when sorting by date.
* **Thumbnail size**: Compact (denser grid), Normal (default), Large (~150 dp thumbnails).
* **"Back to top" button**: as soon as the gallery is scrolled down, a round button with an
  arrow appears at the bottom centre; a tap scrolls back to the top of the list (animated).
  It disappears by itself once at the top.
* **Face recognition**: enable/disable (see below).

All three settings are persisted (`SharedPreferences` "cryptery_settings") and applied
immediately.

## Automatic lock

Settings → **Automatic lock**: `Immediate` (default, historical behaviour), `30 s`,
`1 min`, `5 min`, `Never`. The delay applies when the app goes to the background: on return,
if the elapsed time exceeds the limit, the vault locks again (system pickers such as the
file picker are exempted).

## Hide tags / albums by default

Settings → **Hide by default in the gallery**: you pick tags and/or albums; matching media
**disappear from the gallery by default**. They remain accessible via text search, opening
the album/tag in question, the "N hidden" button in the gallery, or "Show all" in settings.

## Face recognition (local)

**Optional.** Menu ⋮ → **Settings** → "Face recognition" switch (also present on the Faces
screen). Disabled: no analysis on import anymore, the **Faces** tab disappears from the
bottom bar, the 23 MB model is not loaded (faster imports, less memory). Already-created
clusters are kept and come back if you re-enable it.

* **Detection**: ML Kit Face Detection, model **bundled** in the APK (no Play Services,
  no download).
* **Embedding**: `facenet.tflite` (~23 MB) bundled in `app/src/main/assets/`. The input
  size, tensor type and output dimension are read at load time: the model can be replaced
  by another `.tflite` without changing the code.
* **Clustering**: cosine similarity with existing centroids, adjustable threshold
  (0.40 – 0.85, default 0.62) and a "Re-cluster" button. A person can be renamed, two
  clusters merged, tagged, or automatically moved to an album.

## Encrypted backup and restore

Menu ⋮ → **Back up everything (encrypted)**:

* asks for a backup password (4 characters minimum, with confirmation);
* creates a **single file** `cryptery-backup-YYYYMMDD-HHMMSS.cryptery` in
  `Downloads/Cryptery`;
* contains every media file plus all metadata: albums, tags, descriptions, people, faces;
* encrypted with AES-256-GCM in 64 KB chunks, key derived from the password via
  PBKDF2-HMAC-SHA256 (150,000 iterations), random salt in the header.

Menu ⋮ → **Restore a backup**:

* pick the `.cryptery` file, then enter its password;
* decrypted on the fly (large files OK), authenticated (GCM) before anything is touched;
* replaces the whole vault (media + metadata) only if the password and file are valid;
* the wrong password or an invalid file leaves the current vault untouched.

## Build

Prerequisites: JDK 17, Android SDK (platform 35 + build-tools 35).

```bat
REM local.properties  ->  sdk.dir=C:/Android/sdk
cd Cryptery
gradlew.bat assembleDebug
REM APK: app\build\outputs\apk\debug\app-debug.apk
```

A pre-built, signed APK (debug key) is provided at the repository root:
**`Cryptery-debug.apk`** (Android 8.0+ / minSdk 26).

```bat
adb install -r Cryptery-debug.apk
```

Unit tests (encrypted format, backup round-trip, search):

```bat
gradlew.bat testDebugUnitTest
```

For a signed "release" build, create a keystore and fill in `signingConfigs` in
`app/build.gradle.kts`, then run `gradlew.bat assembleRelease`.

## Structure

```
app/src/main/java/com/cryptery/vault/
├── crypto/
│   ├── Crypto.kt        PBKDF2 + AES-GCM
│   ├── VaultFormat.kt   chunked encrypted container, VaultReader (random access)
│   ├── Backup.kt        single-file password-encrypted backup (writer + streaming reader)
│   └── Keyring.kt       PIN → KEK → DEK (SharedPreferences)
├── data/
│   ├── Model.kt         entities, embeddings, search engine
│   ├── MetaStore.kt     encrypted metadata (StateFlow + atomic write)
│   ├── VaultStore.kt    import, thumbnails, face crops, restore staging, MediaDataSource
│   └── Repo.kt          import, tags, albums, faces, export, backup/restore
├── faces/FaceEngine.kt  ML Kit + FaceNet TFLite
├── media/
│   ├── VaultDataSource.kt   decrypting ExoPlayer DataSource
│   ├── VideoPlayer.kt       video player
│   └── VideoComposer.kt     editing (Transformer): concat, trim, render
├── ui/                  Compose: LockScreen, Gallery, VideoFeed, Detail, Albums, Faces,
│                        VideoEditor, dialogs
├── VaultViewModel.kt    state, unlock, imports, long-running jobs
└── MainActivity.kt      FLAG_SECURE + automatic lock
app/src/test/java/...    JVM tests (encryption round-trip, random access, backup, search)
```

## What has been verified

* `gradlew assembleDebug` and the unit tests pass (including backup encryption round-trip,
  streaming decryption and rejection of a wrong password).
* On an Android 14 emulator: PIN creation, lock/unlock, import of 5 photos + 1 video via
  the system picker, thumbnails, detail, bulk tags, search, face detection (1 person
  clustered from 2 portraits), renaming, automatic album creation, video playback from the
  encrypted container.
* **Share** from the Files app to Cryptery: code screen with "1 media received by share",
  then automatic import after unlocking.
* **Editing**: 2 selected videos → ordered editor (oldest → newest), split of the first
  clip in two, merge of the 3 clips → new encrypted media of 0:07, played immediately in
  the player (H.264 decoded from the container).
* **Video player**: opens without the bottom info panel (player controls stay
  accessible); the panel opens with "Info". On an image, it stays displayed.
* **Back button**: detail → gallery, then stays in the app (activity still in foreground);
  back from the editor → previous screen.
* **Post-import assistant**: after an import, the window opens; a click on a suggested tag +
  "New album…" + name + "Apply" creates the album and applies the tag (verified: 2 albums,
  search finding the media by its tag).
* **Drag selection**: long press on the 1st media then drag right → 3 selected; from a
  full selection (9), the same gesture removes 3 (6 remaining).
* **Advanced filters**: exclusion of the tag "vacances…" → 3 / 9 media, "≠ vacances…" chip
  displayed and "Filters (1)" badge.
* **Duration filter**: "more than 5 s" → 2 / 11 media (the two edits of 0:07 and 0:10),
  "Video >= 5s" chip; unit test covering more than / less than / range.
* **Split preview**: editor opened on a video → preview thumbnail at the slider instant,
  then "Split" → "Frame at 0:01" in the split window.
* **Albums**: "New album" button always visible at the top of the list; in the post-import
  assistant, "＋ New album…" is the **first** item of the menu, with an album search field
  and newest-first sorting. **Tags** tab: the tag "vacances…" appears as an automatic album
  (6 media) and opening it filters the gallery (6 / 10).
* **Original dates**: a photo whose EXIF says 2019 is displayed "04/05/2019 12:34 ·
  imported on 06/12/26" and is sorted at its chronological place.
* **Editor preview**: a tap on the thumbnail opens "Playback · …" with the player.
* **Full edit preview**: "Preview" button → clips are chained in the player (ExoPlayer
  playlist with clipping), total duration displayed, without any rendering.
* **After merge**: "Edit saved" window with tags + album for the edit and the checkbox
  "Move the 2 used clips into the album `trash_edited`" (checked by default); applied →
  album **trash_edited** created with the original clips (verified: 3 albums,
  trash_edited = 2 media, 11 media total). A third checkbox checked by default, "And remove
  them from their albums", removes them from all their other albums (including the edit's
  album) before moving them to `trash_edited`.
* **Inherited tags**: the dialog's tag field is pre-filled with the union of the merged
  clips' tags ("Tags inherited from merged clips (editable)"), freely editable before
  applying — verified: edit saved with "tagtest, vacancesvacances".
* **Cleaned clips**: second checkbox "And remove their other tags" (checked by default) →
  source clips only keep the `trash_edited` tag and stop polluting searches/filters —
  verified: tag filter "tagtest" → 2 / 14 (edit + photo), the source clip no longer appears.
* **Last frame of a video**: player → Info → "Last frame"; the last frame (duration − 150 ms,
  precise decoding) is saved as a new encrypted photo, with the video's tags and albums —
  verified: 2 images created, 480×270 (video resolution), real content (average RGB 124,
  11,582 colours, not a black frame).
* **Full screen on an image**: a tap on the photo hides the top bar and the info panel (only
  the image remains), a second tap brings them back — verified via the UI hierarchy (no
  Back/Tags/Info buttons left in full screen).
* **Automatic lock**: set to 30 s → 4 s in the background leaves the vault open (gallery
  14/14 on return), 36 s locks it again ("Vault locked" screen).
* **Default hiding**: tag `trash_edited` hidden → gallery **13 / 14 media** with a
  "1 hidden" chip; a tap on the chip → "Hidden shown" and 14 / 14.
* **Back to top**: after two downward swipes → "Back to top" button centred at the bottom
  (x 511-572 for a 1080 screen); a tap → back to the first media ("Yesterday") and the
  button disappears.
* **Day grouping**: "Yesterday · 1 media" then "Sunday 6 December · 12 media" headers;
  disabling → continuous grid; "Large" size → 2 columns of 524 px, "Normal" → 3 columns of
  346 px (measured in the emulator's UI hierarchy).
* **Faces can be disabled**: Settings → off → the Faces tab disappears (bar reduced to
  Albums + Gallery); re-enabling → the tab comes back.
* **Scrolling**: after viewing a media, going back preserves the grid position.
* **Faces multi-selection**: threshold 0.84 + "Re-cluster" → 4 people; long press on two of
  them → action bar ("2 people selected", "2 media concerned"); "Merge" → 3 people.
* **Encrypted backup**: unit test writes a 200 KB payload, decrypts it chunk by chunk with
  the password, checks the streaming reader output matches, and checks a wrong password is
  rejected.
* Not verified: exact visual rendering (the emulator had no screen, so no screenshots), the
  backup/restore end-to-end run on a real device, and behaviour on a real phone with large
  volumes.

## Known limitations / ideas

* Editing re-encodes (no stream copy): on a long edit it's slow and can reduce quality.
  A "copy without re-encoding" option would be welcome when clips share the same codec.
* Shared media also remain in the original gallery (deleting them would require a system
  permission; it's not done).
* No biometric unlock (addable: wrap the DEK with a Keystore key using
  `setUserAuthenticationRequired`).
* Batch import is limited to the system picker's limit (often 150 per session).
* Videos are only analysed on a single frame (1 s) for faces.
* No EXIF-date sorting/deduplication nor "trash".
* Android system backup is disabled by design: `android:allowBackup="false"`. Use the
  encrypted backup/restore to move data to another phone; losing the phone or the password
  means losing the backup file (that's the principle).
