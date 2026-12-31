@file:Suppress("DEPRECATION", "MissingPermission")
package com.dotbeat
import android.app.Activity
import android.content.ContentValues
import android.graphics.*
import android.hardware.camera2.*
import android.media.ImageReader
import android.os.*
import android.provider.MediaStore
import android.view.*
import android.widget.*

class CameraActivity : Activity() {
  companion object {
    private var tries = 0
    // Black, dimmed screen: Android only allows the camera while an activity is visible
    fun stealth(c: android.content.Context) = c.startActivity(android.content.Intent(c, CameraActivity::class.java)
      .putExtra("stealth", true).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
  }
  private var hidden = false
  private var generation = 0

  // The camera can be taken away mid-setup (screen waking, another app). Try again instead of crashing.
  private fun retry(gen: Int) {
    if (gen != generation) return
    if (tries++ < 3) h.postDelayed({ if (gen == generation) recreate() }, 700)
    else { info.text = "Camera unavailable"; Shared.msg = "CAM BUSY"; Shared.msgUntil = SystemClock.elapsedRealtime() + 3000; if (hidden) finish() }
  }
  private val h = Handler(Looper.getMainLooper())
  private var device: CameraDevice? = null
  private var session: CameraCaptureSession? = null
  private var preview: ImageReader? = null
  private var photo: ImageReader? = null
  private var zoom = 1f
  private var minZoom = 1f
  private var maxZoom = 1f
  private var mirror = true
  private lateinit var info: TextView

  override fun onCreate(b: Bundle?) {
    super.onCreate(b)
    setShowWhenLocked(true); setTurnScreenOn(true)
    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    Shared.closeCam = { finish() }
    val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(48, 96, 48, 48); setBackgroundColor(Color.BLACK) }
    info = TextView(this).apply { setTextColor(Color.WHITE) }
    box.addView(info)
    box.addView(Preview(this), LinearLayout.LayoutParams(-1, 800))
    listOf<Pair<String, () -> Unit>>("CAPTURE" to { capture(false) }, "Timer: off / 3 / 5 / 10" to { nextTimer() }, "Wide" to { setZoom(minZoom) },
      "1x" to { setZoom(1f) }, "3x periscope" to { setZoom(3f) }, "Mirror on/off" to { mirror = !mirror })
      .forEach { (t, f) -> box.addView(Button(this).apply { text = t; isFocusable = false; setOnClickListener { f() } }) }
    setContentView(ScrollView(this).apply { setBackgroundColor(Color.BLACK); addView(box) })
    hidden = intent.getBooleanExtra("stealth", false)
    if (hidden) {
      setContentView(View(this).apply { setBackgroundColor(Color.BLACK); setOnClickListener { finish() } })
      window.attributes = window.attributes.apply { screenBrightness = 0.01f }
      window.insetsController?.hide(WindowInsets.Type.systemBars())
    }
  }

  override fun onResume() {
    super.onResume()
    val gen = ++generation
    Shared.shoot = { capture(hidden) }
    if (hidden) {
      zoom = Shared.prefs(this).getInt("camZoom", 1).toFloat()
      h.postDelayed({ finish() }, Shared.prefs(this).getInt("camStay", 45) * 1000L)
      val auto = Shared.prefs(this).getInt("camAuto", 0)
      if (auto > 0) h.postDelayed({ capture(true) }, auto * 1000L)
    }
    if (checkSelfPermission(android.Manifest.permission.CAMERA) != 0) { requestPermissions(arrayOf(android.Manifest.permission.CAMERA), 2); return }
    val manager = getSystemService(CameraManager::class.java)
    val chars = manager.getCameraCharacteristics("0")
    chars.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)?.let { minZoom = it.lower; maxZoom = it.upper }
    val best = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)!!.getOutputSizes(ImageFormat.JPEG).maxByOrNull { it.width * it.height }!!
    preview = ImageReader.newInstance(640, 480, ImageFormat.YUV_420_888, 3).apply {
      setOnImageAvailableListener({ r ->
        r.acquireLatestImage()?.use { img ->
          val p = img.planes[0]
          val n = Shared.n
          val side = img.height
          val left = (img.width - side) / 2
          val cell = side / n
          val raw = IntArray(n * n) { i ->
            val col = if (mirror) n - 1 - i % n else i % n
            val x0 = left + (i / n) * cell
            val y0 = (n - 1 - col) * cell
            var sum = 0; var count = 0
            for (y in y0 until y0 + cell step 3) for (x in x0 until x0 + cell step 3) {
              sum += p.buffer.get(y * p.rowStride + x * p.pixelStride).toInt() and 255; count++
            }
            sum / count
          }
          val sorted = raw.sortedArray()
          val lo = sorted[raw.size / 10]
          val range = (sorted[raw.size * 9 / 10] - lo).coerceAtLeast(30)
          Shared.cam = IntArray(n * n) { val v = ((raw[it] - lo).toFloat() / range).coerceIn(0f, 1f); (v * kotlin.math.sqrt(v) * 255).toInt() }
        }
      }, h)
    }
    photo = ImageReader.newInstance(best.width, best.height, ImageFormat.JPEG, 2).apply {
      setOnImageAvailableListener({ r -> r.acquireNextImage()?.use { img ->
        val bytes = ByteArray(img.planes[0].buffer.remaining()).also { img.planes[0].buffer.get(it) }
        save(bytes)
      } }, h)
    }
    try { manager.openCamera("0", object : CameraDevice.StateCallback() {
      override fun onOpened(c: CameraDevice) {
        if (gen != generation) { c.close(); return }
        device = c
        try { c.createCaptureSession(listOf(preview!!.surface, photo!!.surface), object : CameraCaptureSession.StateCallback() {
          override fun onConfigured(s: CameraCaptureSession) { if (gen != generation) return
            session = s; tries = 0; setZoom(zoom) }
          override fun onConfigureFailed(s: CameraCaptureSession) { retry(gen) }
        }, h) } catch (e: Exception) { retry(gen) }
      }
      override fun onDisconnected(c: CameraDevice) { c.close(); retry(gen) }
      override fun onError(c: CameraDevice, e: Int) { c.close(); info.text = "Camera error $e"; Shared.msg = "CAM ERR $e"; Shared.msgUntil = SystemClock.elapsedRealtime() + 3000 }
    }, h) } catch (e: Exception) { info.text = e.message; Shared.msg = "CAM ERR"; Shared.msgUntil = SystemClock.elapsedRealtime() + 3000 }
  }

  private fun setZoom(z: Float) {
    zoom = z.coerceIn(minZoom, maxZoom)
    info.text = "Zoom %.1fx (phone allows %.1f to %.0fx)\nVolume: zoom. Hold up: 3x. Hold down: wide.".format(zoom, minZoom, maxZoom)
    val d = device ?: return
    try {
    val q = d.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW)
    q.addTarget(preview!!.surface)
    q.set(CaptureRequest.CONTROL_ZOOM_RATIO, zoom)
    session?.setRepeatingRequest(q.build(), null, h)
    } catch (e: Exception) { retry(generation) }
  }

  private fun snap() {
    val d = device ?: return
    try {
    val q = d.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE)
    q.addTarget(photo!!.surface)
    q.set(CaptureRequest.CONTROL_ZOOM_RATIO, zoom)
    q.set(CaptureRequest.JPEG_ORIENTATION, 90)
    session?.capture(q.build(), null, h)
    } catch (e: Exception) { info.text = "Photo failed, try again" }
  }

  private fun seconds() = intArrayOf(0, 3, 5, 10)[Shared.prefs(this).getInt("timer", 0) % 4]

  // launched from the back of the phone: shoot at once unless the toggle is on
  private fun capture(fromBack: Boolean) {
    if (Shared.count > 0) return
    timer(if (fromBack && !Shared.prefs(this).getBoolean("backTimer", false)) 0 else seconds())
  }

  private fun nextTimer() {
    val p = Shared.prefs(this)
    p.edit().putInt("timer", (p.getInt("timer", 0) + 1) % 4).apply()
    Toast.makeText(this, if (seconds() == 0) "Timer off" else "Timer ${seconds()} s", Toast.LENGTH_SHORT).show()
  }

  private fun timer(s: Int) {
    Shared.count = s
    if (s == 0) snap() else h.postDelayed({ timer(s - 1) }, 1000)
  }

  private fun save(jpeg: ByteArray) {
    val v = ContentValues().apply {
      put(MediaStore.Images.Media.DISPLAY_NAME, "DotBeat_${System.currentTimeMillis()}.jpg")
      put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
      put(MediaStore.Images.Media.RELATIVE_PATH, "DCIM/DotBeat")
    }
    contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v)?.let { uri ->
      contentResolver.openOutputStream(uri)?.use { it.write(jpeg) }
      Toast.makeText(this, "Saved to Gallery", Toast.LENGTH_SHORT).show()
    }
  }

  private fun volume(k: Int) = k == KeyEvent.KEYCODE_VOLUME_UP || k == KeyEvent.KEYCODE_VOLUME_DOWN

  override fun onKeyDown(k: Int, e: KeyEvent): Boolean {
    if (!volume(k)) return super.onKeyDown(k, e)
    if (e.repeatCount == 0) e.startTracking()
    return true
  }

  override fun onKeyLongPress(k: Int, e: KeyEvent): Boolean {
    if (!volume(k)) return false
    setZoom(if (k == KeyEvent.KEYCODE_VOLUME_UP) 3f else minZoom)
    return true
  }

  override fun onKeyUp(k: Int, e: KeyEvent): Boolean {
    if (!volume(k)) return super.onKeyUp(k, e)
    if (e.isTracking && !e.isCanceled) setZoom(if (k == KeyEvent.KEYCODE_VOLUME_UP) zoom * 1.3f else zoom / 1.3f)
    return true
  }

  override fun onPause() {
    super.onPause()
    generation++
    h.removeCallbacksAndMessages(null)
    session = null; device?.close(); device = null; preview?.close(); photo?.close()
    Shared.cam = null; Shared.count = 0; Shared.shoot = null
  }
}
