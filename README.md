# Parlour - Jigsaw

A classic jigsaw puzzle game for Android. Pull up a chair at a green baize table, tip out the pieces, and work through a collection of hand-picked pictures, or your own photos, with a little chamber music and a mentor at your elbow.

[**⬇ Download the latest APK**](https://github.com/sf49ers64/Parlour-Jigsaw/releases/latest)

Requires Android 7.0 or later.

---

## The puzzles

- **50 built-in pictures**: gardens, harbours and skies, cosy interiors, travel scenes, wildlife and more.
- **Your own photos.** Import any picture from your gallery and it becomes a puzzle. No storage permission needed.
- **Nine sizes**, from a 9-piece warm-up to a 500-piece Grand Salon:

| Pieces | 9 | 16 | 25 | 36 | 49 | 64 | 100 | 256 | 500 |
|--------|---|----|----|----|----|----|-----|-----|-----|
| Name | Quick Warmup | Cozy Parlour | Classic Cut | Club Table | Artisan | Grandmaster | Heirloom | Master Cut | Grand Salon |

Every piece is cut with real interlocking tabs and blanks, and a fresh cut is made each time you start.

## Features

- **Drag, drop, snap.** Drag a piece near its spot and it clicks into place. Or tap a piece in the tray, then tap where it goes on the board.
- **Optional rotation.** Turn it on and pieces come out of the box at random angles; tap a piece to turn it 90°.
- **Sorting help.** Show only edge pieces, sweep loose pieces back to the tray, peek at the finished picture, or lay a faint guide image on the board.
- **Pinch to zoom** on big puzzles, with quick zoom presets.
- **Parlour mentors.** Capt. Redbeard, Lady Evelyn or Prof. Barnaby cheer you on. Tap Hint once to have them point out a good next piece, and again to have them place it for you.
- **Saves itself.** Leave mid-puzzle and pick up exactly where you left off, with several puzzles on the go at once.
- **The Parlour soundtrack.** The Grand Parlour Overture plays on the menus; during a puzzle, twelve full-length public-domain classical piano and guitar pieces (~44 minutes total) play in random order with smooth fade transitions and no back-to-back repeats.
- **Make it yours.** Four table finishes (Emerald Baize, Crimson Velvet, Admiralty Navy, Walnut Study), haptics, and separate music and sound-effect controls.
- **No ads, no account, no internet needed.**

## Installing

1. Download `Parlour-Jigsaw-vX.Y.apk` from the [latest release](https://github.com/sf49ers64/Parlour-Jigsaw/releases/latest).
2. Open it on your device. If Android asks, allow your browser or file manager to install unknown apps.

New releases install over the old one and keep your saved puzzles and settings.

## Built with AI

Parlour - Jigsaw was made with the help of AI, and I'd rather say so plainly:

- **Gemini** (Google AI Studio) generated the original app's code: the puzzle engine, the interface and the mentors' dialogue.
- **Claude** (Anthropic) reviewed the code, fixed the bugs listed under "What's new in 9.0", and set up the automatic release workflow and this README.
- **sf49ers64** came up with the idea, directed the work, tested the app on real devices and decides what ships.

## Building from source

Built with Kotlin and Jetpack Compose. You'll need JDK 21 and the Android SDK (platform 36.1).

```sh
./gradlew assembleDebug
```

The APK lands in `app/build/outputs/apk/debug/`.

The debug build is signed with `debug.keystore` in the project root, which isn't kept in this repository. Put your own there before building (Android Studio can create one, or use `keytool`).

## Publishing a release

Releases are built and published automatically by GitHub Actions:

1. Raise `versionCode` and `versionName` in `app/build.gradle.kts`.
2. Push to `main`.

About five minutes later, a release called `v<versionName>` appears with the signed APK attached. Pushes that don't change the version are skipped. You can also start a build from the **Actions** tab with **Run workflow**.

The workflow signs the APK with the key stored in the `DEBUG_KEYSTORE_BASE64` repository secret, so releases install as updates over existing copies.

## What's new in 9.23

- **Quieter, slower puzzle music:** the soundtrack is now all slow solo piano, picked to sit in the background: Bach's Goldberg Aria and Variation 13, five gentle preludes from the Well-Tempered Clavier (Kimiko Ishizaka), two slow Schubert sonata movements, Liszt's Consolation No. 3 and two Chopin nocturnes (about 49 minutes). The string quartets and orchestra pieces from 9.21 are gone.
- The music plays a touch softer, with loud moments evened out further.

## What's new in 9.22

- Fixed the new gameplay music not playing: the 9.21 tracks accidentally carried the recordings' cover art as a video stream, which Android's player refuses. They are now plain audio files, and a test checks every music file for this.

## What's new in 9.21

- **Calmer puzzle music:** the 12 gameplay tracks are now real performances instead of computer-rendered scores, chosen to be gentle: Bach's Goldberg Aria, Grieg's Morning Mood, two Schubert piano andantes, and slow movements for string quartet by Dvořák, Haydn, Mozart, Borodin, Suk and Beethoven, plus the Poco allegretto from Brahms's Third Symphony (about 75 minutes in all).
- Every track is evened out to the same gentle volume with softened peaks, so no piece suddenly gets loud, and each fades in and out.
- The recordings come from the Musopen Kickstarter collection, released into the public domain (see Music credits below).

## What's new in 9.20

- **Expansion packs:** on the Table page, under the Evening Puzzle Ledger, **Install Expansion Pack** adds a zip of pictures to the Parlour Collection. Each pack gets its own heading, named after the zip ("Winter_Pack.zip" → Winter Pack).
- Each picture is titled from its file name, with any leading number dropped ("07 Venetian Twilight.jpg" → Venetian Twilight); numbers set the order.
- Pictures are cropped square and kept in the app, so the zip can be deleted afterwards. Installing a zip with the same name updates that pack; each pack can be removed from the Table page.
- Anything in the zip that isn't a picture is skipped.

## What's new in 9.19

- Replaced the short gameplay music loops with 12 full-length public-domain classical pieces (~44 minutes total, 100% offline, sourced from Public Domain Mutopia Project scores) including works by Satie, Debussy, Chopin, Bach, Schubert, Beethoven, Schumann, Mendelssohn, and Brahms.
- Kept the Grand Parlour Overture as the main-menu theme.

## What's new in 9.18

- Restored single-finger scrolling around the zoomed board while keeping the brown puzzle mat clamped flush to the frame border with no dark gap.

## What's new in 9.17

- Locked the puzzle board background against single-finger dragging when zoomed in (pan and zoom with two fingers instead), and removed the 20 dp over-pan cushion so the brown puzzle mat stays flush with the frame border with no dark gap.

## What's new in 9.16

- Completed (locked) pieces stay stationary when dragged with one finger while zoomed in, instead of panning the board. Two-finger pinch-zoom and pan still work anywhere, and single-finger pan still works on empty board space.

## What's new in 9.15

- Added four new puzzle tracks — *Conservatory Prelude*, *Mahogany Serenade*, *Teatime Gavotte*, and *Rainy Window Jazz* — expanding the gameplay soundtrack to ten songs.
- Smooth equal-power fade-out and fade-in transitions between gameplay songs, between the main menu and the puzzle table, and when pausing or resuming.

## What's new in 9.14

- Removed the song-picker and shuffle buttons from the Table settings menu; gameplay music now always randomizes across all six tracks when a song finishes, while keeping the Grand Parlour Overture on the main menu.

## What's new in 9.13

- Removed the outer gold border from the Parlour - Jigsaw app icon for a cleaner borderless 2×2 puzzle emblem.

## What's new in 9.12

- New Parlour - Jigsaw app icon with a brass-framed 2×2 jigsaw emblem sized to match the Parlour Classics icon set.

## What's new in 9.11

- Fixed the **Puzzle Together** button on the Mentors page so it immediately opens the puzzle setup sheet for that mentor's favourite puzzle.

## What's new in 9.10

- Updated the main-menu banner image with a refreshed parlour table jigsaw scene.

## What's new in 9.9

- **Piece storage:** the open table space above and below the board now holds pieces, so you can sort and park them off the puzzle.
- **Join pieces anywhere:** drop a piece next to its matching neighbour (turned the same way) and they click together, even away from their spot. Joined pieces move, turn and lock in as one; sending them back to the tray separates them. Saves keep joined pieces, and older saves still load.
- The **Shuffle All 6 Songs** highlight now fills the whole button.
- The table finish cards in each row are the same height, so Walnut Study lines up with Admiralty Navy.
- The tip boxes on the Guide page are now gold to match the rest of the app.

## What's new in 9.8

- The Evening Parlour Lighting option is gone: the app always uses its warm dark parlour look.
- Tapping a card (table finishes, puzzles, mentors, saved puzzles) now highlights it within its rounded corners instead of a square block.
- The music shuffle button reads "Shuffle All 6 Songs" on one line, and song names show in full, wrapping to two lines at larger text sizes.

## What's new in 9.7

- With larger text sizes, the **Choose Photo** button stays on one line and "Change mentor" sits centred under the portrait.
- On the Mentors page, each mentor's favourite puzzle shows in full, above a full-width **Puzzle Together** button.
- Removed leftover code from features taken out earlier (Quick Puzzle, cut-size picker, picture categories).

## What's new in 9.6

- A new main-menu banner: the parlour table now holds a jigsaw in progress, with loose pieces, the puzzle box lid and a stack of puzzle boxes, instead of chess, checkers and Go.

## What's new in 9.5

- The banner now shows just the Parlour - Jigsaw title along the bottom of the picture.
- Your solved count sits beside The Parlour Collection heading.

## What's new in 9.4

- The selected tab in the bottom bar is highlighted in gold instead of green, to match the rest of the app.

## What's new in 9.3

- The Quick Puzzle button is gone from the banner, leaving just the title. Saved puzzles resume from the In Progress shelf.
- Your mentor and a gold **Choose Photo** button now share one box under the banner, and long mentor names like Capt. Redbeard show in full.
- The **Puzzle Together** buttons on the Mentors page stay on one line and use the same gold style.

## What's new in 9.2

- The full Parlour soundtrack, shared with Parlour - Solitaire: the Grand Parlour Overture on the menus and six gameplay songs that shuffle, or pin one to loop.
- A cleaner main menu: the cut-size strip, artwork count and category labels are gone. You still pick the piece count when you start a puzzle.
- The bottom bar slides away while you scroll and comes back when you scroll up.

## What's new in 9.1

- New sounds for picking up a piece (a dry cardboard lift) and for locking one into place (a cardboard snap with a small thud), in place of the old electronic ticks.

## What's new in 9.0

- Tapping a piece in the tray and then tapping the board now reliably places it, and the haptics setting takes effect straight away.
- The puzzle clock pauses while the app is in the background.
- A picture that can't be loaded now shows a message instead of crashing the app.
- Saving is safer: two saves can no longer write over each other.
- Puzzle pictures and mentor portraits use much less memory on high-resolution screens.
- The 16×16 puzzle is now labelled 256 pieces, which is what it actually has.
- Renamed to Parlour - Jigsaw; the app drawer shows a clean "Jigsaw".

## License

This project is licensed under the GNU General Public License v3.0 — see [LICENSE](LICENSE) for details.

## Music credits

Gameplay music, all public domain:

- Bach Goldberg Aria and Variation 13, Schubert sonata movements: [Musopen](https://musopen.org) Kickstarter collection ([Internet Archive: musopen-dvd](https://archive.org/details/musopen-dvd), Public Domain Mark 1.0).
- Bach Well-Tempered Clavier preludes: Kimiko Ishizaka, *The Open Well-Tempered Clavier* ([Internet Archive](https://archive.org/details/bach-well-tempered-clavier-book-1), public domain).
- Liszt Consolation No. 3, Chopin Nocturnes B. 108 and Op. 37 No. 2 (Olga Gurevich, Musopen): CC0 recordings via the Internet Archive.

Tracks were trimmed, volume-levelled and re-encoded for the app. The compositions are all long out of copyright.
