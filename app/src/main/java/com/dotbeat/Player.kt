package com.dotbeat
import android.app.*
import android.content.*
import android.media.*
import android.media.session.*
import android.os.*
import androidx.media3.common.MediaItem
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import org.json.JSONObject
import java.nio.ByteBuffer

data class Track(val id: String, val title: String, val artist: String, val secs: Int, val dl: Boolean) {
  fun json() = JSONObject().put("id", id).put("title", title).put("artist", artist).put("secs", secs).put("dl", dl)
  companion object { fun of(o: JSONObject) = Track(o.getString("id"), o.getString("title"), o.getString("artist"), o.optInt("secs"), o.optBoolean("dl")) }
}

// Mixes a little low-passed sound into the other ear, so headphones feel less split
class Crossfeed : BaseAudioProcessor() {
  private var l = 0f
  private var r = 0f
  override fun onConfigure(f: AudioProcessor.AudioFormat) =
    if (f.encoding == AudioFormat.ENCODING_PCM_16BIT && f.channelCount == 2) f else AudioProcessor.AudioFormat.NOT_SET
  override fun queueInput(input: ByteBuffer) {
    val out = replaceOutputBuffer(input.remaining())
    while (input.remaining() >= 4) {
      val a = input.short; val b = input.short
      l += .09f * (a - l); r += .09f * (b - r)
      if (Player.crossfeed) { out.putShort((a * .72f + r * .28f).toInt().toShort()); out.putShort((b * .72f + l * .28f).toInt().toShort()) }
      else { out.putShort(a); out.putShort(b) }
    }
    out.flip()
  }
}

object Player {
  var queue = listOf<Track>()
  var index = 0
  var crossfeed = false
  var sleepAt = 0L
  var session: MediaSession? = null
  private lateinit var app: Context
  private var a: ExoPlayer? = null
  private var b: ExoPlayer? = null
  private var fadeStart = 0L
  private val h = Handler(Looper.getMainLooper())
  val current get() = queue.getOrNull(index)
  val playing get() = a?.playWhenReady == true

  private fun make(): ExoPlayer {
    val factory = object : DefaultRenderersFactory(app) {
      override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioTrackPlaybackParams: Boolean): AudioSink =
        DefaultAudioSink.Builder(context).setAudioProcessors(arrayOf<AudioProcessor>(Crossfeed())).build()
    }
    return ExoPlayer.Builder(app, factory).build().apply { setHandleAudioBecomingNoisy(true) }
  }

  private fun url(t: Track): String {
    val f = file(app, t)
    return if (f.exists()) f.toURI().toString() else "https://api.audius.co/v1/tracks/${t.id}/stream?app_name=DotBeat"
  }

  fun file(c: Context, t: Track) = java.io.File(c.getExternalFilesDir("Music"), "${t.id}.mp3")

  private fun load(p: ExoPlayer, t: Track) { p.setMediaItem(MediaItem.fromUri(url(t))); p.prepare(); p.play() }

  fun start(c: Context, list: List<Track>, i: Int) {
    app = c.applicationContext
    crossfeed = Shared.prefs(app).getBoolean("feed", false)
    if (a == null) { a = make(); b = make() }
    if (session == null) session = MediaSession(app, "DotBeat").apply {
      setCallback(object : MediaSession.Callback() {
        override fun onPlay() { toggle(true) }
        override fun onPause() { toggle(false) }
        override fun onSkipToNext() { skip(1) }
        override fun onSkipToPrevious() { skip(-1) }
        override fun onSeekTo(pos: Long) { a?.seekTo(pos) }
      })
      isActive = true
    }
    app.getSystemService(AudioManager::class.java).requestAudioFocus(
      AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setOnAudioFocusChangeListener { if (it < 0) toggle(false) }.build())
    queue = list; index = i
    fadeStart = 0; b?.stop(); a?.volume = 1f
    load(a!!, queue[index])
    app.startForegroundService(Intent(app, MusicService::class.java))
    h.removeCallbacks(tick); h.post(tick)
  }

  fun toggle(play: Boolean = !playing) { a?.playWhenReady = play; if (fadeStart > 0) b?.playWhenReady = play }

  fun skip(d: Int) {
    if (queue.isEmpty()) return
    index = if (Shared.prefs(app).getBoolean("shuffle", false) && d > 0) queue.indices.random() else (index + d + queue.size) % queue.size
    fadeStart = 0; b?.stop(); a?.volume = 1f
    load(a!!, queue[index])
    MusicService.instance?.show()
  }

  private var last = ""
  private val tick = object : Runnable {
    override fun run() {
      val p = a ?: return
      val prefs = Shared.prefs(app)
      val fade = prefs.getInt("fade", 0) * 1000L
      val one = prefs.getBoolean("repeat", false)
      val left = if (p.duration > 0) p.duration - p.currentPosition else Long.MAX_VALUE
      val now = SystemClock.elapsedRealtime()
      if (sleepAt in 1..now) { sleepAt = 0; toggle(false) }
      if (fadeStart == 0L && fade > 0 && !one && queue.size > 1 && p.playWhenReady && left < fade) {
        fadeStart = now; b?.volume = 0f; load(b!!, queue[(index + 1) % queue.size])
      }
      if (fadeStart > 0) {
        val x = ((now - fadeStart) / fade.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
        p.volume = kotlin.math.cos(x * 1.5708f); b?.volume = kotlin.math.sin(x * 1.5708f)
        if (x >= 1f) { p.stop(); a = b; b = p; index = (index + 1) % queue.size; fadeStart = 0; MusicService.instance?.show() }
      } else if (p.playbackState == androidx.media3.common.Player.STATE_ENDED) { if (one) { p.seekTo(0); p.play() } else skip(1) }
      publish()
      h.postDelayed(this, 200)
    }
  }

  private fun publish() {
    val t = current ?: return
    val p = a ?: return
    val key = "${t.id}${p.playWhenReady}${p.duration}${p.currentPosition / 5000}"
    if (key == last) return
    last = key
    session?.setMetadata(MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, t.title)
      .putString(MediaMetadata.METADATA_KEY_ARTIST, t.artist).putLong(MediaMetadata.METADATA_KEY_DURATION, t.secs * 1000L).build())
    session?.setPlaybackState(PlaybackState.Builder()
      .setActions(PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS or PlaybackState.ACTION_SEEK_TO)
      .setState(if (p.playWhenReady) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED, p.currentPosition, 1f).build())
  }
}

class MusicService : Service() {
  companion object { var instance: MusicService? = null }
  override fun onBind(i: Intent?): IBinder? = null
  override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int { instance = this; show(); return START_NOT_STICKY }
  fun show() {
    getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel("music", "Music", NotificationManager.IMPORTANCE_LOW))
    val t = Player.current
    startForeground(2, Notification.Builder(this, "music").setSmallIcon(R.drawable.toy).setContentTitle(t?.title).setContentText(t?.artist)
      .setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, MusicActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
      .setStyle(Notification.MediaStyle().setMediaSession(Player.session?.sessionToken)).build())
  }
  override fun onDestroy() { instance = null }
}
