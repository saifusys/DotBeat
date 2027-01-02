package com.dotbeat
import android.app.Activity
import android.content.*
import android.graphics.*
import android.os.Bundle
import android.provider.Settings
import android.view.MotionEvent
import android.view.View
import android.widget.*
import android.graphics.BitmapFactory

class Preview(c: Context) : View(c) {
  private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
  override fun onDraw(cv: Canvas) {
    val n = Shared.n
    val s = minOf(width, height) / n.toFloat()
    val left = (width - s * n) / 2
    paint.color = Color.BLACK
    cv.drawCircle(width / 2f, n * s / 2, n * s / 2, paint)
    val f = Shared.frame
    for (y in 0 until n) for (x in 0 until n) {
      if (f.size != n * n) break
      val c = (n - 1) / 2f
      if ((x - c) * (x - c) + (y - c) * (y - c) > n * n / 4f) continue
      val v = f[y * n + x].coerceIn(28, 255)
      paint.color = Color.rgb(v, v, v)
      cv.drawCircle(left + (x + .5f) * s, (y + .5f) * s, s * .38f, paint)
    }
    postInvalidateDelayed(50)
  }
}

class Intro(c: Context) : View(c) {
  private val start = System.currentTimeMillis()
  private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
  override fun onDraw(cv: Canvas) {
    val t = System.currentTimeMillis() - start
    cv.drawColor(Color.BLACK)
    val gap = width / 16f
    intArrayOf(2, 4, 7, 5, 6, 3, 2).forEachIndexed { col, h ->
      val grow = ((t - col * 60) / 450f).coerceIn(0f, 1f)
      for (row in 0 until (h * grow + .5f).toInt()) {
        paint.color = if (col == 2 && row == 6) Color.rgb(215, 25, 33) else Color.WHITE
        cv.drawCircle(width / 2f + (col - 3) * gap, height / 2f + (3 - row) * gap, gap * .38f, paint)
      }
    }
    if (t > 1100) alpha = (1f - (t - 1100) / 300f).coerceAtLeast(0f)
    if (t < 1400) postInvalidateOnAnimation() else post { (parent as? android.view.ViewGroup)?.removeView(this) }
  }
}

class MainActivity : Activity() {
  private val dark get() = (resources.configuration.uiMode and 48) == 32
  private val bg get() = if (dark) Color.BLACK else Color.rgb(242, 242, 242)
  private val fg get() = if (dark) Color.WHITE else Color.BLACK
  private val tile get() = if (dark) Color.rgb(28, 28, 28) else Color.WHITE
  private lateinit var box: LinearLayout
  private val p by lazy { Shared.prefs(this) }
  private var current = ""
  private var scroller: ScrollView? = null

  // press-in animation with a small vibration
  private fun feel(v: View) = v.setOnTouchListener { x, e ->
    if (e.action == MotionEvent.ACTION_DOWN) {
      x.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
      x.animate().scaleX(.94f).scaleY(.94f).setDuration(70).start()
    } else if (e.action == MotionEvent.ACTION_UP || e.action == MotionEvent.ACTION_CANCEL) {
      x.animate().scaleX(1f).scaleY(1f).setDuration(180).setInterpolator(android.view.animation.OvershootInterpolator()).start()
    }
    false
  }

  override fun onCreate(b: Bundle?) {
    super.onCreate(b)
    val log = java.io.File(filesDir, "crash.txt")
    val old = Thread.getDefaultUncaughtExceptionHandler()
    Thread.setDefaultUncaughtExceptionHandler { t, e -> log.writeText(e.stackTraceToString()); old?.uncaughtException(t, e) }
    if (log.exists()) android.app.AlertDialog.Builder(this).setTitle("Last error").setMessage(log.readText().take(1500))
      .setPositiveButton("Clear") { _, _ -> log.delete() }.show()
    open("")
    if (b == null && intent.action == Intent.ACTION_MAIN) Shared.prefs(this).getInt("startTab", 0).let { if (it > 0) Nav.go(this, it) }
    if (intent.getBooleanExtra("tools", false)) open("AI")
    if (b == null && !intent.getBooleanExtra("ask", false)) addContentView(Intro(this), android.view.ViewGroup.LayoutParams(-1, -1))
    if (intent.getBooleanExtra("ask", false)) { open("AI"); voice(20) }
  }

  override fun onKeyDown(k: Int, e: android.view.KeyEvent): Boolean {
    val d = when (k) { android.view.KeyEvent.KEYCODE_VOLUME_UP -> 64; android.view.KeyEvent.KEYCODE_VOLUME_DOWN -> -64; else -> return super.onKeyDown(k, e) }
    if (current.isNotEmpty()) return super.onKeyDown(k, e)
    p.edit().putInt("bright", (p.getInt("bright", 255) + d).coerceIn(64, 255)).putBoolean("auto", false).apply()
    open("")
    return true
  }

  @Deprecated("Deprecated in Java")
  override fun onBackPressed() { if (current.isEmpty()) finish() else open("") }

  private fun text(t: String, size: Float, color: Int = fg) = TextView(this).apply {
    text = t; textSize = size; setTextColor(color); setPadding(12, 16, 12, 16); box.addView(this)
  }

  private fun card(c: Int) = android.graphics.drawable.GradientDrawable().apply { setColor(c); cornerRadius = 60f }

  private fun row(vararg names: String) {
    val line = LinearLayout(this)
    for (name in names) line.addView(LinearLayout(this).apply {
      orientation = LinearLayout.VERTICAL; gravity = android.view.Gravity.BOTTOM; setPadding(56, 48, 48, 48)
      background = card(tile); minimumHeight = 330
      addView(TextView(context).apply { text = name; textSize = 19f; setTextColor(fg) })
      addView(TextView(context).apply { text = about[name]; textSize = 13f; setTextColor(Color.GRAY) })
      setOnClickListener { if (name == "Dot AI") this@MainActivity.startActivity(Intent(this@MainActivity, AssistantActivity::class.java)) else if (name == "Widgets") this@MainActivity.startActivity(Intent(this@MainActivity, StudioActivity::class.java)) else this@MainActivity.open(name) }
      this@MainActivity.feel(this)
    }, LinearLayout.LayoutParams(0, -1, 1f).apply { setMargins(8, 8, 8, 8) })
    box.addView(line)
  }

  private val about = mapOf("Lyrics" to "Words on the Glyph", "Visualizer" to "Dancing bars", "Clock" to "12-hour faces",
    "Camera" to "Mirror and photos", "Notifications" to "Calls and messages", "Essential Key" to "Press actions",
    "My content" to "Text, media, drawing", "Toys" to "Games and tools", "Permissions" to "Set up once", "Weather" to "Live conditions", "About" to "Me and licenses", "Dot AI" to "Chat, voice and assistant", "Widgets" to "Gallery and studio", "Glyph Toys" to "Choose on the Glyph Button")

  private fun brightness() {
    val line = LinearLayout(this).apply { setPadding(0, 32, 0, 32) }
    listOf(64, 128, 192, 255, 0).forEach { v ->
      val lit = if (v == 0) p.getBoolean("auto", false) else !p.getBoolean("auto", false) && p.getInt("bright", 255) >= v
      line.addView(TextView(this).apply {
        text = if (v == 0) "A" else ""; gravity = android.view.Gravity.CENTER; setTextColor(if (lit) bg else fg)
        background = card(if (lit) fg else Color.GRAY)
        setOnClickListener { p.edit().putBoolean("auto", v == 0).apply(); if (v > 0) p.edit().putInt("bright", v).apply(); this@MainActivity.open("") }
        feel(this)
      }, LinearLayout.LayoutParams(0, if (v == 0) 90 else 30, 1f).apply { setMargins(12, if (v == 0) 0 else 30, 12, 0) })
    }
    box.addView(line)
  }

  private fun openWeather(choose: Boolean) {
    if (!choose) {
      for (name in listOf(p.getString("wapp", "")!!, "com.nothing.weather")) {
        val i = packageManager.getLaunchIntentForPackage(name)
        if (i != null) { startActivity(i); return }
      }
    }
    val all = packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
    val named = all.filter { "weather" in (it.loadLabel(packageManager).toString() + it.activityInfo.packageName).lowercase() }
    val list = if (choose || named.isEmpty()) all.sortedBy { it.loadLabel(packageManager).toString().lowercase() } else named
    android.app.AlertDialog.Builder(this).setTitle("Your weather app").setItems(list.map { it.loadLabel(packageManager).toString() }.toTypedArray()) { _, i ->
      val name = list[i].activityInfo.packageName
      p.edit().putString("wapp", name).apply()
      packageManager.getLaunchIntentForPackage(name)?.let { startActivity(it) }
    }.show()
  }

  private fun voice(code: Int) {
    try { startActivityForResult(Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
      .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM), code) }
    catch (e: Exception) { Toast.makeText(this, "Voice typing is not available", Toast.LENGTH_LONG).show() }
  }

  private fun answerBox(title: String, body: String) {
    android.app.AlertDialog.Builder(this).setTitle(title).setMessage(body).setPositiveButton("OK", null).show()
  }

  private fun askGlyph(system: String, question: String) {
    Toast.makeText(this, "Thinking...", Toast.LENGTH_SHORT).show()
    AI.ask(p, system, question) { answer, error ->
      if (isDestroyed) return@ask
      if (answer == null) answerBox("AI", error)
      else { p.edit().putString("custom", answer).putInt("mode", 12).putBoolean("off", false).apply(); answerBox("Also on your Glyph", answer) }
    }
  }

  private fun makeToy(idea: String) {
    Toast.makeText(this, "Building your toy...", Toast.LENGTH_LONG).show()
    AI.ask(p, "Reply with only plain JavaScript, no markdown. Define function frame(t, info): t is time in ms. Return an array of 625 brightness values 0-255 for a 25x25 round display, row by row. No libraries, DOM or network.", idea) { answer, error ->
      if (isDestroyed) return@ask
      val code = answer?.lines()?.filterNot { it.startsWith("```") }?.joinToString("\n")
      if (code == null || "function frame" !in code) answerBox("Toy not made", error.ifEmpty { "The AI did not return a toy. Try again." })
      else {
        val dir = java.io.File(filesDir, "addons").apply { mkdirs() }
        val name = "ai_${System.currentTimeMillis()}.js"
        java.io.File(dir, name).writeText(code)
        p.edit().putInt("addon", dir.list()!!.sorted().indexOf(name)).putInt("mode", 16).putBoolean("off", false).apply()
        answerBox("Toy ready", "It should now be on your Glyph.")
      }
    }
  }

  private fun locate() {
    if (checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION) != 0) {
      requestPermissions(arrayOf(android.Manifest.permission.ACCESS_COARSE_LOCATION), 3); return
    }
    val m = getSystemService(android.location.LocationManager::class.java)
    val provider = m.getProviders(true).firstOrNull { it == "network" } ?: m.getProviders(true).firstOrNull { it != "passive" }
    if (provider == null) { Toast.makeText(this, "Turn on Location", Toast.LENGTH_LONG).show(); return }
    m.getCurrentLocation(provider, null, mainExecutor) { l ->
      if (l == null) Toast.makeText(this, "Location not found, try a town name", Toast.LENGTH_LONG).show()
      else { p.edit().putString("gps", "${l.latitude},${l.longitude}").remove("weather").apply(); Weather.data(p); box.postDelayed({ open("Weather") }, 3000) }
    }
  }

  override fun onRequestPermissionsResult(code: Int, names: Array<out String>, results: IntArray) {
    if (code == 3 && results.firstOrNull() == 0) locate()
  }

  private fun show(mode: Int) = button("Show on Glyph now") { p.edit().putInt("mode", mode).putBoolean("off", false).apply() }

  private fun pick(request: Int) = startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), request)

  private fun field(hint: String, key: String, label: String) {
    val e = EditText(this).apply { this.hint = hint; setText(p.getString(key, "")); setTextColor(fg); setHintTextColor(Color.GRAY) }
    box.addView(e)
    button(label) { p.edit().putString(key, e.text.toString().trim()).apply() }
  }

  private fun open(name: String) {
    val keep = if (name == current) scroller?.scrollY ?: 0 else 0
    val fresh = name != current
    current = name
    box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(32, 96, 32, 96) }
    val sv = ScrollView(this).apply { setBackgroundColor(bg); addView(box) }
    scroller = sv
    if (name.isEmpty()) setContentView(LinearLayout(this).apply {
      orientation = LinearLayout.VERTICAL; setBackgroundColor(bg)
      addView(sv, LinearLayout.LayoutParams(-1, 0, 1f)); addView(Nav.bar(this@MainActivity, 0))
    }) else setContentView(sv)
    if (keep > 0) sv.post { sv.scrollTo(0, keep) }
    if (fresh) { box.alpha = 0f; box.translationY = 60f; box.animate().alpha(1f).translationY(0f).setDuration(220).start() }
    text(name.ifEmpty { "DotBeat" }, 44f).typeface = Typeface.SERIF
    if (name.isEmpty() || name in listOf("Lyrics", "Clock", "Visualizer")) box.addView(Preview(this), LinearLayout.LayoutParams(-1, 620))
    when (name) {
      "" -> {
        text("Made by Saifudheen  \u2022  25.0", 13f, Color.GRAY)
        brightness()
        toggle("Glyph output off", "off", false)
        val status = text("", 13f, Color.GRAY)
        status.postDelayed(object : Runnable { override fun run() { status.text = Shared.status; if (status.isAttachedToWindow) status.postDelayed(this, 1000) } }, 300)
        text("Display", 15f, Color.GRAY); row("Lyrics", "Visualizer"); row("Clock", "Camera")
        text("Tools", 15f, Color.GRAY); row("Glyph Toys"); row("Notifications", "Essential Key"); row("My content", "Toys"); row("Widgets"); row("Dot AI"); row("Weather", "About"); row("Permissions")
      }
      "Lyrics" -> {
        toggle("Lyrics on", "lyricsOn", true); show(0)
        cycle("Font", "font", listOf("Dot", "Mono", "Sans", "Serif", "Condensed", "My font"))
        button("Import a .ttf or .otf font") { pick(9) }
        cycle("Dot font size", "big", listOf("Small", "Large"))
        slider("Other font size", "size", 6, 22, 11)
        toggle("Bold", "bold", false); toggle("Still text", "still", true); toggle("Roll whole line", "roll", true)
        cycle("Style", "lyric", listOf("Full line", "Word by word", "Two words", "Player live lyrics"))
        cycle("Animation", "anim", listOf("None", "Slide up", "Typewriter", "Blink in", "Drop down", "Fade", "Rain in", "Curtain", "Glitch", "Wave"))
        slider("Timing (10 = normal)", "offset", 0, 30, 10); slider("Scroll speed", "speed", 4, 35, 14)
        toggle("Song progress ring", "ring", false)
        toggle("Ring animation when the song changes", "intro", false)
        field("Custom lyrics API (blank = lrclib.net)", "api", "Save API")
        cycle("Provider order", "order", listOf("LRCLIB first", "NetEase first", "KuGou first"))
        toggle("Use custom API", "p_custom", true); toggle("LRCLIB", "p_lrclib", true); toggle("NetEase (unofficial)", "p_netease", false); toggle("KuGou (unofficial)", "p_kugou", false)
        field("Title format: {t} - {a}", "tfmt", "Save title format")
        field("Lyric format: {lrc}", "lfmt", "Save lyric format")
        field("Instrumental frames, split by |", "inst", "Save instrumental")
        slider("Line length limit (0 = none)", "limit", 0, 120, 0)
        toggle("Remove credit lines", "credits", true)
        field("Title filter (regex)", "mre", "Save title filter")
        field("Lyrics filter (regex)", "lre", "Save lyrics filter")
        button("Show last lyrics search result") { Toast.makeText(this, Lyrics.status, Toast.LENGTH_LONG).show() }
      }
      "Visualizer" -> { show(2); cycle("Style", "eq", listOf("Bars", "Mirror", "Burst", "Wave", "Peaks", "Pulse", "Galaxy", "Heartbeat", "Towers", "Centre towers", "Level fill")) }
      "Clock" -> { show(3); cycle("Face", "face", listOf("Stacked", "Digital AM/PM", "Analog", "Seconds ring", "Hour dots", "Minute fill")); toggle("Clock when nothing is playing", "idle", false); toggle("Hourly chime (show time on the hour)", "chime", false) }
      "Camera" -> {
        cycle("Timer (0 = off)", "timer", listOf("0", "3 s", "5 s", "10 s"))
        toggle("Use timer for Glyph and Essential Key too", "backTimer", false)
        button("Open camera") { startActivity(Intent(this, CameraActivity::class.java)) }
        slider("Stays on (seconds)", "camStay", 10, 120, 45); slider("Auto photo after (0 = off)", "camAuto", 0, 15, 0); slider("Zoom", "camZoom", 1, 10, 1)
      }
      "Notifications" -> {
        toggle("Show battery when charging starts", "plug", true); toggle("Calls", "calls", true); toggle("Notifications", "notes", true); slider("Seconds shown", "alert", 3, 20, 8)
        cycle("Text", "nstyle", listOf("App + sender", "App only", "Sender only", "Sender + message"))
        cycle("Border", "nframe", listOf("None", "Ring", "Blinking ring"))
      }
      "Essential Key" -> {
        keys()
        text("Essential Space", 20f)
        text("To stop it taking your presses, turn it off in app settings. If Android will not allow that, run the copied commands in a Shizuku shell. Use 'enable' to turn it back on.", 13f, Color.GRAY)
        listOf("com.nothing.ntessentialspace", "com.nothing.ntessentialrecorder").forEach { pkg ->
          button("App settings: " + pkg.substringAfterLast('.')) {
            try { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:$pkg"))) }
            catch (e: Exception) { Toast.makeText(this, "Not found on this phone", Toast.LENGTH_SHORT).show() }
          }
        }
        button("Copy Shizuku commands") {
          getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("cmd",
            "pm disable-user --user 0 com.nothing.ntessentialspace\npm disable-user --user 0 com.nothing.ntessentialrecorder"))
          Toast.makeText(this, "Copied", Toast.LENGTH_SHORT).show()
        }
      }
      "My content" -> {
        field("Custom text", "custom", "Save text"); show(12)
        button("Pick image, GIF or video") { pick(7) }
        button("Import add-on (.js)") { pick(8) }
        cycle("Add-on number", "addon", (1..20).map { "$it" })
        button("Draw") { open("Draw") }
      }
      "Draw" -> builder()
      "Toys" -> {
        Shared.modes.forEachIndexed { i, n -> if (i in listOf(5, 6, 7, 8, 9, 10, 13, 14, 17, 18, 19, 20)) button(n) { p.edit().putInt("mode", i).putBoolean("off", false).apply() } }
        slider("Focus minutes", "focus", 1, 90, 25)
      }
      "Glyph Toys" -> {
        text("Add only the toys you want. The Glyph Button then moves between just those.", 15f)
        button("Open Nothing's toy manager") {
          try { startActivity(Intent().setComponent(ComponentName("com.nothing.thirdparty", "com.nothing.thirdparty.matrix.toys.manager.ToysManagerActivity"))) }
          catch (e: Exception) { Toast.makeText(this, "Open Settings, then Glyph Interface", Toast.LENGTH_LONG).show() }
        }
      }
      "Weather" -> {
        val d = Weather.data(p)
        if (d != null) {
          val c = d.getJSONObject("current"); val day = d.getJSONObject("daily")
          val kind = Weather.kind(c.getInt("weather_code"))
          box.addView(WeatherArt(this, Weather.look(d)), LinearLayout.LayoutParams(-1, 600))
          text("${Math.round(c.getDouble("temperature_2m"))}\u00B0  $kind", 40f).typeface = Typeface.MONOSPACE
          text("${d.optString("name")}\nFeels like ${c.getDouble("apparent_temperature")}\u00B0\nHumidity ${c.getInt("relative_humidity_2m")}%\nWind ${c.getDouble("wind_speed_10m")} km/h", 17f)
          for (i in 0..4) text("${day.getJSONArray("time").getString(i).drop(5)}   ${Weather.kind(day.getJSONArray("weather_code").getInt(i))}   ${Math.round(day.getJSONArray("temperature_2m_max").getDouble(i))}\u00B0 / ${Math.round(day.getJSONArray("temperature_2m_min").getDouble(i))}\u00B0", 14f, Color.GRAY)
        } else text(Weather.error.ifEmpty { "Choose a place, then tap Refresh" }, 15f, Color.GRAY)
        button("Use my location") { locate() }
        val e = EditText(this).apply { hint = "Or type a town"; setText(p.getString("city", "")); setTextColor(fg); setHintTextColor(Color.GRAY) }
        box.addView(e)
        button("Search town") { p.edit().putString("city", e.text.toString().trim()).putString("gps", "").remove("weather").apply(); Weather.data(p); box.postDelayed({ open("Weather") }, 3000) }
        button("Refresh") { open("Weather") }
        show(6)
        button("Open AccuWeather") {
          val app = packageManager.getLaunchIntentForPackage("com.accuweather.android")
          startActivity(app ?: Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://www.accuweather.com")))
        }
        button("Open my weather app") { openWeather(false) }
        button("Choose weather app") { openWeather(true) }
        text("Weather data by Open-Meteo.com", 12f, Color.GRAY)
      }
      "About" -> {
        val photo = java.io.File(filesDir, "me")
        box.addView(ImageView(this).apply {
          if (photo.exists()) setImageBitmap(BitmapFactory.decodeFile(photo.path)) else setImageResource(R.drawable.toy)
          scaleType = ImageView.ScaleType.CENTER_CROP; background = card(Color.DKGRAY); clipToOutline = true
          setOnClickListener { pick(10) }
        }, LinearLayout.LayoutParams(400, 400).apply { gravity = android.view.Gravity.CENTER_HORIZONTAL })
        text("Developed by Saifudheen\nwith \u2764 from India", 20f).gravity = android.view.Gravity.CENTER
        button("Source code on GitHub") { startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://github.com/saifusys/DotBeat"))) }
        button("Check for updates") { startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://github.com/saifusys/DotBeat/releases"))) }
        About.sections.forEach { (title, body) -> text(title, 20f).typeface = Typeface.SERIF; text(body, 14f, Color.GRAY) }
        button("Licenses and credits") { open("Licenses") }
        text("Privacy: song title and artist are sent to the lyrics providers you turn on. Your place is sent to Open-Meteo. Notifications stay on your phone. No ads or tracking.", 13f, Color.GRAY)
        text("Unofficial app. Not affiliated with Nothing or any music service.", 13f, Color.GRAY)
      }
      "Licenses" -> listOf("DotBeat" to "GNU AGPL-3.0, \u00A9 2026 Saifudheen", "GlyphWorks by linuxct" to "GNU AGPL-3.0 (visualizer adapted)",
        "Glyph Matrix SDK" to "Nothing's developer terms", "Open-Meteo" to "Weather data, CC BY 4.0", "LRCLIB" to "Community lyrics").forEach { (n, l) -> text("$n\n$l", 17f) }
      "AI" -> {
        val question = EditText(this).apply { hint = "Ask something, or describe a toy"; setTextColor(fg); setHintTextColor(Color.GRAY) }
        box.addView(question)
        fun typed() = question.text.toString().trim()
        button("Ask") { if (typed().isNotEmpty()) askGlyph("Answer in under 15 words, plain English.", typed()) }
        button("Ask by voice") { voice(20) }
        button("Weather advice") {
          val d = Weather.data(p)
          if (d == null) Toast.makeText(this, "Set a place in Weather first", Toast.LENGTH_LONG).show()
          else askGlyph("Give one short tip, under 15 words, on what to wear or carry.", d.getJSONObject("current").toString())
        }
        button("Make a Glyph toy from my words") { if (typed().isNotEmpty()) makeToy(typed()) }
        text("Notes", 20f)
        text(p.getString("notes", "")!!.ifEmpty { "No notes yet" }, 14f, Color.GRAY)
        button("Speak a new note") { voice(21) }
        button("Summarize my notes") { askGlyph("Summarize these notes as a short to-do list.", p.getString("notes", "")!!) }
        button("Delete all notes") { p.edit().remove("notes").apply(); open("AI") }
        text("Your API", 20f)
        field("Address, ending in /v1", "aiurl", "Save address")
        field("Model name", "aimodel", "Save model")
        field("API key (blank if none)", "aikey", "Save key")
        text("Questions, notes you summarize and weather data go to the address you enter.", 12f, Color.GRAY)
      }
      "Permissions" -> {
        button("Notification access") { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
        button("Audio and camera") { requestPermissions(arrayOf(android.Manifest.permission.RECORD_AUDIO, android.Manifest.permission.CAMERA), 1) }
        button("Display over other apps") { startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, android.net.Uri.parse("package:$packageName"))) }
        button("Essential Key service") { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
      }
    }
  }

  override fun onActivityResult(request: Int, result: Int, data: Intent?) {
    if (request == 20 || request == 21) {
      val said = data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)?.firstOrNull() ?: return
      if (request == 20) askGlyph("Answer in under 15 words, plain English.", said)
      else { p.edit().putString("notes", "\u2022 $said\n" + p.getString("notes", "")).apply(); open("AI") }
      return
    }
    val uri = data?.data ?: return
    if (request == 10) {
      contentResolver.openInputStream(uri)?.use { i -> java.io.File(filesDir, "me").outputStream().use { i.copyTo(it) } }
      open("About"); return
    }
    if (request == 9) {
      contentResolver.openInputStream(uri)?.use { i -> java.io.File(filesDir, "font").outputStream().use { i.copyTo(it) } }
      p.edit().putInt("font", 5).apply(); return
    }
    if (request == 8) {
      try {
        val name = contentResolver.query(uri, null, null, null, null)?.use { c ->
          c.moveToFirst(); c.getString(c.getColumnIndexOrThrow(android.provider.OpenableColumns.DISPLAY_NAME))
        } ?: "addon.js"
        val code = contentResolver.openInputStream(uri)!!.use { it.readBytes() }
        require(name.endsWith(".js") && code.size < 200000 && String(code).contains("function frame"))
        val dir = java.io.File(filesDir, "addons").apply { mkdirs() }
        java.io.File(dir, java.io.File(name).name).writeBytes(code)
        val index = dir.list()!!.sorted().indexOf(java.io.File(name).name)
        p.edit().putInt("addon", index).putInt("mode", 16).apply()
        Toast.makeText(this, "Add-on installed", Toast.LENGTH_LONG).show()
      } catch (e: Exception) { Toast.makeText(this, "Not a DotBeat add-on", Toast.LENGTH_LONG).show() }
      return
    }
    if (request != 7) return
    Toast.makeText(this, "Converting...", Toast.LENGTH_SHORT).show()
    kotlin.concurrent.thread {
      val ok = try { Media.convert(this, uri); true } catch (e: Exception) { false }
      runOnUiThread {
        if (ok) p.edit().putInt("mode", 15).apply()
        Toast.makeText(this, if (ok) "Showing on Glyph" else "Could not read that file", Toast.LENGTH_LONG).show()
      }
    }
  }

  private fun cycle(title: String, key: String, names: List<String>) {
    lateinit var btn: Button
    val def = if (key == "eq") 8 else 0
    fun label() = "$title: ${names[p.getInt(key, def) % names.size]}"
    btn = button(label()) { p.edit().putInt(key, (p.getInt(key, def) + 1) % names.size).apply(); btn.text = label() }
  }

  private fun keys() {
    button("1. Turn on Key service") { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
    button("2. Learn my key (tap, then press it)") { Shared.learn = true }
    listOf("Single press", "Double press", "Triple press", "Long press").forEachIndexed { g, name ->
      cycle(name, "g$g", KeyService.actions)
      button("$name: choose app (for Open app)") {
        val apps = packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
          .sortedBy { it.loadLabel(packageManager).toString().lowercase() }
        android.app.AlertDialog.Builder(this).setItems(apps.map { it.loadLabel(packageManager).toString() }.toTypedArray()) { _, i ->
          p.edit().putString("app$g", apps[i].activityInfo.packageName).putInt("g$g", KeyService.actions.indexOf("Open app")).apply(); open("Essential Key")
        }.show()
      }
    }
  }

  private fun builder() {
    val frames = p.getString("art", "")!!.split(";").filter { it.length == 625 }.map { it.toCharArray() }.toMutableList()
    if (frames.isEmpty()) frames.add(CharArray(625) { '0' })
    var n = 0
    fun save() = p.edit().putString("art", frames.joinToString(";") { String(it) }).apply()
    p.edit().putInt("mode", 4).apply()
    val info = TextView(this).apply { setTextColor(fg) }
    val pad = object : View(this) {
      private val dot = Paint(Paint.ANTI_ALIAS_FLAG)
      private var ink = '1'
      override fun onDraw(c: Canvas) {
        val s = width / 25f
        for (k in 0 until 625) {
          if (k == 0) c.drawColor(Color.BLACK)
          dot.color = if (frames[n][k] == '1') Color.WHITE else Color.rgb(45, 45, 45)
          c.drawCircle((k % 25 + .5f) * s, (k / 25 + .5f) * s, s * .4f, dot)
        }
        info.text = "Frame ${n + 1} of ${frames.size}"
      }
      override fun onTouchEvent(e: MotionEvent): Boolean {
        parent.requestDisallowInterceptTouchEvent(true)
        val s = width / 25f
        val x = (e.x / s).toInt(); val y = (e.y / s).toInt()
        if (x in 0..24 && y in 0..24) {
          if (e.action == MotionEvent.ACTION_DOWN) ink = if (frames[n][y * 25 + x] == '1') '0' else '1'
          frames[n][y * 25 + x] = ink; save(); invalidate()
        }
        return true
      }
    }
    box.addView(info)
    box.addView(pad, LinearLayout.LayoutParams(-1, resources.displayMetrics.widthPixels - 96))
    button("Add frame (copies this one)") { frames.add(n + 1, frames[n].clone()); n++; save(); pad.invalidate() }
    button("Next frame") { n = (n + 1) % frames.size; pad.invalidate() }
    button("Delete frame") { if (frames.size > 1) frames.removeAt(n) else frames[0].fill('0'); n = 0; save(); pad.invalidate() }
    slider("Frame time (ms)", "frameMs", 80, 1000, 300)
  }

  private fun button(t: String, run: () -> Unit) = Button(this).apply {
    text = t; isAllCaps = false; setTextColor(fg); setOnClickListener { run() }
    feel(this)
    background = android.graphics.drawable.GradientDrawable().apply { setColor(tile); cornerRadius = 48f; setStroke(2, tile) }
    box.addView(this, LinearLayout.LayoutParams(-1, -2).apply { setMargins(0, 10, 0, 10) })
  }

  private fun toggle(t: String, key: String, def: Boolean) = box.addView(Switch(this).apply {
    text = t; setTextColor(fg); setPadding(0, 24, 0, 24); isChecked = p.getBoolean(key, def)
    setOnCheckedChangeListener { s, v -> s.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY); p.edit().putBoolean(key, v).apply() }
  })

  private fun slider(t: String, key: String, min: Int, max: Int, def: Int) {
    val label = TextView(this).apply { setTextColor(fg); setPadding(0, 32, 0, 8); text = "$t: ${p.getInt(key, def)}" }
    box.addView(label)
    box.addView(SeekBar(this).apply {
      this.min = min; this.max = max; progress = p.getInt(key, def)
      setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
        override fun onProgressChanged(s: SeekBar?, v: Int, u: Boolean) { label.text = "$t: $v"; p.edit().putInt(key, v).apply() }
        override fun onStartTrackingTouch(s: SeekBar?) {}
        override fun onStopTrackingTouch(s: SeekBar?) {}
      })
    })
  }
}
