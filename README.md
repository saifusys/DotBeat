# DotBeat
Synced lyrics, music info and alerts on the Glyph Matrix of Nothing Phone (3) and (4a) Pro.

Made by Saifudheen. Unofficial app, not affiliated with Nothing.

Build: add Nothing's glyph-matrix-sdk-2.0.aar to app/libs (not included here), then run `gradle assembleDebug`.
Lyrics: lrclib.net by default. Weather: Open-Meteo.

License: GNU AGPL-3.0. The visualizer is adapted from GlyphWorks by linuxct (https://github.com/linuxct/glyphworks).

## Latest changes
## DotBeat 25.0

Made by Saifudheen, with AI help. License: AGPL-3.0. Unofficial, not affiliated with Nothing.

Removed
- Music tab, Audius player, downloads, YouTube and Spotify sign-in

Added
- Essential Space helper: app settings and Shizuku commands

Kept
- Glyph, AI chat, widget studio, lyrics from other music apps

Credits: GlyphWorks (linuxct), Nothing Glyph Matrix SDK, Open-Meteo, LRCLIB

### Files changed
     CHANGELOG.md                                    |  48 ++++-
     DotBeat-V24-source.zip                          | Bin 85799 -> 0 bytes
     app/build.gradle                                |   4 +-
     app/src/main/AndroidManifest.xml                |   9 +-
     app/src/main/java/com/dotbeat/About.kt          |  21 +-
     app/src/main/java/com/dotbeat/MainActivity.kt   |  19 +-
     app/src/main/java/com/dotbeat/MusicActivity.kt  | 273 ------------------------
     app/src/main/java/com/dotbeat/Nav.kt            |  10 +-
     app/src/main/java/com/dotbeat/Player.kt         | 153 -------------
     app/src/main/java/com/dotbeat/StudioActivity.kt |  42 +++-
     app/src/main/java/com/dotbeat/Widgets.kt        |  44 +++-
     dotbeat-v25.zip                                 | Bin 74140 -> 0 bytes
     12 files changed, 146 insertions(+), 477 deletions(-)
