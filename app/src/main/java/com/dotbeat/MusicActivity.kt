package com.dotbeat
import android.app.*
import android.content.*
import android.graphics.*
import android.media.session.MediaSessionManager
import android.os.*
import android.view.*
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject
import java.net.URL
import java.net.URLEncoder
import kotlin.concurrent.thread

class MusicActivity : Activity() {
  private lateinit var list: LinearLayout
  private lateinit var now: TextView
  private val h = Handler(Looper.getMainLooper())
  private val p by lazy { Shared.prefs(this) }

  private fun remote() = runCatching {
    getSystemService(MediaSessionManager::class.java).getActiveSessions(ComponentName(this, GlyphService::class.java)).firstOrNull()
  }.getOrNull()

  override fun onCreate(b: Bundle?) {
    super.onCreate(b)
    requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 1)
    val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.BLACK); setPadding(32, 90, 32, 24) }
    root.addView(TextView(this).apply { text = "Music"; textSize = 40f; typeface = Typeface.SERIF; setTextColor(Color.WHITE) })
    root.addView(Preview(this), LinearLayout.LayoutParams(-1, 360))
    now = TextView(this).apply { setTextColor(Color.WHITE); textSize = 17f; gravity = Gravity.CENTER; maxLines = 2 }
    root.addView(now)
    row(root, "\u23EE" to { control(-1) }, "\u23EF" to { control(0) }, "\u23ED" to { control(1) })
    val search = EditText(this).apply { hint = "Search Audius"; setTextColor(Color.WHITE); setHintTextColor(Color.GRAY); setSingleLine() }
    root.addView(search)
    row(root, "Search" to { fetch("search?query=" + URLEncoder.encode(search.text.toString(), "UTF-8") + "&") }, "Trending" to { fetch("trending?") },
      "Liked" to { show(saved("fav")) }, "Saved" to { show(saved("down")) }, "\u2699" to { options() })
    list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    root.addView(ScrollView(this).apply { addView(list) }, LinearLayout.LayoutParams(-1, 0, 1f))
    root.addView(Nav.bar(this, 3))
    setContentView(root)
    fetch("trending?")
  }

  private val update = object : Runnable {
    override fun run() {
      val m = remote()?.metadata
      now.text = m?.let { "${it.getString(android.media.MediaMetadata.METADATA_KEY_TITLE)}\n${it.getString(android.media.MediaMetadata.METADATA_KEY_ARTIST) ?: ""}" }
        ?: Player.current?.let { "${it.title}\n${it.artist}" } ?: "Pick a song, or play one in any music app"
      h.postDelayed(this, 1000)
    }
  }
  override fun onResume() { super.onResume(); h.post(update) }
  override fun onPause() { super.onPause(); h.removeCallbacks(update) }

  // Controls whichever app is playing, including this one
  private fun control(d: Int) {
    val c = remote()
    if (c == null) { if (d == 0) Player.toggle() else Player.skip(d); return }
    if (d < 0) c.transportControls.skipToPrevious() else if (d > 0) c.transportControls.skipToNext()
    else if (c.playbackState?.state == android.media.session.PlaybackState.STATE_PLAYING) c.transportControls.pause() else c.transportControls.play()
  }

  private fun row(parent: LinearLayout, vararg items: Pair<String, () -> Unit>) {
    val line = LinearLayout(this)
    items.forEach { (t, run) -> line.addView(Button(this).apply {
      text = t; isAllCaps = false; setTextColor(Color.WHITE)
      background = android.graphics.drawable.GradientDrawable().apply { setColor(Color.rgb(28, 28, 28)); cornerRadius = 48f }
      setOnClickListener { performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); run() }
    }, LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(6, 6, 6, 6) }) }
    parent.addView(line)
  }

  private fun saved(key: String): List<Track> = JSONArray(p.getString(key, "[]")).let { a -> (0 until a.length()).map { Track.of(a.getJSONObject(it)) } }
  private fun store(key: String, tracks: List<Track>) = p.edit().putString(key, JSONArray(tracks.map { it.json() }).toString()).apply()

  private fun note(t: String) { list.removeAllViews(); list.addView(TextView(this).apply { text = t; setTextColor(Color.GRAY) }) }

  private fun fetch(path: String) {
    note("Loading...")
    thread {
      try {
        val key = p.getString("audius", "")!!
        val url = "https://api.audius.co/v1/tracks/${path}app_name=DotBeat&limit=30" + if (key.isEmpty()) "" else "&api_key=$key"
        val data = JSONObject(URL(url).readText()).getJSONArray("data")
        val tracks = (0 until data.length()).map { data.getJSONObject(it) }.map {
          Track(it.getString("id"), it.getString("title"), it.getJSONObject("user").getString("name"), it.optInt("duration"),
            it.optBoolean("is_downloadable", it.optBoolean("downloadable")))
        }
        runOnUiThread { show(tracks) }
      } catch (e: Exception) { runOnUiThread { note("Could not load: ${e.message}") } }
    }
  }

  private fun show(tracks: List<Track>) {
    if (tracks.isEmpty()) return note("Nothing here yet")
    list.removeAllViews()
    tracks.forEachIndexed { i, t ->
      list.addView(TextView(this).apply {
        text = "${t.title}\n${t.artist}" + if (t.dl) "  \u2B07" else ""
        setTextColor(Color.WHITE); textSize = 15f; maxLines = 2; setPadding(28, 26, 28, 26)
        setOnClickListener { Player.start(this@MusicActivity, tracks, i) }
        setOnLongClickListener { menu(t, tracks); true }
      })
    }
  }

  private fun menu(t: Track, tracks: List<Track>) {
    AlertDialog.Builder(this).setTitle(t.title).setItems(arrayOf("Like or unlike", "Play next", "Download (if the artist allows)", "Remove download")) { _, i ->
      when (i) {
        0 -> saved("fav").let { f -> store("fav", if (f.any { it.id == t.id }) f.filter { it.id != t.id } else f + t) }
        1 -> if (Player.queue.isEmpty()) Player.start(this, listOf(t), 0) else Player.queue = Player.queue.toMutableList().apply { add(Player.index + 1, t) }
        2 -> if (!t.dl) Toast.makeText(this, "The artist has not allowed downloads", Toast.LENGTH_LONG).show() else {
          getSystemService(DownloadManager::class.java).enqueue(DownloadManager.Request(android.net.Uri.parse("https://api.audius.co/v1/tracks/${t.id}/stream?app_name=DotBeat"))
            .setTitle(t.title).setDestinationInExternalFilesDir(this, "Music", "${t.id}.mp3"))
          store("down", saved("down").filter { it.id != t.id } + t)
        }
        else -> { Player.file(this, t).delete(); store("down", saved("down").filter { it.id != t.id }) }
      }
      Unit
    }.show()
  }

  private fun options() {
    val names = arrayOf("Crossfeed: " + on("feed"), "DJ crossfade: ${p.getInt("fade", 0)} s", "Shuffle: " + on("shuffle"), "Repeat one: " + on("repeat"), "Sleep in 30 minutes")
    AlertDialog.Builder(this).setTitle("Player").setItems(names) { _, i ->
      when (i) {
        0 -> { flip("feed"); Player.crossfeed = p.getBoolean("feed", false) }
        1 -> p.edit().putInt("fade", (p.getInt("fade", 0) + 3) % 15).apply()
        2 -> flip("shuffle")
        3 -> flip("repeat")
        else -> Player.sleepAt = SystemClock.elapsedRealtime() + 1800000
      }
      options()
    }.setPositiveButton("Done", null).show()
  }
  private fun on(k: String) = if (p.getBoolean(k, false)) "on" else "off"
  private fun flip(k: String) = p.edit().putBoolean(k, !p.getBoolean(k, false)).apply()
}
