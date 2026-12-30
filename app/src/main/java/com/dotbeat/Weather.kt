package com.dotbeat
import org.json.JSONObject
import java.net.URL
import java.net.URLEncoder
import kotlin.concurrent.thread

object Weather {
  @Volatile private var value = "..."
  private var city = ""
  private var at = 0L
  fun get(c: String): String {
    if (c.isEmpty()) return "SET CITY"
    val now = System.currentTimeMillis()
    if (c != city || now - at > 1800000) {
      city = c; at = now
      thread {
        try {
          val g = JSONObject(URL("https://geocoding-api.open-meteo.com/v1/search?count=1&name=" + URLEncoder.encode(c, "UTF-8")).readText())
            .getJSONArray("results").getJSONObject(0)
          val w = JSONObject(URL("https://api.open-meteo.com/v1/forecast?current=temperature_2m&latitude=" +
            g.getDouble("latitude") + "&longitude=" + g.getDouble("longitude")).readText())
          value = Math.round(w.getJSONObject("current").getDouble("temperature_2m")).toString() + "\u00B0C"
        } catch (e: Exception) { value = "NO DATA"; at = now - 1740000 }
      }
    }
    return value
  }
}
