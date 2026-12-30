package com.dotbeat
import org.json.JSONArray
import org.json.JSONObject
import java.net.*
import kotlin.concurrent.thread

object Lyrics {
  private val cache = java.util.concurrent.ConcurrentHashMap<String, List<Pair<Long, String>>>()
  private val tag = Regex("\\[(\\d+):(\\d+(?:\\.\\d+)?)](.*)")
  @Volatile var status = "No search yet"

  @Volatile var has = false

  fun get(title: String, artist: String, durMs: Long, p: android.content.SharedPreferences): List<Pair<Long, String>> {
    val order = listOf("custom,lrclib,netease,kugou", "custom,netease,lrclib,kugou", "custom,kugou,lrclib,netease")[p.getInt("order", 0)]
      .split(",").filter { p.getBoolean("p_$it", it == "lrclib" || it == "custom") }
    val api = p.getString("api", "")!!.trim()
    val meta = p.getString("mre", "")!!; val filter = p.getString("lre", "")!!
    val key = "$title|$artist|$durMs|$order|$api|$meta|$filter"
    cache[key]?.let { has = it.isNotEmpty(); return it }
    cache[key] = emptyList(); has = false
    thread {
      var t = title.replace(Regex("\\(.*?\\)|\\[.*?]| - .*(Remaster|Version|Edit|From).*", RegexOption.IGNORE_CASE), "")
      if (meta.isNotEmpty()) runCatching { t = t.replace(Regex(meta), "") }
      t = t.trim()
      val a = artist.removeSuffix(" - Topic").split(",", "&", ";", " feat")[0].trim()
      for (src in order) try {
        var found = when (src) {
          "custom" -> if (api.isEmpty()) emptyList() else {
            val u = if (api.startsWith("http")) api else "https://$api"
            parse(fetch(if (u.contains("{title}")) u.replace("{title}", enc(t)).replace("{artist}", enc(a))
              else u.trimEnd('/') + "/api/search?track_name=${enc(t)}&artist_name=${enc(a)}"), durMs)
          }
          "lrclib" -> parse(fetch("https://lrclib.net/api/search?track_name=${enc(t)}&artist_name=${enc(a)}"), durMs)
            .ifEmpty { parse(fetch("https://lrclib.net/api/search?q=${enc("$t $a")}"), durMs) }
          "netease" -> {
            val songs = JSONObject(fetch("https://music.163.com/api/search/get?type=1&limit=5&s=${enc("$t $a")}")).getJSONObject("result").getJSONArray("songs")
            val s = (0 until songs.length()).map { songs.getJSONObject(it) }.first { durMs <= 0 || Math.abs(it.optLong("duration") - durMs) < 5000 }
            lrc(JSONObject(fetch("https://music.163.com/api/song/lyric?lv=1&id=${s.getLong("id")}")).getJSONObject("lrc").getString("lyric"))
          }
          else -> {
            val c = JSONObject(fetch("https://lyrics.kugou.com/search?ver=1&man=yes&client=pc&keyword=${enc("$a - $t")}&duration=$durMs")).getJSONArray("candidates").getJSONObject(0)
            val body = JSONObject(fetch("https://lyrics.kugou.com/download?ver=1&client=pc&fmt=lrc&charset=utf8&id=${c.getString("id")}&accesskey=${c.getString("accesskey")}"))
            lrc(String(android.util.Base64.decode(body.getString("content"), 0)))
          }
        }
        // credit lines such as "Composer: name" are removed
        if (p.getBoolean("credits", true)) found = found.filterNot { Regex("^(作词|作曲|编曲|制作|Lyrics by|Composed by|Composer|Producer|Written by)\\s*[:：]?.*", RegexOption.IGNORE_CASE).matches(it.second) }
        if (filter.isNotEmpty()) runCatching { val r = Regex(filter); found = found.map { it.first to it.second.replace(r, "").trim() } }
        if (found.isNotEmpty()) { cache[key] = found; has = true; status = "Found ${found.size} lines from $src"; return@thread }
        status = "No lyrics from $src"
      } catch (e: Exception) { status = "$src failed: ${e.message}" }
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
