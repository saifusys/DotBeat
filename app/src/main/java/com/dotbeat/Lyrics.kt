package com.dotbeat
import org.json.JSONArray
import org.json.JSONObject
import java.net.*
import kotlin.concurrent.thread

object Lyrics {
  private val cache = java.util.concurrent.ConcurrentHashMap<String, List<Pair<Long, String>>>()
  private val tag = Regex("\\[(\\d+):(\\d+(?:\\.\\d+)?)](.*)")
  @Volatile var status = "No search yet"

  fun get(title: String, artist: String, durMs: Long, api: String): List<Pair<Long, String>> {
    val key = "$title|$artist|$api|$durMs"
    cache[key]?.let { return it }
    cache[key] = emptyList()
    thread {
      val t = title.replace(Regex("\\(.*?\\)|\\[.*?]| - .*(Remaster|Version|Edit|From).*", RegexOption.IGNORE_CASE), "").trim()
      val a = artist.removeSuffix(" - Topic")
      val first = a.split(",", "&", ";", " feat")[0].trim()
      var custom = api.trim()
      if (custom.isNotEmpty() && !custom.startsWith("http")) custom = "https://$custom"
      val lib = "https://lrclib.net/api/search?"
      val urls = mutableListOf<String>()
      if (custom.isNotEmpty()) urls.add(if (custom.contains("{title}")) custom.replace("{title}", enc(t)).replace("{artist}", enc(first))
        else custom.trimEnd('/') + "/api/search?track_name=${enc(t)}&artist_name=${enc(first)}")
      urls.add(lib + "track_name=${enc(t)}&artist_name=${enc(a)}")
      urls.add(lib + "track_name=${enc(t)}&artist_name=${enc(first)}")
      urls.add(lib + "q=${enc("$t $first")}")
      for (u in urls) try {
        val found = parse(fetch(u), durMs)
        if (found.isNotEmpty()) { cache[key] = found; status = "Found ${found.size} lines from ${URL(u).host}"; return@thread }
        status = "No lyrics for $t"
      } catch (e: Exception) { status = "Failed: ${e.message}" }
    }
    return emptyList()
  }

  private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

  private fun fetch(u: String): String {
    val c = URL(u).openConnection() as HttpURLConnection
    c.setRequestProperty("User-Agent", "DotBeat/12")
    c.connectTimeout = 8000; c.readTimeout = 8000
    return c.inputStream.bufferedReader().readText().trim()
  }

  // Accepts LRCLIB JSON, other JSON with lrc/lyrics fields, or plain LRC text
  private fun parse(body: String, durMs: Long): List<Pair<Long, String>> {
    val items = when {
      body.startsWith("{") -> JSONObject(body).let { listOf(it.optJSONObject("data") ?: it) }
      body.startsWith("[{") -> JSONArray(body).let { a -> (0 until a.length()).map { a.getJSONObject(it) } }
      else -> return lrc(body)
    }.sortedBy { if (durMs > 0 && it.has("duration")) Math.abs(it.optDouble("duration") * 1000 - durMs) else 0.0 }
    for (name in listOf("syncedLyrics", "lrc", "lyrics")) for (o in items) {
      if (!o.isNull(name)) lrc(o.optString(name)).let { if (it.isNotEmpty()) return it }
    }
    // Untimed lyrics: spread the lines evenly over the song
    val plain = items.firstOrNull { !it.isNull("plainLyrics") }?.optString("plainLyrics")?.lines()?.filter { it.isNotBlank() }
    if (plain == null || durMs <= 0) return emptyList()
    return plain.mapIndexed { i, s -> durMs * i / plain.size to s.trim() }
  }

  private fun lrc(s: String) = s.lines().mapNotNull { l ->
    tag.find(l)?.let { m -> (m.groupValues[1].toLong() * 60000 + (m.groupValues[2].toDouble() * 1000).toLong()) to m.groupValues[3].trim() }
  }
}
