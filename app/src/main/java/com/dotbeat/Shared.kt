package com.dotbeat
import android.app.Service
import android.content.*
import android.os.*
import android.provider.Settings
import com.nothing.ketchum.GlyphToy

object Shared {
  var toy = false
  var title = ""
  var artist = ""
  var line = ""
  val messages = LinkedHashMap<String, String>()
  var progress = 0f
  var status = "Waiting for notification access"
  var toyMode = 0
  var learn = false
  var ask = 0
  var focusEnd = 0L
  var msg = ""
  var msgUntil = 0L
  var closeCam: (() -> Unit)? = null
  var frame = IntArray(625)
  var n = 25
  @Volatile var cam: IntArray? = null
  @Volatile var count = 0
  var shoot: (() -> Unit)? = null
  val modes = arrayOf("Auto (lyrics)", "Song + artist", "Equalizer", "Clock", "My toy", "Ambient", "Weather", "Battery", "Dice", "Eyes", "Breathing", "Camera icon", "My text", "Focus timer", "Sand", "My media", "Add-on", "Spirit level", "Magic ball", "Life", "Tilt pong")
  fun prefs(c: Context): SharedPreferences = c.getSharedPreferences("s", 0)
  fun nextMode(c: Context) { val p = prefs(c); p.edit().putInt("mode", (p.getInt("mode", 0) + 1) % modes.size).apply() }
}

open class ToyService(private val mode: Int) : Service() {
  private val messenger = Messenger(object : Handler(Looper.getMainLooper()) {
    override fun handleMessage(m: Message) {
      if (m.what == GlyphToy.MSG_GLYPH_TOY && m.data.getString(GlyphToy.MSG_GLYPH_TOY_DATA) == GlyphToy.EVENT_CHANGE) longPress()
    }
  })
  private fun longPress() {
    val p = Shared.prefs(this)
    fun next(key: String, size: Int) = p.edit().putInt(key, (p.getInt(key, 0) + 1) % size).apply()
    when (mode) {
      16 -> next("addon", 1000)
      18 -> Shared.ask++
      11 -> Shared.shoot?.invoke() ?: openCamera()
      0 -> Shared.toyMode = if (Shared.toyMode == 0) 1 else 0
      2 -> next("eq", 11)
      5 -> next("ambient", 2)
      13 -> Shared.focusEnd = if (Shared.focusEnd > 0) 0L else SystemClock.elapsedRealtime() + p.getInt("focus", 25) * 60000L
    }
  }
  private fun openCamera() = CameraActivity.stealth(this)
  override fun onBind(i: Intent?): IBinder { Shared.toy = true; Shared.toyMode = mode; return messenger.binder }
  override fun onUnbind(i: Intent?): Boolean {
    if (Shared.toyMode == mode) Shared.toy = false
    return false
  }
}
class TextToy : ToyService(12)
class FocusToy : ToyService(13)
class SandToy : ToyService(14)
class MediaToy : ToyService(15)
class AddonToy : ToyService(16)
class LevelToy : ToyService(17)
class BallToy : ToyService(18)
class LifeToy : ToyService(19)
class PongToy : ToyService(20)
class MusicToy : ToyService(0)
class VisualizerToy : ToyService(2)
class CameraToy : ToyService(11)
class ClockToy : ToyService(3)
class MyArtToy : ToyService(4)
class AmbientToy : ToyService(5)
class WeatherToy : ToyService(6)
class BatteryToy : ToyService(7)
class DiceToy : ToyService(8)
class EyesToy : ToyService(9)
class BreathingToy : ToyService(10)
