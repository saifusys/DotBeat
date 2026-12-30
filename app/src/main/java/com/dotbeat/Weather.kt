package com.dotbeat
import android.content.SharedPreferences
import org.json.JSONObject
import java.net.URL
import java.net.URLEncoder
import kotlin.concurrent.thread

object Weather {
  @Volatile private var at = 0L
  @Volatile var error = ""
  private var key = ""

  fun kind(code: Int) = when (code) { 0, 1 -> "Clear"; 2, 3 -> "Cloudy"; 45, 48 -> "Fog"; in 71..77, 85, 86 -> "Snow"; in 95..99 -> "Storm"; else -> "Rain" }

  fun look(d: JSONObject?): String {
    val c = d?.getJSONObject("current") ?: return "Cloudy"
    val k = kind(c.getInt("weather_code"))
    return if (k == "Clear" && c.optInt("is_day", 1) == 0) "Night" else k
  }

  fun data(p: SharedPreferences): JSONObject? {
    val place = p.getString("city", "")!!
    val gps = p.getString("gps", "")!!
    val k = "$place|$gps"
    val now = System.currentTimeMillis()
    if ((place.isNotEmpty() || gps.isNotEmpty()) && (k != key || now - at > 900000)) {
      key = k; at = now
      thread {
        try {
          var lat = gps.substringBefore(','); var lon = gps.substringAfter(','); var name = "My location"
          if (gps.isEmpty()) {
            val r = JSONObject(URL("https://geocoding-api.open-meteo.com/v1/search?count=1&name=" + URLEncoder.encode(place.substringBefore(',').trim(), "UTF-8")).readText())
              .getJSONArray("results").getJSONObject(0)
            lat = r.getString("latitude"); lon = r.getString("longitude"); name = r.getString("name")
          }
          val w = JSONObject(URL("https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&timezone=auto&current=temperature_2m,apparent_temperature,relative_humidity_2m,wind_speed_10m,weather_code,is_day&daily=temperature_2m_max,temperature_2m_min,weather_code").readText())
          p.edit().putString("weather", w.put("name", name).toString()).apply(); error = ""
        } catch (e: Exception) { error = "Weather failed: ${e.message}"; at = now - 840000 }
      }
    }
    return p.getString("weather", null)?.let { JSONObject(it) }
  }

  fun short(p: SharedPreferences) = data(p)?.getJSONObject("current")?.let { "${Math.round(it.getDouble("temperature_2m"))}\u00B0C" } ?: "SET PLACE"
}
