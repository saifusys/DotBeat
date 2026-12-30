package com.dotbeat
import android.content.Context
import android.graphics.*
import android.view.View

// One dot of the weather animation, shared by the app and the Glyph
fun weatherDot(kind: String, x: Int, y: Int, t: Double): Boolean {
  fun inside(cx: Double, cy: Double, r: Double) = Math.hypot(x - cx, y - cy) <= r
  val drift = Math.sin(t) * 1.5
  val cloud = inside(9 + drift, 13.0, 4.0) || inside(14 + drift, 11.0, 5.0) || inside(17 + drift, 14.0, 3.5)
  val ray = Math.hypot(x - 12.0, y - 12.0) in 7.5..(9.5 + Math.sin(t * 3)) && ((Math.atan2(y - 12.0, x - 12.0) + t / 2) * 8 / Math.PI).toInt() % 2 == 0
  val drop = y > 16 && x % 4 < 2 && (y - (t * (if (kind == "Snow") 4 else 12)).toInt() + x * 3).mod(6) == 0
  val star = (x * 31 + y * 17) % 29 == 0 && Math.sin(t * 2 + x + y) > 0
  return when (kind) {
    "Clear" -> inside(12.0, 12.0, 5.0) || ray
    "Night" -> (inside(12.0, 12.0, 6.5) && !inside(15.0, 10.0, 5.5)) || star
    "Cloudy" -> cloud
    "Fog" -> y % 3 == 0 && (x + (t * 4).toInt() + y) % 9 < 6
    "Storm" -> cloud || (drop && t % 2 < 1.7) || t % 2 > 1.85
    else -> cloud || drop
  }
}

class WeatherArt(c: Context, private val kind: String) : View(c) {
  private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
  override fun onDraw(cv: Canvas) {
    val t = (System.currentTimeMillis() % 1000000) / 1000.0
    val s = height / 25f
    val left = (width - s * 25) / 2
    paint.color = Color.BLACK
    cv.drawCircle(width / 2f, height / 2f, height / 2f, paint)
    for (y in 0..24) for (x in 0..24) {
      if (Math.hypot(x - 12.0, y - 12.0) > 12.5) continue
      paint.color = if (weatherDot(kind, x, y, t)) Color.WHITE else Color.rgb(30, 30, 30)
      cv.drawCircle(left + (x + .5f) * s, (y + .5f) * s, s * .38f, paint)
    }
    postInvalidateDelayed(80)
  }
}
