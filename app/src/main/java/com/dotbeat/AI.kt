package com.dotbeat
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

// Works with any OpenAI-compatible API chosen by the user
object AI {
  fun ask(p: SharedPreferences, system: String, user: String, done: (String?, String) -> Unit) {
    val main = Handler(Looper.getMainLooper())
    thread {
      try {
        val base = p.getString("aiurl", "")!!.trim().trimEnd('/')
        require(base.isNotEmpty()) { "Add your API address first" }
        val c = URL(if (base.endsWith("/chat/completions")) base else "$base/chat/completions").openConnection() as HttpURLConnection
        c.requestMethod = "POST"; c.doOutput = true
        c.connectTimeout = 10000; c.readTimeout = 90000
        c.setRequestProperty("Content-Type", "application/json")
        val key = p.getString("aikey", "")!!
        if (key.isNotEmpty()) c.setRequestProperty("Authorization", "Bearer $key")
        val body = JSONObject().put("model", p.getString("aimodel", "")).put("messages", JSONArray()
          .put(JSONObject().put("role", "system").put("content", system))
          .put(JSONObject().put("role", "user").put("content", user)))
        c.outputStream.use { it.write(body.toString().toByteArray()) }
        check(c.responseCode in 200..299) { "API error ${c.responseCode}" }
        val answer = JSONObject(c.inputStream.bufferedReader().readText()).getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content").trim()
        main.post { done(answer, "") }
      } catch (e: Exception) { main.post { done(null, e.message ?: "Failed") } }
    }
  }
}
