@file:Suppress("DEPRECATION")
package com.dotbeat
import android.content.Context
import android.graphics.*
import android.media.MediaMetadataRetriever
import android.net.Uri
import java.io.File

// Turns a picture, GIF or video into 25x25 grey frames, 10 per second, up to 15 seconds
object Media {
  fun convert(c: Context, uri: Uri) {
    val out = java.io.ByteArrayOutputStream()
    val small = Bitmap.createBitmap(25, 25, Bitmap.Config.ARGB_8888)
    val cv = Canvas(small)
    fun add(b: Bitmap) {
      val s = minOf(b.width, b.height)
      val src = Rect((b.width - s) / 2, (b.height - s) / 2, (b.width + s) / 2, (b.height + s) / 2)
      cv.drawColor(Color.BLACK)
      cv.drawBitmap(b, src, Rect(0, 0, 25, 25), Paint(Paint.FILTER_BITMAP_FLAG))
      val px = IntArray(625)
      small.getPixels(px, 0, 25, 0, 0, 25, 25)
      for (v in px) out.write((Color.red(v) * 30 + Color.green(v) * 59 + Color.blue(v) * 11) / 100)
    }
    val type = c.contentResolver.getType(uri) ?: ""
    if (type.startsWith("video")) {
      val r = MediaMetadataRetriever()
      r.setDataSource(c, uri)
      val ms = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong().coerceAtMost(15000)
      for (t in 0 until ms step 100) r.getScaledFrameAtTime(t * 1000, MediaMetadataRetriever.OPTION_CLOSEST, 160, 160)?.let { add(it) }
      r.release()
    } else {
      val bytes = c.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
      val gif = if (type == "image/gif") Movie.decodeByteArray(bytes, 0, bytes.size) else null
      if (gif != null && gif.duration() > 0) {
        val frame = Bitmap.createBitmap(gif.width(), gif.height(), Bitmap.Config.ARGB_8888)
        val fc = Canvas(frame)
        for (t in 0 until gif.duration().coerceAtMost(15000) step 100) { gif.setTime(t); gif.draw(fc, 0f, 0f); add(frame) }
      } else add(ImageDecoder.decodeBitmap(ImageDecoder.createSource(java.nio.ByteBuffer.wrap(bytes))) { d, _, _ -> d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE })
    }
    require(out.size() > 0)
    File(c.filesDir, "media").writeBytes(out.toByteArray())
  }
}
