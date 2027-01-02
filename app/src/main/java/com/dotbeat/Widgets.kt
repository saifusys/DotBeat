package com.dotbeat
import android.appwidget.*
import android.content.*
import android.content.res.Configuration
import android.graphics.*
import android.os.BatteryManager
import android.widget.RemoteViews

// One layer of a widget. Positions and sizes are in units where the widget is 100 tall.
data class Layer(var t: String, var x: Float, var y: Float, var s: Float, var w: Float, var h: Float, var c: Int, var a: Int, var f: Int, var v: String,
  var r: Float = 0f, var q: Float = 20f, var g: Int = -1, var sh: Int = 0) {
  fun save() = "$t|$x|$y|$s|$w|$h|$c|$a|$f|$v|$r|$q|$g|$sh"
}

object Widgets {
  val names = listOf("Clock", "Weather", "Music", "Battery", "Date", "Lyrics", "Custom1", "Custom2", "Custom3")
  val classes = listOf(ClockWidget::class.java, WeatherWidget::class.java, MusicWidget::class.java, BatteryWidget::class.java, DateWidget::class.java,
    LyricsWidget::class.java, Custom1Widget::class.java, Custom2Widget::class.java, Custom3Widget::class.java)
  val colors = listOf("Ink", "Nothing red", "Gray", "Card", "White", "Black", "Yellow", "Blue")
  val variables = listOf("{time}", "{ampm}", "{day}", "{date}", "{title}", "{artist}", "{lyric}", "{battery}", "{temp}", "{condition}", "{place}", "{hour}", "{minute}", "{month}", "{feels}", "{humidity}")
  val taps = listOf("Open DotBeat", "Play / pause", "Next song")
  private val last = HashMap<String, String>()
  private const val glyphs = "25755 65656 34443 65556 74647 74644 34553 55755 72227 11152 55655 44447 57755 65555 25552 65644 25573 65655 34216 72222 55557 55552 55775 55255 55222 71247 75557 26227 71747 71317 55711 74717 74757 71111 75757 75717 02020 00002 51245 25200 00700 11244"
  private val dots = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789:.%\u00B0-/".toList().zip(glyphs.split(" ")).toMap()

  private fun bg(wide: Boolean) = "rect|${if (wide) 100 else 50}|50|0|${if (wide) 200 else 100}|100|3|100|0|~grid|${if (wide) 100 else 50}|50|0|${if (wide) 200 else 100}|100|2|22|0|"
  fun isWide(name: String) = name in listOf("Music", "Lyrics", "Custom2")

  fun preset(name: String): String = when (name) {
    "Clock" -> "${bg(false)}~dot|50|42|34|0|0|0|100|0|{time}~text|50|76|11|0|0|2|100|1|{ampm}~circle|85|15|5|0|0|1|100|0|"
    "Weather" -> "${bg(false)}~dot|50|40|36|0|0|0|100|0|{temp}~text|50|70|11|0|0|0|100|0|{condition}~text|50|86|9|0|0|2|100|0|{place}"
    "Music" -> "${bg(true)}~circle|36|50|27|0|0|5|100|0|~circle|36|50|9|0|0|1|100|0|~text|130|36|13|112|0|0|100|0|{title}~text|130|56|10|112|0|2|100|1|{artist}~bar|130|76|0|112|5|1|100|0|song"
    "Battery" -> "${bg(false)}~ring|50|50|38|0|7|1|100|0|battery~dot|50|50|18|0|0|0|100|0|{battery}"
    "Date" -> "${bg(false)}~text|50|24|14|0|0|1|100|1|{day}~dot|50|60|38|0|0|0|100|0|{date}"
    "Lyrics" -> "${bg(true)}~circle|186|14|4|0|0|1|100|0|~text|100|48|15|180|0|0|100|0|{lyric}~text|100|86|9|180|0|2|100|1|{title}"
    "Custom1" -> "${bg(false)}~dot|50|50|24|0|0|0|100|0|DOT"
    "Custom2" -> "${bg(true)}~dot|100|50|30|0|0|0|100|0|SAIFU"
    else -> "${bg(false)}~circle|50|50|36|0|0|1|100|0|~text|50|50|16|0|0|4|100|0|{time}"
  }

  fun load(c: Context, name: String): MutableList<Layer> {
    val saved = if (name.startsWith("Custom")) Shared.prefs(c).getString("wd_$name", null) else null
    return (saved ?: preset(name)).split("~").mapNotNull { row ->
      val v = row.split("|")
      if (v.size < 10) null else runCatching { Layer(v[0], v[1].toFloat(), v[2].toFloat(), v[3].toFloat(), v[4].toFloat(), v[5].toFloat(), v[6].toInt(), v[7].toInt(), v[8].toInt(), v[9], v.getOrNull(10)?.toFloat() ?: 0f, v.getOrNull(11)?.toFloat() ?: 20f,
        v.getOrNull(12)?.toInt() ?: -1, v.getOrNull(13)?.toInt() ?: 0) }.getOrNull()
    }.toMutableList()
  }

  fun expand(c: Context, s: String): String {
    if ('{' !in s) return s
    val cal = java.util.Calendar.getInstance()
    val w = Weather.data(Shared.prefs(c))
    fun f(pattern: String) = java.text.SimpleDateFormat(pattern, java.util.Locale.ENGLISH).format(cal.time)
    val cur = w?.getJSONObject("current")
    return s.replace("{hour}", f("h")).replace("{minute}", f("mm")).replace("{month}", f("MMM").uppercase())
      .replace("{feels}", cur?.let { "${Math.round(it.getDouble("apparent_temperature"))}\u00B0" } ?: "--")
      .replace("{humidity}", cur?.let { "${it.getInt("relative_humidity_2m")}%" } ?: "--").replace("{time}", f("h:mm")).replace("{ampm}", f("a")).replace("{day}", f("EEE").uppercase()).replace("{date}", f("d"))
      .replace("{title}", Shared.title.ifEmpty { "Nothing playing" }).replace("{artist}", Shared.artist)
      .replace("{lyric}", Shared.line.ifEmpty { Shared.title.ifEmpty { "No lyrics yet" } })
      .replace("{battery}", "${level(c)}%").replace("{temp}", w?.let { "${Math.round(it.getJSONObject("current").getDouble("temperature_2m"))}\u00B0" } ?: "--")
      .replace("{condition}", w?.let { Weather.look(it) } ?: "Set place").replace("{place}", w?.optString("name") ?: "")
  }

  private fun level(c: Context) = c.getSystemService(BatteryManager::class.java).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)

  fun render(c: Context, layers: List<Layer>, wide: Boolean, selected: Int = -1): Bitmap {
    val k = 4f
    val bmp = Bitmap.createBitmap(if (wide) 800 else 400, 400, Bitmap.Config.ARGB_8888)
    val cv = Canvas(bmp)
    cv.scale(k, k)
    val dark = (c.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    val palette = intArrayOf(if (dark) Color.WHITE else Color.BLACK, Color.rgb(215, 25, 33), Color.GRAY, if (dark) Color.rgb(27, 27, 27) else Color.rgb(242, 242, 242),
      Color.WHITE, Color.BLACK, Color.rgb(255, 196, 0), Color.rgb(70, 130, 255))
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    layers.forEachIndexed { i, l ->
      p.style = Paint.Style.FILL; p.color = palette[l.c % palette.size]; p.alpha = l.a * 255 / 100
      cv.save(); cv.rotate(l.r, l.x, l.y)
      p.shader = if (l.g >= 0) LinearGradient(l.x - l.w / 2, l.y - l.h / 2, l.x + l.w / 2 + 1, l.y + l.h / 2 + 1, p.color, palette[l.g % palette.size], Shader.TileMode.CLAMP) else null
      if (l.sh == 1) p.setShadowLayer(3f, 0f, 1.5f, Color.argb(150, 0, 0, 0)) else p.clearShadowLayer()
      val frac = if (l.v == "song") Shared.progress else level(c) / 100f
      when (l.t) {
        "rect" -> cv.drawRoundRect(l.x - l.w / 2, l.y - l.h / 2, l.x + l.w / 2, l.y + l.h / 2, l.q, l.q, p)
        "image" -> runCatching { BitmapFactory.decodeFile(java.io.File(c.filesDir, l.v).path) }.getOrNull()?.let { pic ->
          val box = RectF(l.x - l.w / 2, l.y - l.h / 2, l.x + l.w / 2, l.y + l.h / 2)
          val scale = maxOf(box.width() / pic.width, box.height() / pic.height)
          val sw = (box.width() / scale).toInt(); val sh = (box.height() / scale).toInt()
          cv.clipPath(Path().apply { addRoundRect(box, l.q, l.q, Path.Direction.CW) })
          cv.drawBitmap(pic, Rect((pic.width - sw) / 2, (pic.height - sh) / 2, (pic.width + sw) / 2, (pic.height + sh) / 2), box, p)
        }
        "grid" -> { var gx = l.x - l.w / 2 + 8; while (gx < l.x + l.w / 2 - 4) { var gy = l.y - l.h / 2 + 8; while (gy < l.y + l.h / 2 - 4) { cv.drawCircle(gx, gy, .8f, p); gy += 8 }; gx += 8 } }
        "circle" -> cv.drawCircle(l.x, l.y, l.s, p)
        "bar" -> {
          p.alpha = 60; cv.drawRoundRect(l.x - l.w / 2, l.y - l.h / 2, l.x + l.w / 2, l.y + l.h / 2, l.h, l.h, p)
          p.alpha = l.a * 255 / 100; cv.drawRoundRect(l.x - l.w / 2, l.y - l.h / 2, l.x - l.w / 2 + l.w * frac, l.y + l.h / 2, l.h, l.h, p)
        }
        "ring" -> for (d in 0 until 40) {
          val a = d * Math.PI / 20
          p.alpha = if (d < frac * 40) l.a * 255 / 100 else 50
          cv.drawCircle(l.x + l.s * Math.sin(a).toFloat(), l.y - l.s * Math.cos(a).toFloat(), l.h / 3, p)
        }
        "dot" -> {
          val text = expand(c, l.v).uppercase()
          if (text.isNotEmpty()) {
            val cell = minOf(l.s / 5, (if (wide) 188f else 90f) / (text.length * 4 - 1))
            var x = l.x - (text.length * 4 - 1) * cell / 2
            for (ch in text) {
              val g = dots[ch] ?: "00000"
              for (gy in 0..4) for (gx in 0..2) if ((g[gy] - '0') and (4 shr gx) != 0) cv.drawCircle(x + gx * cell + cell / 2, l.y + (gy - 2) * cell, cell * .44f, p)
              x += 4 * cell
            }
          }
        }
        else -> {
          p.textSize = l.s.coerceAtLeast(3f); p.textAlign = Paint.Align.CENTER
          p.typeface = when (l.f) { 1 -> Typeface.MONOSPACE; 2 -> Typeface.SERIF; 3 -> Typeface.DEFAULT_BOLD
            4 -> runCatching { Typeface.createFromFile(java.io.File(c.filesDir, "font")) }.getOrDefault(Typeface.SANS_SERIF)
            else -> Typeface.SANS_SERIF }
          var text = expand(c, l.v)
          val room = if (l.w > 0) l.w else if (wide) 190f else 92f
          var y = l.y + p.textSize / 3
          var rows = 0
          while (text.isNotEmpty() && rows++ < 3) {
            var n = p.breakText(text, true, room, null).coerceAtLeast(1)
            if (n < text.length) text.lastIndexOf(' ', n).let { if (it > 0) n = it }
            cv.drawText(text.take(n).trim(), l.x, y, p); text = text.drop(n).trim(); y += p.textSize * 1.15f
          }
        }
      }
      cv.restore(); p.shader = null; p.clearShadowLayer()
      if (i == selected) { p.style = Paint.Style.STROKE; p.strokeWidth = 1f; p.color = Color.rgb(215, 25, 33); cv.drawCircle(l.x, l.y, 4f, p) }
    }
    return bmp
  }

  fun refresh(c: Context, force: Boolean = false) {
    val man = AppWidgetManager.getInstance(c)
    names.forEachIndexed { i, name ->
      val ids = man.getAppWidgetIds(ComponentName(c, classes[i]))
      if (ids.isNotEmpty()) {
        val layers = load(c, name)
        val tap = Shared.prefs(c).getInt("tap_$name", 0) % taps.size
        val state = "$tap" + layers.joinToString { it.save() + expand(c, it.v) } + c.resources.configuration.uiMode +
          layers.filter { it.t == "bar" || it.t == "ring" }.joinToString { "${(Shared.progress * 25).toInt()}" + level(c) }
        if (force || last[name] != state) {
          last[name] = state
          man.updateAppWidget(ids, RemoteViews(c.packageName, R.layout.widget).apply { setImageViewBitmap(R.id.img, render(c, layers, isWide(name)))
            val flags = android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT
            setOnClickPendingIntent(R.id.img, if (tap == 1 || tap == 2)
              android.app.PendingIntent.getBroadcast(c, tap, Intent(c, ClockWidget::class.java).setAction("com.dotbeat.TAP$tap"), flags)
              else android.app.PendingIntent.getActivity(c, tap, Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), flags))
          })
        }
      }
    }
  }
}

open class BaseWidget : AppWidgetProvider() {
  override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) = Widgets.refresh(c, true)
  override fun onReceive(c: Context, i: Intent) {
    val key = when (i.action) { "com.dotbeat.TAP1" -> 85; "com.dotbeat.TAP2" -> 87; else -> return super.onReceive(c, i) }
    val audio = c.getSystemService(android.media.AudioManager::class.java)
    audio.dispatchMediaKeyEvent(android.view.KeyEvent(0, key)); audio.dispatchMediaKeyEvent(android.view.KeyEvent(1, key))
  }
}
class ClockWidget : BaseWidget()
class WeatherWidget : BaseWidget()
class MusicWidget : BaseWidget()
class BatteryWidget : BaseWidget()
class DateWidget : BaseWidget()
class LyricsWidget : BaseWidget()
class Custom1Widget : BaseWidget()
class Custom2Widget : BaseWidget()
class Custom3Widget : BaseWidget()
