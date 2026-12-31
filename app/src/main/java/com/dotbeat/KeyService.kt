package com.dotbeat
import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.os.*
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast

// Only the learned key (Essential Key is usually scan code 250) is handled; nothing else is read
class KeyService : AccessibilityService() {
  companion object {
    val actions = listOf("Nothing", "Glyph camera", "Take photo", "Clock", "Lyrics", "Visualizer",
      "Glyph on/off", "Focus timer", "Flashlight", "Screenshot", "Play / pause", "Next song", "Open app", "Ask AI")
  }
  private val h = Handler(Looper.getMainLooper())
  private var taps = 0
  private var held = false
  private var torch = false
  private val long = Runnable { held = true; taps = 0; run(3) }
  private val fire = Runnable { val n = taps; taps = 0; run(n.coerceAtMost(3) - 1) }

  override fun onAccessibilityEvent(e: AccessibilityEvent?) {}
  override fun onInterrupt() {}

  override fun onKeyEvent(e: KeyEvent): Boolean {
    val p = Shared.prefs(this)
    if (Shared.learn && e.action == KeyEvent.ACTION_DOWN) {
      p.edit().putInt("key", e.scanCode).apply(); Shared.learn = false
      Toast.makeText(this, "Key saved: ${e.scanCode}", Toast.LENGTH_SHORT).show()
      return true
    }
    if (e.scanCode != p.getInt("key", 250)) return false
    if (e.action == KeyEvent.ACTION_DOWN) {
      if (e.repeatCount == 0) { held = false; h.removeCallbacks(fire); h.postDelayed(long, 500) }
    } else {
      h.removeCallbacks(long)
      if (!held) { taps++; h.postDelayed(fire, 320) }
    }
    return true
  }

  private fun run(g: Int) {
    val p = Shared.prefs(this)
    fun mode(m: Int) = p.edit().putInt("mode", m).putBoolean("off", false).apply()
    fun media(code: Int) = getSystemService(AudioManager::class.java).run {
      dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code)); dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
    }
    try {
      when (actions.getOrElse(p.getInt("g$g", 0)) { "Nothing" }) {
        "Glyph camera" -> Shared.shoot?.invoke() ?: CameraActivity.stealth(this)
        "Take photo" -> Shared.shoot?.invoke() ?: CameraActivity.stealth(this)
        "Clock" -> mode(3)
        "Lyrics" -> mode(0)
        "Visualizer" -> mode(2)
        "Glyph on/off" -> p.edit().putBoolean("off", !p.getBoolean("off", false)).apply()
        "Focus timer" -> { mode(13); Shared.focusEnd = if (Shared.focusEnd > 0) 0L else SystemClock.elapsedRealtime() + p.getInt("focus", 25) * 60000L }
        "Flashlight" -> getSystemService(CameraManager::class.java).let { c ->
          val id = c.cameraIdList.first { c.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
          torch = !torch; c.setTorchMode(id, torch)
        }
        "Ask AI" -> startActivity(Intent(this, AssistantActivity::class.java).putExtra("listen", true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        "Screenshot" -> performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT)
        "Play / pause" -> media(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
        "Next song" -> media(KeyEvent.KEYCODE_MEDIA_NEXT)
        "Open app" -> packageManager.getLaunchIntentForPackage(p.getString("app$g", "")!!)?.let { startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
      }
    } catch (e: Exception) { Toast.makeText(this, "Action failed", Toast.LENGTH_SHORT).show() }
  }
}
