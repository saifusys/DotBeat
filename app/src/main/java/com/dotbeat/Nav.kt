package com.dotbeat
import android.app.*
import android.content.Intent
import android.graphics.Color
import android.widget.*

// Bottom tabs. Long-press a tab to reorder, hide or open it first.
object Nav {
  val names = listOf("Glyph", "AI", "Widgets")
  private val screens = listOf(MainActivity::class.java, AssistantActivity::class.java, StudioActivity::class.java)

  fun go(a: Activity, i: Int) { if (i in screens.indices) a.startActivity(Intent(a, screens[i]).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)) }

  fun bar(a: Activity, here: Int): LinearLayout {
    val p = Shared.prefs(a)
    val order = p.getString("tabs", "0123")!!.map { it - '0' }.filter { it in names.indices }
    return LinearLayout(a).apply {
      setBackgroundColor(Color.BLACK)
      order.forEach { i ->
        addView(TextView(a).apply {
          text = (if (i == here) "\u25CF\n" else "\u25CB\n") + names[i]; gravity = android.view.Gravity.CENTER; setPadding(0, 20, 0, 20)
          setTextColor(if (i == here) Color.WHITE else Color.GRAY)
          setOnClickListener { if (i != here) go(a, i) }
          setOnLongClickListener {
            AlertDialog.Builder(a).setTitle(names[i]).setItems(arrayOf("Open this first", "Move left", "Hide", "Show all tabs")) { _, c ->
              val list = order.toMutableList(); val at = list.indexOf(i)
              when (c) {
                0 -> p.edit().putInt("startTab", i).apply()
                1 -> if (at > 0) { list.removeAt(at); list.add(at - 1, i) }
                2 -> if (i != 0) list.remove(i)
                else -> names.indices.forEach { if (it !in list) list.add(it) }
              }
              p.edit().putString("tabs", list.joinToString("")).apply(); a.recreate()
            }.show(); true
          }
        }, LinearLayout.LayoutParams(0, -2, 1f))
      }
    }
  }
}
