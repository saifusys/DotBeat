package com.dotbeat
import android.app.*
import android.content.*
import android.graphics.*
import android.media.*
import android.os.*
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.view.*
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

// Pulsing dot logo
class Orb(c: Context) : View(c) {
  var busy = false
  private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
  override fun onDraw(cv: Canvas) {
    val t = SystemClock.uptimeMillis() / if (busy) 120.0 else 500.0
    val s = height / 13f
    for (y in -6..6) for (x in -6..6) {
      val d = Math.hypot(x.toDouble(), y.toDouble())
      if (d > 6.3) continue
      val wave = (Math.sin(t - d) + 1) / 2
      paint.color = if (x == 0 && y == 0) Color.rgb(215, 25, 33) else Color.argb((40 + 215 * wave).toInt(), 255, 255, 255)
      cv.drawCircle(width / 2f + x * s, height / 2f + y * s, s * (.18f + .2f * wave.toFloat()), paint)
    }
    postInvalidateDelayed(33)
  }
}

class AssistantActivity : Activity() {
  private lateinit var chat: LinearLayout
  private lateinit var scroll: ScrollView
  private lateinit var orb: Orb
  private var tts: TextToSpeech? = null
  private var track: AudioTrack? = null
  private var history = ""
  private val p by lazy { Shared.prefs(this) }

  override fun onCreate(b: Bundle?) {
    super.onCreate(b)
    val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.BLACK); setPadding(32, 90, 32, 32); fitsSystemWindows = true }
    orb = Orb(this)
    root.addView(orb, LinearLayout.LayoutParams(-1, 300))
    root.addView(TextView(this).apply { text = "Dot AI"; textSize = 30f; gravity = Gravity.CENTER; setTextColor(Color.WHITE); typeface = Typeface.SERIF })
    chat = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    scroll = ScrollView(this).apply { addView(chat) }
    root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
    val input = EditText(this).apply { hint = "Message Dot AI"; setTextColor(Color.WHITE); setHintTextColor(Color.GRAY) }
    root.addView(input)
    val bar = LinearLayout(this)
    listOf("Mic" to { listen() }, "Send" to { val q = input.text.toString().trim(); if (q.isNotEmpty()) { input.setText(""); handle(q) } },
      "Settings" to { settings() }, "Tools" to { startActivity(Intent(this, MainActivity::class.java).putExtra("tools", true)) })
      .forEach { (name, run) -> bar.addView(Button(this).apply { text = name; isAllCaps = false; setOnClickListener { it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); run() } }, LinearLayout.LayoutParams(0, -2, 1f)) }
    root.addView(bar)
    root.addView(Nav.bar(this, 1))
    setContentView(root)
    tts = TextToSpeech(this) {}
    bubble("Ask the time, weather, battery, your last message, or say \"open WhatsApp\".", false)
    if (b == null && (intent.action == Intent.ACTION_ASSIST || intent.getBooleanExtra("listen", false))) listen()
  }

  override fun onNewIntent(i: Intent) { super.onNewIntent(i); if (i.action == Intent.ACTION_ASSIST || i.getBooleanExtra("listen", false)) listen() }

  private fun listen() {
    try { startActivityForResult(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM), 1) }
    catch (e: Exception) { bubble("Voice typing is not available.", false) }
  }

  override fun onActivityResult(request: Int, result: Int, data: Intent?) {
    data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let { handle(it) }
  }

  private fun bubble(t: String, mine: Boolean) {
    val view = TextView(this).apply {
      text = t; textSize = 16f; setTextColor(Color.WHITE); setPadding(36, 24, 36, 24)
      background = android.graphics.drawable.GradientDrawable().apply { setColor(if (mine) Color.rgb(90, 20, 26) else Color.rgb(30, 30, 30)); cornerRadius = 44f }
    }
    chat.addView(view, LinearLayout.LayoutParams(-2, -2).apply { gravity = if (mine) Gravity.END else Gravity.START; setMargins(0, 10, 0, 10) })
    view.alpha = 0f; view.translationY = 40f; view.animate().alpha(1f).translationY(0f).start()
    scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
  }

  // Phone questions are answered here and never sent to the AI
  private fun local(q: String): String? {
    val s = q.lowercase().trim().trimEnd('.', '?')
    if (s.startsWith("open ")) {
      val want = s.removePrefix("open ").replace(" ", "")
      val apps = packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
      val app = apps.firstOrNull { it.loadLabel(packageManager).toString().lowercase().replace(" ", "") == want }
        ?: apps.firstOrNull { want in it.loadLabel(packageManager).toString().lowercase().replace(" ", "") }
      val i = app?.let { packageManager.getLaunchIntentForPackage(it.activityInfo.packageName) } ?: return "I could not find that app."
      startActivity(i); return "Opening " + app!!.loadLabel(packageManager)
    }
    if ("message" in s || "text from" in s) {
      if (getSystemService(KeyguardManager::class.java).isKeyguardLocked) return "Unlock your phone to hear messages."
      val entry = Shared.messages.entries.lastOrNull { it.key.lowercase() in s } ?: Shared.messages.entries.lastOrNull()
      return entry?.let { "On ${it.key}, ${it.value}" } ?: "No new message since DotBeat started."
    }
    if (Regex("(what('s| is)? the time|what time)").containsMatchIn(s)) return "It is " + java.text.SimpleDateFormat("h:mm a", java.util.Locale.ENGLISH).format(java.util.Date())
    if ("weather" in s || "temperature" in s) {
      val d = Weather.data(p) ?: return "Set your place in the Weather tile first."
      return "${Math.round(d.getJSONObject("current").getDouble("temperature_2m"))} degrees, ${Weather.look(d)} in ${d.optString("name")}"
    }
    if ("battery" in s) return "Battery is at ${getSystemService(BatteryManager::class.java).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)} percent."
    return null
  }

  private fun handle(q: String) {
    bubble(q, true)
    val quick = local(q)
    if (quick != null) return reply(quick)
    orb.busy = true
    AI.ask(p, "You are Dot AI, a short and friendly phone assistant. Answer in under 30 words, plain text.", history + "User: " + q) { answer, error ->
      if (isDestroyed) return@ask
      orb.busy = false
      if (answer == null) bubble("$error. Check Settings.", false)
      else { history = (history + "User: $q\nAssistant: $answer\n").takeLast(1500); reply(answer) }
    }
  }

  private fun reply(text: String) {
    bubble(text, false)
    p.edit().putString("custom", text).putInt("mode", 12).putBoolean("off", false).apply()
    if (!p.getBoolean("speak", true)) return
    val key = p.getString("gkey", "")!!
    if (key.isEmpty()) { tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "a"); return }
    thread {
      try {
        val model = p.getString("gmodel", "")!!.ifEmpty { "gemini-3.8-flash-tts" }
        val c = URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent").openConnection() as HttpURLConnection
        c.requestMethod = "POST"; c.doOutput = true; c.connectTimeout = 10000; c.readTimeout = 30000
        c.setRequestProperty("Content-Type", "application/json"); c.setRequestProperty("x-goog-api-key", key)
        val voice = JSONObject().put("prebuiltVoiceConfig", JSONObject().put("voiceName", p.getString("gvoice", "")!!.ifEmpty { "Kore" }))
        val body = JSONObject()
          .put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", text)))))
          .put("generationConfig", JSONObject().put("responseModalities", JSONArray().put("AUDIO")).put("speechConfig", JSONObject().put("voiceConfig", voice)))
        c.outputStream.use { it.write(body.toString().toByteArray()) }
        val data = JSONObject(c.inputStream.bufferedReader().readText()).getJSONArray("candidates").getJSONObject(0)
          .getJSONObject("content").getJSONArray("parts").getJSONObject(0).getJSONObject("inlineData").getString("data")
        var pcm = android.util.Base64.decode(data, 0)
        if (pcm.size > 44 && String(pcm, 0, 4) == "RIFF") pcm = pcm.copyOfRange(44, pcm.size)
        track?.release()
        track = AudioTrack.Builder().setAudioFormat(AudioFormat.Builder().setSampleRate(24000).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
          .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(pcm.size).build().apply { write(pcm, 0, pcm.size); play() }
      } catch (e: Exception) { runOnUiThread { tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "a") } }
    }
  }

  private fun settings() {
    val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(48, 24, 48, 24) }
    val fields = listOf("aiurl" to "Chat API address, ending in /v1", "aimodel" to "Chat model", "aikey" to "Chat API key", "gkey" to "Gemini key for voice (optional)",
      "gvoice" to "Gemini voice (Kore, Puck)", "gmodel" to "Gemini voice model").map { (key, label) ->
      key to EditText(this).apply { hint = label; setText(p.getString(key, "")); if (key.endsWith("key")) inputType = 129; box.addView(this) }
    }
    val speak = Switch(this).apply { text = "Speak answers"; isChecked = p.getBoolean("speak", true); box.addView(this) }
    AlertDialog.Builder(this).setTitle("Dot AI settings").setView(ScrollView(this).apply { addView(box) })
      .setNeutralButton("Set as assistant") { _, _ -> startActivity(Intent(android.provider.Settings.ACTION_VOICE_INPUT_SETTINGS)) }
      .setPositiveButton("Save") { _, _ ->
        val e = p.edit().putBoolean("speak", speak.isChecked)
        fields.forEach { (key, field) -> e.putString(key, field.text.toString().trim()) }
        e.apply()
      }.show()
  }

  override fun onDestroy() { tts?.shutdown(); track?.release(); super.onDestroy() }
}
