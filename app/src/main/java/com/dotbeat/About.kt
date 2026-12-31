package com.dotbeat

object About {
  val sections = listOf(
    "The story" to "DotBeat started with one wish: to see the song and artist name on the back of a Nothing Phone (3). Saifudheen, from India, shaped the idea and tested each version on his own phone. The code was written with help from AI (Claude) and is built into an app by GitHub Actions.",
    "What it does" to "Synced lyrics, song and artist, visualizers, 12-hour clock faces, weather with animation, camera mirror, calls and notifications, custom text, pictures and video, Glyph Toys, games, add-ons, Essential Key actions and home screen widgets.",
    "Supported phones" to "Nothing Phone (3), 25x25 Glyph Matrix: main device.\nNothing Phone (4a) Pro, 13x13: not tested.\nPhones without a Glyph Matrix are not supported.",
    "Specifications" to "Android 14 or newer\nWritten in Kotlin\nNothing Glyph Matrix SDK 2.0\nWeather: Open-Meteo\nLyrics: LRCLIB, your own API, and optional unofficial sources",
    "Permissions" to "Notification access: music and alerts\nMicrophone: visualizer\nCamera: mirror and photos\nLocation: weather\nDisplay over other apps: camera from buttons\nAccessibility: Essential Key only",
    "Good to know" to "The Essential Key does not work while the screen is fully off. Some songs have no lyrics. Spotify's own lyrics cannot be read by other apps.",
    "Coming ideas" to "Backup and restore of settings, schedules by time of day, more widget styles and more languages on the dot font.",
    "AI" to "Optional. Uses your own OpenAI-compatible API. Nothing is sent unless you use an AI button.",
    "What's new in 21.0" to "Music tab with Audius streaming, crossfade, crossfeed, downloads where artists allow, a remote for other players, bottom tabs and dotted widgets.",
    "Credits" to "Music: Audius. Playback: AndroidX Media3 (Apache 2.0).",
    "Added in 20.0" to "Dot AI chat with voice, phone commands and digital assistant support. Gemini voice is optional and sends the answer text to Google.",
    "Added in 19.0" to "Widget gallery, new widget designs and a widget studio for your own layouts.",
    "Added in 18.0" to "Press animations, haptic feedback, animated launch and camera timer options.",
    "Added in 17.0" to "Fixed the repeating ring with live lyrics, and added a switch for it.",
    "Added in 16.0" to "AI questions, voice notes, weather advice, AI toy maker and an Ask AI key action."
  )
}
