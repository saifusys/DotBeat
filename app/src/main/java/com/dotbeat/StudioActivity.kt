package com.dotbeat
import android.app.*
import android.appwidget.AppWidgetManager
import android.content.*
import android.graphics.Color
import android.os.Bundle
import android.view.*
import android.widget.*

class StudioActivity : Activity() {
  private lateinit var box: LinearLayout
  private var name = ""
  private var layers = mutableListOf<Layer>()
  private var sel = 0
  private var preview: ImageView? = null

  override fun onCreate(b: Bundle?) { super.onCreate(b); gallery() }
  @Deprecated("Deprecated in Java")
  override fun onBackPressed() { if (name.isEmpty()) finish() else gallery() }

  private fun page(title: String) {
    box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(40, 100, 40, 100) }
    setContentView(ScrollView(this).apply { setBackgroundColor(Color.BLACK); addView(box) })
    box.addView(TextView(this).apply { text = title; textSize = 36f; setTextColor(Color.WHITE); typeface = android.graphics.Typeface.SERIF })
  }

  private fun button(t: String, run: () -> Unit) {
    box.addView(Button(this).apply {
      text = t; isAllCaps = false; setTextColor(Color.WHITE)
      background = android.graphics.drawable.GradientDrawable().apply { setColor(Color.rgb(30, 30, 30)); cornerRadius = 48f }
      setOnClickListener { it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        it.scaleX = .94f; it.scaleY = .94f; it.animate().scaleX(1f).scaleY(1f).setDuration(180).start(); run() }
    }, LinearLayout.LayoutParams(-1, -2).apply { setMargins(0, 8, 0, 8) })
  }

  private fun gallery() {
    name = ""
    page("Widgets")
    box.addView(Nav.bar(this, 2))
    Widgets.names.forEachIndexed { i, n ->
      box.addView(ImageView(this).apply { adjustViewBounds = true; setImageBitmap(Widgets.render(this@StudioActivity, Widgets.load(this@StudioActivity, n), Widgets.isWide(n))) },
        LinearLayout.LayoutParams(if (Widgets.isWide(n)) -1 else 500, -2).apply { gravity = Gravity.CENTER_HORIZONTAL; topMargin = 32 })
      button("Add $n to home screen") {
        val m = getSystemService(AppWidgetManager::class.java)
        if (m.isRequestPinAppWidgetSupported) m.requestPinAppWidget(ComponentName(this, Widgets.classes[i]), null, null)
        else Toast.makeText(this, "Long-press your home screen, then Widgets", Toast.LENGTH_LONG).show()
      }
      if (n.startsWith("Custom")) button("Edit $n in Studio") { name = n; layers = Widgets.load(this, n); sel = layers.lastIndex; studio() }
    }
  }

  private fun save() {
    Shared.prefs(this).edit().putString("wd_$name", layers.joinToString("~") { it.save() }).apply()
    preview?.setImageBitmap(Widgets.render(this, layers, Widgets.isWide(name), sel))
    Widgets.refresh(this, true)
  }

  private fun studio() {
    page("Studio: $name")
    val view = ImageView(this).apply { adjustViewBounds = true }
    preview = view
    view.setOnTouchListener { v, e ->
      v.parent.requestDisallowInterceptTouchEvent(true)
      layers.getOrNull(sel)?.let { it.x = e.x * (if (Widgets.isWide(name)) 200 else 100) / v.width; it.y = e.y * 100 / v.height; save() }
      true
    }
    box.addView(view, LinearLayout.LayoutParams(-1, -2))
    val l = layers.getOrNull(sel)
    box.addView(TextView(this).apply { setTextColor(Color.GRAY); text = if (l == null) "Add a layer" else "Layer ${sel + 1} of ${layers.size}: ${l.t}. Drag on the preview to move it." })
    button("Add layer") {
      val kinds = arrayOf("text", "dot", "rect", "circle", "bar", "ring")
      AlertDialog.Builder(this).setItems(arrayOf("Text", "Dot-matrix text", "Box", "Circle", "Progress bar", "Dot ring")) { _, i ->
        val mid = if (Widgets.isWide(name)) 100f else 50f
        layers.add(Layer(kinds[i], mid, 50f, if (i == 3 || i == 5) 25f else 18f, 60f, if (i == 2) 40f else 6f, if (i == 2 || i == 3) 2 else 0, 100, 0, if (i < 2) "TEXT" else if (i > 3) "battery" else ""))
        sel = layers.lastIndex; save(); studio()
      }.show()
    }
    if (l != null) {
      button("Next layer") { sel = (sel + 1) % layers.size; save(); studio() }
      if (l.t == "text" || l.t == "dot") {
        val edit = EditText(this).apply { setText(l.v); setTextColor(Color.WHITE) }
        box.addView(edit)
        button("Apply text") { l.v = edit.text.toString().replace("|", "").replace("~", ""); save() }
        button("Insert live data") { AlertDialog.Builder(this).setItems(Widgets.variables.toTypedArray()) { _, i -> l.v += Widgets.variables[i]; save(); studio() }.show() }
      }
      if (l.t == "bar" || l.t == "ring") button("Follows: ${l.v}") { l.v = if (l.v == "song") "battery" else "song"; save(); studio() }
      slider("Size", l.s, 100) { l.s = it }
      slider("Width", l.w, 200) { l.w = it }
      slider("Height or thickness", l.h, 100) { l.h = it }
      slider("Opacity", l.a.toFloat(), 100) { l.a = it.toInt() }
      button("Color: ${Widgets.colors[l.c % 8]}") { l.c = (l.c + 1) % 8; save(); studio() }
      if (l.t == "text") button("Font: ${listOf("Sans", "Mono", "Serif", "Bold", "My imported font")[l.f % 5]}") { l.f = (l.f + 1) % 5; save(); studio() }
      button("Duplicate") { layers.add(l.copy(x = l.x + 6, y = l.y + 6)); sel = layers.lastIndex; save(); studio() }
      button("Bring to front") { layers.removeAt(sel); layers.add(l); sel = layers.lastIndex; save(); studio() }
      button("Delete layer") { layers.removeAt(sel); sel = layers.lastIndex; save(); studio() }
    }
    val clip = getSystemService(ClipboardManager::class.java)
    button("Copy design to share") { clip.setPrimaryClip(ClipData.newPlainText("widget", layers.joinToString("~") { it.save() })) }
    button("Paste a design") {
      val s = clip.primaryClip?.getItemAt(0)?.text?.toString() ?: ""
      if (s.split("~").all { it.split("|").size == 10 }) { Shared.prefs(this).edit().putString("wd_$name", s).apply(); layers = Widgets.load(this, name); sel = layers.lastIndex; save(); studio() }
    }
    button("Reset") { Shared.prefs(this).edit().remove("wd_$name").apply(); layers = Widgets.load(this, name); sel = layers.lastIndex; save(); studio() }
    preview?.setImageBitmap(Widgets.render(this, layers, Widgets.isWide(name), sel))
  }

  private fun slider(label: String, value: Float, max: Int, set: (Float) -> Unit) {
    box.addView(TextView(this).apply { text = label; setTextColor(Color.WHITE) })
    box.addView(SeekBar(this).apply {
      this.max = max; progress = value.toInt()
      setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
        override fun onProgressChanged(s: SeekBar?, v: Int, user: Boolean) { if (user) { set(v.toFloat()); save() } }
        override fun onStartTrackingTouch(s: SeekBar?) {}
        override fun onStopTrackingTouch(s: SeekBar?) {}
      })
    })
  }
}
