package com.dotbeat
import android.app.Notification
import android.content.ComponentName
import android.graphics.*
import android.media.MediaMetadata
import android.media.audiofx.Visualizer
import android.media.session.*
import android.os.*
import android.service.notification.*
import com.nothing.ketchum.Common
import com.nothing.ketchum.Glyph
import com.nothing.ketchum.GlyphMatrixManager

class GlyphService : NotificationListenerService() {
  private val h = Handler(Looper.getMainLooper())
  private var gm: GlyphMatrixManager? = null
  private var ready = false
  private var shown = false
  private var wasToy = false
  private var alert = ""
  private var alertUntil = 0L
  private var callKey: String? = null
  private var caller = ""
  private var last = ""
  private var since = 0L
  private var retry = 0L
  private var vis: Visualizer? = null
  private val bars = FloatArray(8)
  private val bmp = Bitmap.createBitmap(25, 25, Bitmap.Config.ARGB_8888)
  private val cv = Canvas(bmp)
  private val paint = Paint().apply { color = Color.WHITE }
  private val p by lazy { Shared.prefs(this) }

  private val tick = object : Runnable {
    override fun run() {
      try { draw() } catch (e: Exception) { android.util.Log.e("DotBeat", "draw", e) }
      h.postDelayed(this, 50)
    }
  }

  override fun onListenerConnected() {
    gm = GlyphMatrixManager.getInstance(applicationContext)
    gm?.init(object : GlyphMatrixManager.Callback {
      override fun onServiceConnected(n: ComponentName?) { Shared.n = if (Common.getDeviceMatrixLength() == 13) 13 else 25; gm?.register(if (Shared.n == 13) Glyph.DEVICE_25111p else Glyph.DEVICE_23112); ready = true }
      override fun onServiceDisconnected(n: ComponentName?) { ready = false }
    })
    h.removeCallbacks(tick); h.post(tick)
    alert = "DOTBEAT BY SAIFUDHEEN"; alertUntil = SystemClock.elapsedRealtime() + 8000
  }

  override fun onListenerDisconnected() {
    h.removeCallbacks(tick); ready = false; stopVis(); stopSand()
    gm?.closeAppMatrix(); gm?.unInit()
  }

  override fun onNotificationPosted(s: StatusBarNotification) {
    val n = s.notification
    val title = n.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: ""
    if (n.category == Notification.CATEGORY_CALL) {
      if (n.fullScreenIntent != null && p.getBoolean("calls", true)) { callKey = s.key; caller = title }
      else if (callKey == s.key) callKey = null
      return
    }
    if (n.category == Notification.CATEGORY_MESSAGE && n.flags and Notification.FLAG_GROUP_SUMMARY == 0) {
      val from = try { packageManager.getApplicationLabel(packageManager.getApplicationInfo(s.packageName, 0)).toString() } catch (e: Exception) { s.packageName }
      Shared.messages.remove(from)
      Shared.messages[from] = "$title says ${n.extras.getCharSequence(Notification.EXTRA_TEXT) ?: ""}"
    }
    if (!p.getBoolean("notes", true) || s.isOngoing || s.packageName == packageName || title.isEmpty()) return
    if (n.category == Notification.CATEGORY_TRANSPORT || n.extras.containsKey(Notification.EXTRA_MEDIA_SESSION)) return
    if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
    val app = try {
      packageManager.getApplicationLabel(packageManager.getApplicationInfo(s.packageName, 0)).toString()
    } catch (e: Exception) { "" }
    val body = n.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString() ?: ""
    alert = when (p.getInt("nstyle", 0)) { 1 -> app; 2 -> title; 3 -> "$title: $body"; else -> "$app: $title" }
    alertUntil = SystemClock.elapsedRealtime() + p.getInt("alert", 8) * 1000L
  }

  override fun onNotificationRemoved(s: StatusBarNotification) { if (s.key == callKey) callKey = null }

  private fun playing(): MediaController? = getSystemService(MediaSessionManager::class.java)
    .getActiveSessions(ComponentName(this, GlyphService::class.java))
    .firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }

  private fun draw() {
    if (!ready) return
    if (Shared.toy != wasToy) { wasToy = Shared.toy; if (wasToy) gm?.closeAppMatrix() else gm?.turnOff() }
    val now = SystemClock.elapsedRealtime()
    val mode = if (Shared.toy) Shared.toyMode else p.getInt("mode", 0)
    bmp.eraseColor(0)
    drewText = false
    val n = Shared.n
    cv.setMatrix(Matrix().apply { setScale(n / 25f, n / 25f) })
    var on = true
    val m = playing()
    val d = m?.metadata
    Shared.title = d?.getString(MediaMetadata.METADATA_KEY_TITLE) ?: ""
    Shared.artist = d?.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: ""
    val total = d?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
    m?.playbackState?.let { if (total > 0) Shared.progress = ((it.position + now - it.lastPositionUpdateTime) / total.toFloat()).coerceIn(0f, 1f) }
    if (now - widgetAt > 1000) { widgetAt = now; try { Widgets.refresh(this) } catch (e: Exception) {} }
    val title = d?.getString(MediaMetadata.METADATA_KEY_TITLE)
    if (now < Shared.msgUntil) text(Shared.msg, null)
    else if (Shared.count > 0) text(Shared.count.toString(), null)
    else if (Shared.cam != null) {}
    else if (callKey != null) text("CALL $caller", null)
    else if (now < alertUntil) {
      text(alert, null)
      if (p.getInt("nframe", 0) == 1 || (p.getInt("nframe", 0) == 2 && now / 300 % 2 == 0L)) {
        cv.setMatrix(null); paint.style = Paint.Style.STROKE
        cv.drawCircle(n / 2f, n / 2f, n / 2f - 0.6f, paint); paint.style = Paint.Style.FILL
      }
    }
    else if (mode == 11) {
      cv.drawRect(4f, 8f, 21f, 19f, paint); cv.drawRect(8f, 6f, 14f, 8f, paint)
      paint.color = Color.BLACK; cv.drawCircle(12.5f, 13.5f, 3.5f, paint); paint.color = Color.WHITE
    }
    else if (mode == 12) text(p.getString("custom", "SAIFUDHEEN")!!, null)
    else if (mode == 14) sand()
    else if (mode == 15) media(now)
    else if (mode == 17) level()
    else if (mode == 18) ball(now)
    else if (mode == 19) life(now)
    else if (mode == 20) pong()
    else if (mode == 16) addon(now, title ?: "")
    else if (mode == 13) focus(now)
    else if (charging(now)) fill(getSystemService(BatteryManager::class.java).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) / 100f, true)
    else if (p.getBoolean("chime", false) && java.util.Calendar.getInstance().let { it.get(12) == 0 && it.get(13) < 8 }) clock()
    else if (mode == 3) clock()
    else if (mode == 4) myToy(now)
    else if (mode == 5) ambient(now)
    else if (mode == 6) weather(now)
    else if (mode == 7) getSystemService(BatteryManager::class.java).let {
      fill(it.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) / 100f, !it.isCharging || now / 500 % 2 == 0L)
    }
    else if (mode == 8) dice(now)
    else if (mode == 9) eyes(now)
    else if (mode == 10) cv.drawCircle(12.5f, 12.5f, (6.5 + 5 * Math.sin(now / 1270.0)).toFloat(), paint)
    else if (mode == 2 && m != null) { equalizer(now); extraStyles(now) }
    else if (m != null && d != null && title != null) {
      val artist = d.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: ""
      var line = ""; var frac = 0f
      if (mode == 0 && p.getBoolean("lyricsOn", true) && p.getInt("lyric", 0) != 3) {
        val ly = Lyrics.get(title, artist, d.getLong(MediaMetadata.METADATA_KEY_DURATION), p)
        val st = m.playbackState!!
        Shared.line = ""
        val pos = st.position + ((now - st.lastPositionUpdateTime) * st.playbackSpeed).toLong() + p.getInt("offset", 10) * 100L - 1000
        val i = ly.indexOfLast { it.first <= pos }
        if (i >= 0) {
          line = ly[i].second
          val end = if (i + 1 < ly.size) ly[i + 1].first else ly[i].first + 4000
          frac = ((pos - ly[i].first).toFloat() / (end - ly[i].first).coerceAtLeast(1)).coerceIn(0f, 1f)
        }
      }
      val words = line.split(" ").filter { it.isNotEmpty() }
      val limit = p.getInt("limit", 0)
      if (limit > 0 && line.length > limit) line = line.take(limit).substringBeforeLast(' ')
      Shared.line = line
      if (line.isNotEmpty()) line = p.getString("lfmt", "")!!.ifEmpty { "{lrc}" }.replace("{lrc}", line)
      val words2 = line.split(" ")
      val gap = mode == 0 && p.getInt("lyric", 0) != 3 && line.isEmpty() && Lyrics.has
      if (gap) { val f = p.getString("inst", "")!!.ifEmpty { "..." }.split("|"); text(f[((now / 700) % f.size).toInt()].replace("{t}", title).replace("{a}", artist), null) }
      else if (line.isNotEmpty() && p.getInt("lyric", 0) == 1) text(words[(frac * words.size).toInt().coerceAtMost(words.lastIndex)], null)
      else if (line.isNotEmpty() && p.getInt("lyric", 0) == 2) words.chunked(2).let { text(it[(frac * it.size).toInt().coerceAtMost(it.lastIndex)].joinToString(" "), null) }
      else if (p.getInt("lyric", 0) == 3) text(title, null)
      else if (line.isNotEmpty()) text(line, frac) else text(p.getString("tfmt", "")!!.ifEmpty { "{t} - {a}" }.replace("{t}", title).replace("{a}", artist), null)
    } else if (Shared.toy || p.getBoolean("idle", false)) clock() else on = false
    if (!(mode == 2 && m != null)) stopVis()
    val length = d?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
    if (length > 0 && length.toString() != song) { song = length.toString(); songAt = now }
    if (p.getBoolean("intro", false) && now - songAt < 600 && Shared.cam == null) {
      bmp.eraseColor(0); cv.setMatrix(null)
      paint.style = Paint.Style.STROKE; paint.strokeWidth = 2f
      cv.drawCircle(n / 2f, n / 2f, (now - songAt) / 600f * n / 2f, paint)
      paint.style = Paint.Style.FILL; paint.strokeWidth = 0f; on = true
    }
    if (mode != 14 && mode != 17 && mode != 18 && mode != 20) stopSand()
    if (p.getBoolean("ring", false) && m != null && d != null && (mode < 3) && callKey == null && now >= alertUntil) {
      val dur = d.getLong(MediaMetadata.METADATA_KEY_DURATION)
      val st = m.playbackState
      if (dur > 0 && st != null) {
        cv.setMatrix(null); paint.style = Paint.Style.STROKE; paint.color = Color.rgb(110, 110, 110)
        cv.drawArc(.5f, .5f, n - .5f, n - .5f, -90f, 360f * ((st.position + now - st.lastPositionUpdateTime) / dur.toFloat()).coerceIn(0f, 1f), false, paint)
        paint.style = Paint.Style.FILL; paint.color = Color.WHITE
      }
    }
    val px = IntArray(n * n)
    bmp.getPixels(px, 0, n, 0, 0, n, n)
    val level = if (p.getBoolean("auto", false)) autoLevel() else p.getInt("bright", 255)
    if (p.getBoolean("off", false)) on = false
    val out = IntArray(n * n) { if (on) Color.blue(px[it]) * Color.alpha(px[it]) / 255 * level / 255 else 0 }
    val c = Shared.cam
    if (c != null && Shared.count == 0 && c.size == out.size) { for (i in out.indices) out[i] = c[i] * level / 255; on = true }
    if (drewText && Shared.cam == null) effect(out, n, now - animAt)
    Shared.frame = out
    try {
      if (Shared.toy) { gm?.setMatrixFrame(boost(out)); Shared.status = "Showing through Glyph Toy" }
      else if (on) { gm?.setAppMatrixFrame(boost(out)); shown = true; Shared.status = "Showing on Glyph" }
      else { if (shown) { gm?.closeAppMatrix(); shown = false }; Shared.status = "Nothing to show" }
    } catch (e: Exception) { Shared.status = "Glyph error: ${e.message}" }
  }

  // frac is progress through a lyric line, so the whole line is shown before the next one
  private fun text(raw: String, frac: Float?) {
    drewText = true
    if (raw != animText) { animText = raw; animAt = SystemClock.elapsedRealtime() }
    val s = java.text.Normalizer.normalize(raw, java.text.Normalizer.Form.NFD).replace('\u2019', '\'')
    val latin = s.none { it.isLetter() && it.code > 127 }
    if (p.getBoolean("still", true) && latin && p.getInt("font", 0) == 0) pixelText(s.filter { it.code < 128 || it == '\u00B0' }.uppercase(), frac)
    else systemText(raw, frac)
  }

  // 3x5 font: each octal digit is one row. Rows are fitted to the round matrix.
  private fun pixelText(s: String, frac: Float?) {
    val now = SystemClock.elapsedRealtime()
    if (s != last) { last = s; since = now; page = -1 }
    val n = Shared.n
    val k = if (p.getInt("big", 0) == 1) 2 else 1
    val ys = if (n == 13) (if (k == 2) listOf(1) else listOf(1, 7)) else if (k == 2) listOf(1, 13) else listOf(4, 10, 16)
    val caps = ys.map { y ->
      val c = (n - 1) / 2f
      val dy = maxOf(Math.abs(y - c), Math.abs(y + 5 * k - 1 - c))
      val half = Math.sqrt(maxOf(0.0, (n / 2.0) * (n / 2.0) - dy * dy))
      (((2 * half).toInt() + k) / (4 * k)).coerceAtLeast(1)
    }
    val words = java.util.ArrayDeque(s.split(" ").filter { it.isNotEmpty() })
    if (k == 1 && n == 25 && p.getBoolean("roll", true)) {
      val rows = mutableListOf<String>()
      for (word in words) {
        for (part in word.chunked(5)) {
          if (rows.isNotEmpty() && rows.last().length + 1 + part.length <= 5) rows[rows.lastIndex] = rows.last() + " " + part
          else rows.add(part)
        }
      }
      val extra = maxOf(0, rows.size - 3) * 6
      val progress = if (frac != null) ((frac - 0.15f) / 0.7f).coerceIn(0f, 1f)
        else (((now - since) % (extra * 160L + 2000) - 1000) / (extra * 160f + 1)).coerceIn(0f, 1f)
      val top = if (extra == 0) (25 - rows.size * 6 + 1) / 2 else 4 - (extra * progress).toInt()
      cv.setMatrix(null)
      rows.forEachIndexed { r, row -> glyphs(row, (25 - (row.length * 4 - 1)) / 2, top + r * 6, 1) }
      return
    }
    val pages = mutableListOf<List<String>>()
    while (words.isNotEmpty()) {
      pages.add(caps.map { cap ->
        var row = ""
        while (words.isNotEmpty()) {
          val w = words.peek()!!
          if (row.isEmpty() && w.length > cap) { row = w.take(cap); words.pop(); words.push(w.drop(cap)); break }
          val next = if (row.isEmpty()) w else "$row $w"
          if (next.length > cap) break
          row = next; words.pop()
        }
        row
      })
    }
    if (pages.isEmpty()) return
    val i = if (frac != null) (frac * pages.size).toInt().coerceAtMost(pages.lastIndex) else ((now - since) / 1800).toInt() % pages.size
    if (i != page) { page = i; pageAt = now }
    val age = now - pageAt
    val anim = 0
    if (anim == 3 && age < 240 && (age / 60) % 2 == 1L) return
    var left = if (anim == 2) (age / 45).toInt() else Int.MAX_VALUE
    val slide = if (anim == 1) (5 - age / 30).coerceAtLeast(0).toInt() else 0
    cv.setMatrix(null)
    pages[i].forEachIndexed { r, row ->
      var x = (n - (row.length * 4 - 1) * k) / 2
      for (ch in row) {
        if (left-- <= 0) return@forEachIndexed
        val g = font[ch] ?: "00000"
        for (gy in 0..4) for (gx in 0..2) if ((g[gy] - '0') and (4 shr gx) != 0) {
          val px = (x + gx * k).toFloat(); val py = (ys[r] + gy * k + slide).toFloat()
          cv.drawRect(px, py, px + k, py + k, paint)
        }
        x += 4 * k
      }
    }
  }

  private fun glyphs(row: String, start: Int, y: Int, k: Int) {
    var x = start
    for (ch in row) {
      val g = font[ch] ?: "00000"
      for (gy in 0..4) for (gx in 0..2) if ((g[gy] - '0') and (4 shr gx) != 0)
        cv.drawRect((x + gx * k).toFloat(), (y + gy * k).toFloat(), (x + gx * k + k).toFloat(), (y + gy * k + k).toFloat(), paint)
      x += 4 * k
    }
  }

  private var page = -1
  private var pageAt = 0L
  private val font by lazy {
    ("ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789.,'!?-:%\"()&/\u00B0".toList() zip
      ("25755 65656 34443 65556 74647 74644 34553 55755 72227 11152 55655 44447 57755 65555 25552 65644 25573 65655 34216 72222 " +
       "55557 55552 55775 55255 55222 71247 75557 26227 71747 71317 55711 74717 74757 71111 75757 75717 " +
       "00002 00024 22000 22202 61202 00700 02020 51245 55000 12221 42224 25256 11244 25200").split(" ")).toMap()
  }

  private fun systemText(s: String, frac: Float?) {
    val now = SystemClock.elapsedRealtime()
    if (s != last) { last = s; since = now }
    cv.setMatrix(Matrix().apply { setScale(Shared.n / 25f, Shared.n / 25f) })
    val t = (now - since) / 1000f
    val size = p.getInt("size", 12).coerceAtLeast(6)
    paint.textSize = size.toFloat()
    paint.typeface = when (p.getInt("font", 0)) {
      2 -> Typeface.SANS_SERIF; 3 -> Typeface.SERIF; 4 -> Typeface.create("sans-serif-condensed", Typeface.BOLD)
      5 -> try { Typeface.createFromFile(java.io.File(filesDir, "font")) } catch (e: Exception) { Typeface.MONOSPACE }
      else -> Typeface.MONOSPACE
    }
    paint.isFakeBoldText = p.getBoolean("bold", false)
    if (p.getBoolean("still", true)) {
      val rows = mutableListOf<String>()
      for (word in s.split(" ").filter { it.isNotEmpty() }) {
        var w = word
        while (w.length > 1 && paint.measureText(w) > 21) {
          val n = paint.breakText(w, true, 21f, null).coerceAtLeast(1)
          rows.add(w.take(n)); w = w.drop(n)
        }
        if (rows.isNotEmpty() && paint.measureText(rows.last() + " " + w) <= 21) rows[rows.lastIndex] = rows.last() + " " + w
        else rows.add(w)
      }
      if (rows.isEmpty()) return
      val pages = rows.chunked((25 / size).coerceAtLeast(1))
      val page = pages[if (frac != null) (frac * pages.size).toInt().coerceAtMost(pages.lastIndex) else (t / 1.5f).toInt() % pages.size]
      var y = (25 - page.size * size) / 2f + size - 1
      for (r in page) { cv.drawText(r, (25 - paint.measureText(r)) / 2, y, paint); y += size }
    } else {
      val w = paint.measureText(s)
      val x = when {
        w <= 25 -> (25 - w) / 2
        frac != null -> 1 - (w - 23) * ((frac - 0.1f) / 0.75f).coerceIn(0f, 1f)
        else -> 25 - (t * p.getInt("speed", 14)) % (w + 25)
      }
      cv.drawText(s, x, 12.5f + size * 0.35f, paint)
    }
  }

  private fun myToy(now: Long) {
    val f = p.getString("art", "")!!.split(";").filter { it.length == 625 }
    if (f.isEmpty()) return text("DRAW IN APP", null)
    val a = f[((now / p.getInt("frameMs", 300)) % f.size).toInt()]
    for (i in 0 until 625) if (a[i] == '1') cv.drawPoint(i % 25 + .5f, i / 25 + .5f, paint)
  }

  private fun ambient(now: Long) {
    if (p.getInt("ambient", 0) == 0) {
      for (x in 0..24) {
        val y = ((now / (60 + x * 37 % 70) + x * 11) % 32).toInt()
        if (x % 2 == 0) cv.drawRect(x.toFloat(), y - 4f, x + 1f, y.toFloat(), paint)
      }
    } else for (k in 0..1) {
      val r = ((now / 90 + k * 7) % 14).toFloat()
      paint.style = Paint.Style.STROKE; cv.drawCircle(12.5f, 12.5f, r, paint); paint.style = Paint.Style.FILL
    }
  }

  private fun dice(now: Long) {
    val t = now / 3000
    val n = if (now % 3000 < 600) (now / 80 % 6).toInt() + 1 else java.util.Random(t).nextInt(6) + 1
    val dots = listOf("4", "08", "048", "0268", "02468", "023568")[n - 1]
    for (c in dots) { val k = c - '0'; cv.drawCircle(6.5f + k % 3 * 6, 6.5f + k / 3 * 6, 2f, paint) }
  }

  private fun eyes(now: Long) {
    val h2 = if (now % 4000 < 150) 1f else 5f
    val look = ((now / 1800 % 3) - 1) * 1.5f
    for (x in listOf(7f, 18f)) {
      cv.drawOval(x - 4, 12.5f - h2, x + 4, 12.5f + h2, paint)
      paint.color = Color.TRANSPARENT; paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
      if (h2 > 1) cv.drawCircle(x + look, 12.5f, 1.6f, paint)
      paint.xfermode = null; paint.color = Color.WHITE
    }
  }

  private fun focus(now: Long) {
    val total = p.getInt("focus", 25) * 60000L
    if (Shared.focusEnd == 0L) return text("FOCUS", null)
    val left = Shared.focusEnd - now
    if (left <= 0) return text("DONE!", null)
    paint.style = Paint.Style.STROKE
    cv.drawArc(1f, 1f, 24f, 24f, -90f, 360f * left / total, false, paint)
    paint.style = Paint.Style.FILL
    text("${(left + 59999) / 60000}", null)
  }

  // 4 seconds of animation, then 3 seconds of temperature
  private fun weather(now: Long) {
    val d = Weather.data(p) ?: return text("SET PLACE", null)
    if (now % 7000 > 4000) return text(Weather.short(p), null)
    val kind = Weather.look(d)
    val t = (now % 1000000) / 1000.0
    for (y in 0..24) for (x in 0..24) if (weatherDot(kind, x, y, t)) dot(x, y, 255)
  }

  private var wasCharging = true
  private var chargeUntil = 0L
  private fun charging(now: Long): Boolean {
    val c = getSystemService(BatteryManager::class.java).isCharging
    if (c && !wasCharging && p.getBoolean("plug", true)) chargeUntil = now + 5000
    wasCharging = c
    return now < chargeUntil
  }

  private var widgetAt = 0L
  private var lux = -1f
  private var lightOn = false
  private fun autoLevel(): Int {
    if (!lightOn) {
      lightOn = true
      val m = getSystemService(android.hardware.SensorManager::class.java)
      m.getDefaultSensor(android.hardware.Sensor.TYPE_LIGHT)?.let {
        m.registerListener(object : android.hardware.SensorEventListener {
          override fun onSensorChanged(e: android.hardware.SensorEvent) { lux = e.values[0] }
          override fun onAccuracyChanged(x: android.hardware.Sensor?, a: Int) {}
        }, it, 3)
      }
    }
    return if (lux < 0) 160 else (60 + lux / 2).toInt().coerceAtMost(255)
  }

  private fun clock() {
    val c = java.util.Calendar.getInstance()
    val h12 = c.get(10).let { if (it == 0) 12 else it }
    val min = c.get(12); val sec = c.get(13)
    val mm = "%02d".format(min)
    cv.setMatrix(Matrix().apply { setScale(Shared.n / 25f, Shared.n / 25f) })
    fun centre(s: String, y: Int, k: Int) = glyphs(s, (25 - (s.length * 4 - 1) * k) / 2, y, k)
    fun ring(i: Int, total: Int, v: Int) {
      val a = i * 2 * Math.PI / total
      dot((12 + 12 * Math.sin(a)).let { Math.round(it).toInt() }, (12 - 12 * Math.cos(a)).let { Math.round(it).toInt() }, v)
    }
    fun hand(turn: Double, len: Float) {
      paint.strokeWidth = 1f
      cv.drawLine(12.5f, 12.5f, 12.5f + len * Math.sin(turn * 2 * Math.PI).toFloat(), 12.5f - len * Math.cos(turn * 2 * Math.PI).toFloat(), paint)
      paint.strokeWidth = 0f
    }
    when (p.getInt("face", 0)) {
      0 -> { centre("$h12", 2, 2); centre(mm, 14, 2) }
      1 -> { centre("$h12:$mm", 7, 1); centre(if (c.get(9) == 0) "AM" else "PM", 15, 1) }
      2 -> { for (i in 0..11) ring(i, 12, 90); hand((h12 % 12 + min / 60.0) / 12, 6f); hand(min / 60.0, 10f) }
      3 -> { for (i in 0..sec) ring(i, 60, 110); centre("$h12:$mm", 10, 1) }
      4 -> { for (i in 1..h12) ring(i, 12, 255); centre(mm, 8, 2) }
      else -> { fill(min / 60f, false); centre("$h12", 7, 2) }
    }
  }

  private fun equalizer(now: Long) {
    if (vis == null && now > retry) try {
      vis = Visualizer(0).apply { captureSize = Visualizer.getCaptureSizeRange()[1]; enabled = true }
    } catch (e: Exception) { retry = now + 10000 }
    val wave = vis?.let { val b = ByteArray(it.captureSize); if (it.getWaveForm(b) == Visualizer.SUCCESS) b else null }
    for (i in bars.indices) {
      val target = if (wave != null) {
        val step = wave.size / bars.size
        (0 until step).maxOf { Math.abs((wave[i * step + it].toInt() and 255) - 128) } / 128f
      } else (0.5 + 0.45 * Math.sin(now / (110.0 + i * 23) + i * 1.7)).toFloat()
      bars[i] += (target - bars[i]) * if (target > bars[i]) 0.6f else 0.2f
      val height = 2 + bars[i] * 17
      when (p.getInt("eq", 8)) {
        0 -> cv.drawRect(1f + i * 3, 21 - height, 3f + i * 3, 21f, paint)
        1 -> cv.drawRect(1f + i * 3, 12.5f - height / 2, 3f + i * 3, 12.5f + height / 2, paint)
        2 -> {
          val a = i * Math.PI / 4
          paint.strokeWidth = 2f
          cv.drawLine(12.5f + 3 * Math.cos(a).toFloat(), 12.5f + 3 * Math.sin(a).toFloat(),
            12.5f + (3 + height / 2) * Math.cos(a).toFloat(), 12.5f + (3 + height / 2) * Math.sin(a).toFloat(), paint)
          paint.strokeWidth = 0f
        }
        else -> {}
      }
    }
  }

  private var song = ""
  private var songAt = 0L
  private val peaks = FloatArray(8)

  private fun extraStyles(now: Long) {
    val level = bars.average().toFloat()
    paint.style = Paint.Style.FILL
    when (p.getInt("eq", 8)) {
      8 -> towers(now, false)
      9 -> towers(now, true)
      10 -> fill(level * 1.6f, true)
      3 -> for (x in 0..24) {
        val y = 12 + (Math.sin(x / 2.5 + now / 120.0) * (2 + bars[x * 8 / 25] * 9)).toInt()
        cv.drawRect(x.toFloat(), y.toFloat(), x + 1f, y + 2f, paint)
      }
      4 -> for (i in 0..7) {
        peaks[i] = maxOf(bars[i], peaks[i] - 0.025f)
        val x = 1f + i * 3
        val top = 20 - (bars[i] * 15).toInt()
        val peak = 19 - (peaks[i] * 15).toInt()
        cv.drawRect(x, top.toFloat(), x + 2, 21f, paint)
        cv.drawRect(x, peak - 1f, x + 2, peak.toFloat(), paint)
      }
      5 -> {
        cv.drawCircle(12.5f, 12.5f, 2 + level * 7, paint)
        paint.style = Paint.Style.STROKE
        cv.drawCircle(12.5f, 12.5f, 4 + ((now / 70) % 9) + level * 2, paint)
        paint.style = Paint.Style.FILL
      }
      6 -> for (i in 0..39) {
        val a = i * 2.4
        val r = (now / (90.0 - level * 50) + i * 5) % 13
        val x = (12.5 + r * Math.cos(a)).toInt().toFloat()
        val y = (12.5 + r * Math.sin(a)).toInt().toFloat()
        cv.drawRect(x, y, x + 1, y + 1, paint)
      }
      7 -> {
        val k = 0.7f + level * 0.6f
        cv.drawCircle(12.5f - 4 * k, 10f, 4.5f * k, paint)
        cv.drawCircle(12.5f + 4 * k, 10f, 4.5f * k, paint)
        cv.drawPath(Path().apply { moveTo(12.5f - 8.4f * k, 11f); lineTo(12.5f + 8.4f * k, 11f); lineTo(12.5f, 11 + 10 * k); close() }, paint)
      }
    }
  }

  private fun boost(f: IntArray) = IntArray(f.size) { f[it] * 4095 / 255 }

  private val cols = FloatArray(25)

  private fun dot(x: Int, y: Int, v: Int) { paint.color = Color.rgb(v, v, v); cv.drawRect(x.toFloat(), y.toFloat(), x + 1f, y + 1f, paint); paint.color = Color.WHITE }

  // Gapless spectrum: dim body that brightens upward, with a full-bright top LED
  // Log-spaced bands with fast rise and slow fall, adapted from GlyphWorks (AGPL-3.0)
  private fun towers(now: Long, centre: Boolean) {
    val fft = vis?.let { val b = ByteArray(it.captureSize); if (it.getFft(b) == Visualizer.SUCCESS) b else null }
    val pairs = if (fft != null) (fft.size - 2) / 2 else 0
    for (x in 0..24) {
      val target = if (fft != null) {
        val from = Math.pow(pairs.toDouble(), x / 25.0).toInt().coerceIn(1, pairs) - 1
        val to = Math.pow(pairs.toDouble(), (x + 1) / 25.0).toInt().coerceIn(from + 1, pairs)
        var sum = 0.0
        for (k in from until to) sum += Math.hypot(fft[2 + k * 2].toDouble(), fft[3 + k * 2].toDouble())
        (sum / (to - from) / 128 * (1 + 1.6 * x / 24)).toFloat().coerceAtMost(1f)
      } else (0.5 + 0.4 * Math.sin(now / 160.0 + x * 0.6) * Math.sin(now / 430.0 + x)).toFloat()
      cols[x] = if (target > cols[x]) cols[x] + (target - cols[x]) * 0.5f else maxOf(target, cols[x] * 0.87f)
      val len = (cols[x] * if (centre) 12 else 25).toInt().coerceAtLeast(1)
      for (i in 0 until len) {
        val v = if (len == 1) 80 else if (i == len - 1) 255 else 87
        if (centre) { dot(x, 12 - i, v); dot(x, 12 + i, v) } else dot(x, 24 - i, v)
      }
    }
  }

  private var web: android.webkit.WebView? = null
  private var loaded = ""
  private var addonFrame = IntArray(625)

  // Add-ons are .js files with a frame(t, info) function. No network, files or phone APIs.
  private fun addon(now: Long, title: String) {
    val files = java.io.File(filesDir, "addons").listFiles()?.sortedBy { it.name } ?: emptyList()
    if (files.isEmpty()) return text("IMPORT ADD-ON", null)
    val f = files[p.getInt("addon", 0) % files.size]
    val key = f.name + f.lastModified()
    if (key != loaded) {
      loaded = key; addonFrame = IntArray(625)
      web?.destroy()
      web = android.webkit.WebView(this).apply {
        settings.javaScriptEnabled = true
        settings.blockNetworkLoads = true
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        loadData(android.util.Base64.encodeToString(("<script>" + f.readText() + "</script>").toByteArray(), 0), "text/html", "base64")
      }
    }
    val info = org.json.JSONObject().put("title", title).put("text", p.getString("custom", ""))
      .put("battery", getSystemService(BatteryManager::class.java).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY))
    web?.evaluateJavascript("frame($now,$info)") { r ->
      try { val a = org.json.JSONArray(r); addonFrame = IntArray(625) { a.optInt(it).coerceIn(0, 255) } } catch (e: Exception) {}
    }
    for (i in 0 until 625) dot(i % 25, i / 25, addonFrame[i])
  }

  private fun fill(f: Float, show: Boolean) {
    val rows = (f.coerceIn(0f, 1f) * 25).toInt().coerceAtLeast(1)
    for (i in 0 until rows) for (x in 0..24) dot(x, 24 - i, if (i == rows - 1) { if (show) 255 else 60 } else 30 + 80 * i / rows)
  }

  private var sensors: android.hardware.SensorManager? = null
  private var gx = 0f
  private var gy = 9f
  private val grains = BooleanArray(625) { it / 25 in 4..10 && it % 25 in 6..18 }
  private val tilt = object : android.hardware.SensorEventListener {
    override fun onSensorChanged(e: android.hardware.SensorEvent) { gx = e.values[0]; gy = e.values[1] }
    override fun onAccuracyChanged(s: android.hardware.Sensor?, a: Int) {}
  }

  private fun stopSand() { sensors?.unregisterListener(tilt); sensors = null }

  // Sand that falls toward whichever way the phone is tilted (matrix is seen from the back)
  private fun sand() {
    if (sensors == null) sensors = getSystemService(android.hardware.SensorManager::class.java).also {
      it.registerListener(tilt, it.getDefaultSensor(android.hardware.Sensor.TYPE_ACCELEROMETER), 60000)
    }
    val dx = if (gx > 2) 1 else if (gx < -2) -1 else 0
    val dy = if (gy > 2) 1 else if (gy < -2) -1 else 0
    fun free(x: Int, y: Int) = x in 0..24 && y in 0..24 && (x - 12) * (x - 12) + (y - 12) * (y - 12) <= 156 && !grains[y * 25 + x]
    val order = (0 until 625).filter { grains[it] }.sortedByDescending { it % 25 * dx + it / 25 * dy }
    for (i in order) {
      val x = i % 25; val y = i / 25
      val side = if (Math.random() < 0.5) 1 else -1
      val moves = listOf(x + dx to y + dy, x + dx + side * dy to y + dy + side * dx, x + dx - side * dy to y + dy - side * dx)
      val to = if (dx == 0 && dy == 0) null else moves.firstOrNull { free(it.first, it.second) }
      if (to != null) { grains[i] = false; grains[to.second * 25 + to.first] = true }
    }
    for (i in 0 until 625) if (grains[i]) dot(i % 25, i / 25, 255)
  }

  private var mediaBytes = ByteArray(0)
  private var mediaStamp = 0L

  private fun media(now: Long) {
    val f = java.io.File(filesDir, "media")
    if (f.lastModified() != mediaStamp) { mediaStamp = f.lastModified(); mediaBytes = f.readBytes() }
    val count = mediaBytes.size / 625
    if (count == 0) return text("PICK IN APP", null)
    val start = (now / 100 % count).toInt() * 625
    for (i in 0 until 625) dot(i % 25, i / 25, mediaBytes[start + i].toInt() and 255)
  }

  private var drewText = false
  private var animText = ""
  private var animAt = 0L

  private fun effect(f: IntArray, n: Int, age: Long) {
    val kind = p.getInt("anim", 0)
    if (kind == 0) return
    val src = f.copyOf()
    val t = (age / 600f).coerceAtMost(1f)
    for (i in f.indices) {
      val x = i % n; val y = i / n
      f[i] = when (kind) {
        1, 4 -> { val from = y + (if (kind == 1) -1 else 1) * ((1 - t) * n).toInt(); if (from in 0 until n) src[from * n + x] else 0 }
        2 -> if ((y / 6) * n + x < age / 9) src[i] else 0 // typewriter
        3 -> if (age < 500 && age / 80 % 2 == 1L) 0 else src[i]
        5 -> (src[i] * t).toInt()
        6 -> { val from = y - ((1 - t) * (x * 7 % 11 + 4)).toInt(); if (from >= 0) src[from * n + x] else 0 }
        7 -> if (Math.abs(x - n / 2) <= t * n / 2) src[i] else 0
        8 -> { val s = if (age < 400 && y % 3 == (age / 60 % 3).toInt()) 3 else 0; src[y * n + (x + s) % n] }
        else -> { val from = y + Math.round(Math.sin(age / 160.0 + x / 3.0)).toInt(); if (from in 0 until n) src[from * n + x] else 0 }
      }
    }
  }

  private fun tiltOn() { if (sensors == null) sensors = getSystemService(android.hardware.SensorManager::class.java).also {
    it.registerListener(tilt, it.getDefaultSensor(android.hardware.Sensor.TYPE_ACCELEROMETER), 60000) } }

  private fun level() {
    tiltOn()
    paint.style = Paint.Style.STROKE; cv.drawCircle(12.5f, 12.5f, 4f, paint); paint.style = Paint.Style.FILL
    cv.drawCircle(12.5f + (gx * 1.5f).coerceIn(-9f, 9f), 12.5f - (gy * 1.5f).coerceIn(-9f, 9f), 2.5f, paint)
  }

  private var asked = -1
  private var answer = "ASK"
  private fun ball(now: Long) {
    tiltOn()
    if (asked != Shared.ask || Math.hypot(gx.toDouble(), gy.toDouble()) > 14) {
      asked = Shared.ask
      answer = listOf("YES", "NO", "MAYBE", "SURE", "LATER", "NEVER", "TRY IT").random()
    }
    text(answer, null)
  }

  private var cells = BooleanArray(625)
  private var lifeAt = 0L
  private var steps = 0
  private fun life(now: Long) {
    if (now - lifeAt > 250) {
      lifeAt = now
      if (steps++ % 80 == 0 || cells.none { it }) cells = BooleanArray(625) { Math.random() < 0.3 }
      else cells = BooleanArray(625) { i ->
        var k = 0
        for (dy in -1..1) for (dx in -1..1) if ((dx != 0 || dy != 0) && cells[(i / 25 + dy + 25) % 25 * 25 + (i % 25 + dx + 25) % 25]) k++
        k == 3 || (k == 2 && cells[i])
      }
    }
    for (i in 0 until 625) if (cells[i]) dot(i % 25, i / 25, 255)
  }

  private var bx = 12f
  private var by = 8f
  private var vx = 0.35f
  private var vy = 0.4f
  private var score = 0
  private fun pong() {
    tiltOn()
    val pad = (12 - gx * 2).coerceIn(5f, 19f)
    bx += vx; by += vy
    if (bx < 4 || bx > 20) { vx = -vx; bx = bx.coerceIn(4f, 20f) }
    if (by < 3) vy = Math.abs(vy)
    if (by >= 20 && vy > 0) {
      if (Math.abs(bx - pad) <= 3.5f) { vy = -vy; score++ } else { score = 0; bx = 12f; by = 5f }
    }
    cv.drawRect(pad - 3, 21f, pad + 4, 22f, paint)
    cv.drawRect(bx, by, bx + 2, by + 2, paint)
    for (i in 0 until score % 10) dot(8 + i, 1, 90)
  }

  private fun stopVis() { vis?.release(); vis = null }
}
