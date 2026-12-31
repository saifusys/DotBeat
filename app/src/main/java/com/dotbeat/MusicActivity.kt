package com.dotbeat

import android.app.*
import android.content.*
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.session.MediaSessionManager
import android.os.*
import android.view.*
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject
import java.net.URL
import java.net.URLEncoder
import kotlin.concurrent.thread

/** DotBeat Music: an original glass-inspired player surface, limited to this section. */
class MusicActivity : Activity() {
  private lateinit var list: LinearLayout
  private lateinit var now: TextView
  private lateinit var artwork: TextView
  private lateinit var search: EditText
  private lateinit var status: TextView
  private val h = Handler(Looper.getMainLooper())
  private val p by lazy { Shared.prefs(this) }
  private var currentView = "Home"
  private var visibleTracks: List<Track> = emptyList()

  private fun remote() = runCatching {
    getSystemService(MediaSessionManager::class.java)
      .getActiveSessions(ComponentName(this, GlyphService::class.java)).firstOrNull()
  }.getOrNull()

  override fun onCreate(b: Bundle?) {
    super.onCreate(b)
    requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 1)
    val root = LinearLayout(this).apply {
      orientation = LinearLayout.VERTICAL
      setBackgroundColor(Color.rgb(5, 6, 9))
      setPadding(20, 42, 20, 12)
    }

    val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    val heading = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    heading.addView(label("MUSIC SPACE", 11f, Color.rgb(150, 155, 168), true))
    heading.addView(label("Your sound.", 31f, Color.WHITE, true))
    header.addView(heading, LinearLayout.LayoutParams(0, -2, 1f))
    header.addView(pill("⚙", "Player settings") { options() })
    root.addView(header)
    root.addView(space(18))

    // Translucent layered cards are intentionally scoped to MusicActivity only.
    val playerCard = glassCard(22)
    playerCard.orientation = LinearLayout.VERTICAL
    playerCard.setPadding(18, 18, 18, 18)
    val top = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
    top.addView(label("NOW PLAYING", 10f, Color.rgb(190, 195, 208), true), LinearLayout.LayoutParams(0, -2, 1f))
    top.addView(label("●  DOTBEAT PLAYER", 10f, Color.rgb(225, 228, 238), true))
    playerCard.addView(top)
    playerCard.addView(space(14))
    artwork = TextView(this).apply {
      text = "D  /  B"
      textSize = 34f
      typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
      gravity = Gravity.CENTER
      setTextColor(Color.WHITE)
      background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
        intArrayOf(Color.rgb(48, 53, 68), Color.rgb(17, 20, 29), Color.rgb(84, 42, 54))).apply { cornerRadius = 18f }
    }
    playerCard.addView(artwork, LinearLayout.LayoutParams(-1, 150))
    playerCard.addView(space(13))
    now = label("Choose a track to begin\nAudius or another music app", 16f, Color.WHITE, true).apply { gravity = Gravity.CENTER }
    playerCard.addView(now)
    playerCard.addView(space(12))
    val controls = LinearLayout(this).apply { gravity = Gravity.CENTER }
    controls.addView(controlButton("⏮") { control(-1) })
    controls.addView(controlButton("▶ / ❚❚", true) { control(0) })
    controls.addView(controlButton("⏭") { control(1) })
    playerCard.addView(controls)
    root.addView(playerCard)
    root.addView(space(16))

    val sectionTitle = label("DISCOVER", 12f, Color.rgb(178, 183, 196), true)
    root.addView(sectionTitle)
    root.addView(space(8))
    val tabs = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
    listOf("Home", "Search", "Library").forEach { name ->
      tabs.addView(pill(name, "Open $name") {
        currentView = name
        sectionTitle.text = name.uppercase()
        when (name) {
          "Home" -> fetch("trending?")
          "Search" -> { search.requestFocus(); (getSystemService(INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager).showSoftInput(search, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT) }
          else -> showLibrary()
        }
      }, LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(3, 0, 3, 0) })
    }
    root.addView(tabs)
    root.addView(space(9))

    val searchCard = glassCard(16)
    searchCard.orientation = LinearLayout.HORIZONTAL
    searchCard.gravity = Gravity.CENTER_VERTICAL
    searchCard.setPadding(12, 3, 8, 3)
    search = EditText(this).apply {
      hint = "Search artists, tracks..."
      setTextColor(Color.WHITE); setHintTextColor(Color.rgb(145, 150, 163))
      setSingleLine(true); textSize = 14f
      background = null
      imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
      setOnEditorActionListener { _, _, _ -> doSearch(); true }
    }
    searchCard.addView(search, LinearLayout.LayoutParams(0, 48, 1f))
    searchCard.addView(pill("Search", "Search Audius") { doSearch() })
    root.addView(searchCard)
    root.addView(space(8))
    status = label("Loading music…", 12f, Color.LTGRAY, false)
    root.addView(status)
    list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    root.addView(ScrollView(this).apply { isFillViewport = false; addView(list) }, LinearLayout.LayoutParams(-1, 0, 1f))
    root.addView(Nav.bar(this, 3))
    setContentView(root)
    fetch("trending?")
  }

  private val update = object : Runnable {
    override fun run() {
      val m = remote()?.metadata
      val title = m?.getString(android.media.MediaMetadata.METADATA_KEY_TITLE)
      val artist = m?.getString(android.media.MediaMetadata.METADATA_KEY_ARTIST)
      now.text = if (!title.isNullOrBlank()) "$title\n${artist ?: ""}" else Player.current?.let { "${it.title}\n${it.artist}" } ?: "Choose a track to begin\nAudius or another music app"
      h.postDelayed(this, 1200)
    }
  }
  override fun onResume() { super.onResume(); h.post(update) }
  override fun onPause() { super.onPause(); h.removeCallbacks(update) }

  private fun doSearch() {
    val q = search.text.toString().trim()
    if (q.isNotEmpty()) fetch("search?query=" + URLEncoder.encode(q, "UTF-8") + "&")
  }

  private fun control(d: Int) {
    val c = remote()
    if (c == null) { if (d == 0) Player.toggle() else Player.skip(d); return }
    if (d < 0) c.transportControls.skipToPrevious()
    else if (d > 0) c.transportControls.skipToNext()
    else if (c.playbackState?.state == android.media.session.PlaybackState.STATE_PLAYING) c.transportControls.pause() else c.transportControls.play()
  }

  private fun showLibrary() {
    list.removeAllViews()
    addTrackGroup("Liked tracks", saved("fav"))
    addTrackGroup("Downloads", saved("down"))
    if (saved("fav").isEmpty() && saved("down").isEmpty()) status.text = "Your library is waiting for its first track."
  }

  private fun addTrackGroup(title: String, tracks: List<Track>) {
    list.addView(label(title, 15f, Color.WHITE, true).apply { setPadding(8, 14, 8, 8) })
    tracks.forEachIndexed { i, t -> addTrackRow(t, tracks, i) }
  }

  private fun saved(key: String): List<Track> = JSONArray(p.getString(key, "[]")).let { a -> (0 until a.length()).map { Track.of(a.getJSONObject(it)) } }
  private fun store(key: String, tracks: List<Track>) = p.edit().putString(key, JSONArray(tracks.map { it.json() }).toString()).apply()

  private fun fetch(path: String) {
    status.text = "Finding tracks…"
    list.removeAllViews()
    thread {
      try {
        val key = p.getString("audius", "")!!
        val url = "https://api.audius.co/v1/tracks/${path}app_name=DotBeat&limit=30" + if (key.isEmpty()) "" else "&api_key=$key"
        val data = JSONObject(URL(url).readText()).getJSONArray("data")
        val tracks = (0 until data.length()).map { data.getJSONObject(it) }.map {
          Track(it.getString("id"), it.getString("title"), it.getJSONObject("user").getString("name"),
            it.optInt("duration"), it.optBoolean("is_downloadable", it.optBoolean("downloadable")))
        }
        runOnUiThread { status.text = "${tracks.size} tracks"; show(tracks) }
      } catch (e: Exception) { runOnUiThread { status.text = "Audius couldn't load. Check your connection and try again."; note(e.message ?: "Unknown error") } }
    }
  }

  private fun show(tracks: List<Track>) {
    visibleTracks = tracks
    list.removeAllViews()
    if (tracks.isEmpty()) return note("No tracks found.")
    tracks.forEachIndexed { i, t -> addTrackRow(t, tracks, i) }
  }

  private fun addTrackRow(t: Track, tracks: List<Track>, index: Int) {
    val card = glassCard(14)
    card.orientation = LinearLayout.HORIZONTAL
    card.gravity = Gravity.CENTER_VERTICAL
    card.setPadding(13, 10, 10, 10)
    val art = TextView(this).apply {
      text = "♫"; textSize = 21f; gravity = Gravity.CENTER; setTextColor(Color.WHITE)
      background = GradientDrawable().apply { setColor(Color.rgb(48, 50, 62)); cornerRadius = 12f }
    }
    card.addView(art, LinearLayout.LayoutParams(48, 48))
    val info = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(12, 0, 8, 0) }
    info.addView(label(t.title, 14f, Color.WHITE, true).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
    info.addView(label(t.artist, 11f, Color.rgb(166, 171, 184), false).apply { maxLines = 1 })
    card.addView(info, LinearLayout.LayoutParams(0, -2, 1f))
    card.addView(TextView(this).apply {
      text = "⋯"; textSize = 25f; gravity = Gravity.CENTER; setTextColor(Color.WHITE); setPadding(10, 0, 8, 0)
      setOnClickListener { menu(t, tracks) }
    })
    card.setOnClickListener { Player.start(this, tracks, index); now.text = "${t.title}\n${t.artist}"; artwork.text = "♫" }
    card.setOnLongClickListener { menu(t, tracks); true }
    list.addView(card, LinearLayout.LayoutParams(-1, -2).apply { setMargins(0, 4, 0, 4) })
  }

  private fun menu(t: Track, tracks: List<Track>) {
    AlertDialog.Builder(this).setTitle(t.title).setItems(arrayOf("Like or unlike", "Play next", "Download (if allowed)", "Remove download")) { _, i ->
      when (i) {
        0 -> saved("fav").let { f -> store("fav", if (f.any { it.id == t.id }) f.filter { it.id != t.id } else f + t); Toast.makeText(this, "Library updated", Toast.LENGTH_SHORT).show() }
        1 -> if (Player.queue.isEmpty()) Player.start(this, listOf(t), 0) else Player.queue = Player.queue.toMutableList().apply { add((Player.index + 1).coerceAtMost(size), t) }
        2 -> if (!t.dl) Toast.makeText(this, "The artist has not allowed downloads", Toast.LENGTH_LONG).show() else {
          getSystemService(DownloadManager::class.java).enqueue(DownloadManager.Request(android.net.Uri.parse("https://api.audius.co/v1/tracks/${t.id}/stream?app_name=DotBeat"))
            .setTitle(t.title).setDestinationInExternalFilesDir(this, "Music", "${t.id}.mp3"))
          store("down", saved("down").filter { it.id != t.id } + t)
          Toast.makeText(this, "Download started", Toast.LENGTH_SHORT).show()
        }
        else -> { Player.file(this, t).delete(); store("down", saved("down").filter { it.id != t.id }) }
      }
    }.show()
  }

  private fun options() {
    val names = arrayOf("Crossfeed: " + on("feed"), "DJ crossfade: ${p.getInt("fade", 0)} s", "Shuffle: " + on("shuffle"), "Repeat one: " + on("repeat"), "Sleep in 30 minutes")
    AlertDialog.Builder(this).setTitle("Playback settings").setItems(names) { _, i ->
      when (i) {
        0 -> { flip("feed"); Player.crossfeed = p.getBoolean("feed", false) }
        1 -> p.edit().putInt("fade", (p.getInt("fade", 0) + 3) % 15).apply()
        2 -> flip("shuffle")
        3 -> flip("repeat")
        else -> { Player.sleepAt = SystemClock.elapsedRealtime() + 1800000; Toast.makeText(this, "Sleep timer set", Toast.LENGTH_SHORT).show() }
      }
      options()
    }.setPositiveButton("Done", null).show()
  }

  private fun on(k: String) = if (p.getBoolean(k, false)) "on" else "off"
  private fun flip(k: String) = p.edit().putBoolean(k, !p.getBoolean(k, false)).apply()
  private fun note(t: String) { list.removeAllViews(); list.addView(label(t, 13f, Color.LTGRAY, false).apply { setPadding(8, 18, 8, 18) }) }

  private fun label(text: String, size: Float, color: Int, bold: Boolean) = TextView(this).apply {
    this.text = text; textSize = size; setTextColor(color)
    if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
  }
  private fun space(h: Int) = View(this).apply { layoutParams = LinearLayout.LayoutParams(1, h) }
  private fun glassCard(radius: Int) = LinearLayout(this).apply {
    background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
      intArrayOf(Color.argb(205, 45, 49, 62), Color.argb(145, 19, 22, 31), Color.argb(180, 55, 40, 51))).apply {
      cornerRadius = radius * resources.displayMetrics.density
      setStroke((resources.displayMetrics.density).toInt().coerceAtLeast(1), Color.argb(75, 220, 225, 240))
    }
    elevation = 5f * resources.displayMetrics.density
  }
  private fun pill(text: String, description: String, action: () -> Unit) = TextView(this).apply {
    this.text = text; contentDescription = description; textSize = 12f; gravity = Gravity.CENTER
    setTextColor(Color.WHITE); setPadding(13, 11, 13, 11)
    background = GradientDrawable().apply { setColor(Color.argb(145, 65, 69, 84)); cornerRadius = 50f; setStroke(1, Color.argb(85, 230, 235, 250)) }
    setOnClickListener { performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); action() }
  }
  private fun controlButton(text: String, primary: Boolean = false, action: () -> Unit) = TextView(this).apply {
    this.text = text; textSize = if (primary) 15f else 19f; gravity = Gravity.CENTER; setTextColor(Color.WHITE)
    setPadding(if (primary) 20 else 13, 13, if (primary) 20 else 13, 13)
    background = GradientDrawable().apply { setColor(if (primary) Color.argb(190, 105, 111, 132) else Color.argb(100, 220, 225, 240)); cornerRadius = 40f; setStroke(1, Color.argb(70, 255, 255, 255)) }
    setOnClickListener { action() }
  }
}
