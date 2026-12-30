package com.dotbeat
import android.appwidget.*
import android.content.*
import android.content.res.Configuration
import android.graphics.*
import android.os.BatteryManager
import android.widget.RemoteViews

object Widgets {
  private val last = HashMap<String, String>()

  fun refresh(c: Context, force: Boolean = false) {
    val p = Shared.prefs(c)
    val man = AppWidgetManager.getInstance(c)
    val dark = (c.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    for ((name, cls) in listOf("clock" to ClockWidget::class.java, "weather" to WeatherWidget::class.java, "music" to MusicWidget::class.java, "battery" to BatteryWidget::class.java)) {
      val ids = man.getAppWidgetIds(ComponentName(c, cls))
      if (ids.isEmpty()) continue
      val cal = java.util.Calendar.getInstance()
      val (big, small) = when (name) {
        "clock" -> "${cal.get(10).let { if (it == 0) 12 else it }}:${"%02d".format(cal.get(12))}" to if (cal.get(9) == 0) "AM" else "PM"
        "weather" -> Weather.short(p) to (Weather.data(p)?.let { it.optString("name") + " \u2022 " + Weather.kind(it.getJSONObject("current").getInt("weather_code")) } ?: "Open DotBeat")
        "music" -> Shared.line.ifEmpty { Shared.title.ifEmpty { "Nothing playing" } } to Shared.artist
        else -> "${c.getSystemService(BatteryManager::class.java).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)}%" to "Battery"
      }
      val state = "$big|$small|$dark"
      if (!force && last[name] == state) continue
      last[name] = state
      val w = if (name == "music") 800 else 400
      val bmp = Bitmap.createBitmap(w, 400, Bitmap.Config.ARGB_8888)
      val cv = Canvas(bmp)
      val paint = Paint(Paint.ANTI_ALIAS_FLAG)
      paint.color = if (dark) Color.rgb(27, 27, 27) else Color.rgb(242, 242, 242)
      cv.drawRoundRect(0f, 0f, w.toFloat(), 400f, 80f, 80f, paint)
      paint.color = Color.rgb(215, 25, 33); cv.drawCircle(w - 60f, 60f, 14f, paint)
      paint.color = if (dark) Color.WHITE else Color.BLACK
      paint.typeface = Typeface.MONOSPACE; paint.textSize = if (name == "music") 56f else 110f
      while (paint.measureText(big) > w - 60 && paint.textSize > 40f) paint.textSize -= 4f
      var y = 220f; var rest = big
      while (rest.isNotEmpty() && y <= 290f) {
        val n = paint.breakText(rest, true, w - 60f, null).coerceAtLeast(1)
        cv.drawText(rest.take(n), 40f, y, paint); rest = rest.drop(n); y += 66f
      }
      paint.typeface = Typeface.SANS_SERIF; paint.textSize = 36f; paint.color = Color.GRAY
      cv.drawText(small.take(if (name == "music") 40 else 18), 40f, 360f, paint)
      man.updateAppWidget(ids, RemoteViews(c.packageName, R.layout.widget).apply { setImageViewBitmap(R.id.img, bmp) })
    }
  }
}

open class BaseWidget : AppWidgetProvider() {
  override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) = Widgets.refresh(c, true)
}
class ClockWidget : BaseWidget()
class WeatherWidget : BaseWidget()
class MusicWidget : BaseWidget()
class BatteryWidget : BaseWidget()
