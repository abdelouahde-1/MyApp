package com.marquee.tv.player

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import com.marquee.tv.MarqueeApp
import com.marquee.tv.core.LibraryLogic
import com.marquee.tv.sources.LocalFiles
import com.marquee.tv.sources.Smb
import java.util.Locale

/** Full-screen player. Works with the TV remote: OK shows the controls, left/right seek, Back leaves. */
@OptIn(UnstableApi::class)
class PlayerActivity : ComponentActivity() {
    companion object {
        private const val EXTRA_FILE = "file"
        private const val EXTRA_START = "start"

        fun start(context: Context, fileId: String, startMs: Long?) {
            context.startActivity(Intent(context, PlayerActivity::class.java).putExtra(EXTRA_FILE, fileId).putExtra(EXTRA_START, startMs ?: -1L))
        }
    }

    private val repo get() = (application as MarqueeApp).repository
    private lateinit var player: ExoPlayer
    private lateinit var playerView: PlayerView
    private lateinit var nextCard: LinearLayout
    private lateinit var nextLabel: TextView
    private lateinit var errorView: TextView
    private var fileId = ""
    private var next: Pair<String, String>? = null
    private val handler = Handler(Looper.getMainLooper())
    private var countdown = -1
    private var nextDismissed = false

    private val saver = object : Runnable {
        override fun run() {
            saveProgress()
            maybeOfferNext()
            handler.postDelayed(this, 1000)
        }
    }
    private var lastSave = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        buildViews()
        // Platform decoders first; FFmpeg for sound the TV can't decode (DTS, TrueHD, …).
        val renderers = DefaultRenderersFactory(this)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
            .setEnableDecoderFallback(true)
        val extractors = DefaultExtractorsFactory()
            .setTsExtractorFlags(DefaultTsPayloadReaderFactory.FLAG_ENABLE_HDMV_DTS_AUDIO_STREAMS)
            .setConstantBitrateSeekingEnabled(true)
        player = ExoPlayer.Builder(this, renderers)
            .setMediaSourceFactory(DefaultMediaSourceFactory(Smb.RoutingDataSourceFactory(this), extractors))
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true)
            .setSeekBackIncrementMs(10_000)
            .setSeekForwardIncrementMs(10_000)
            .build()
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setPreferredAudioLanguage(Locale.getDefault().language)
            .setPreferredTextLanguage(Locale.getDefault().language)
            .setAudioOffloadPreferences(TrackSelectionParameters.AudioOffloadPreferences.DEFAULT)
            .build()
        playerView.player = player
        player.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED) onEnded()
            }
            override fun onPlayerError(error: PlaybackException) = showError(error)
        })
        load(intent.getStringExtra(EXTRA_FILE).orEmpty(), intent.getLongExtra(EXTRA_START, -1L).takeIf { it >= 0 })
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        saveProgress(force = true)
        load(intent.getStringExtra(EXTRA_FILE).orEmpty(), intent.getLongExtra(EXTRA_START, -1L).takeIf { it >= 0 })
    }

    private fun load(id: String, startMs: Long?) {
        val library = repo.library.value
        val file = library.files[id]
        if (file == null) {
            errorView.text = "This video is no longer in your library."
            errorView.visibility = View.VISIBLE
            return
        }
        fileId = id
        hideNext()
        nextDismissed = false
        errorView.visibility = View.GONE
        val ctx = LibraryLogic.playContext(id, library, repo.settings.value)
        next = ctx?.next

        val subtitles = file.subtitles.map { s ->
            MediaItem.SubtitleConfiguration.Builder(Uri.parse(s.uri))
                .setMimeType(
                    when (s.format) {
                        "vtt" -> MimeTypes.TEXT_VTT
                        "ass", "ssa" -> MimeTypes.TEXT_SSA
                        else -> MimeTypes.APPLICATION_SUBRIP
                    },
                )
                .setLabel(s.label)
                .setLanguage(LocalFiles.languageCode(s.label))
                .build()
        }
        val item = MediaItem.Builder()
            .setUri(Uri.parse(file.uri))
            .setMediaId(id)
            .setSubtitleConfigurations(subtitles)
            .setMediaMetadata(MediaMetadata.Builder().setTitle(ctx?.title).setSubtitle(ctx?.subtitle).build())
            .build()
        titleView.text = listOfNotNull(ctx?.title, ctx?.subtitle?.takeIf { it.isNotBlank() }).joinToString("  ·  ")

        val saved = repo.progress.value[id]
        val resumeAt = startMs ?: saved?.takeIf { !it.watched && it.position > 30_000 }?.position ?: 0L
        player.setMediaItem(item, resumeAt)
        player.prepare()
        player.playWhenReady = true
    }

    // ------------------------------------------------------------ progress

    private fun saveProgress(force: Boolean = false) {
        if (fileId.isEmpty() || !::player.isInitialized) return
        val now = System.currentTimeMillis()
        if (!force && (now - lastSave < 10_000 || !player.isPlaying)) return
        val duration = player.duration
        if (duration == C.TIME_UNSET || duration <= 0) return
        lastSave = now
        repo.saveProgress(fileId, player.currentPosition, duration)
    }

    // ------------------------------------------------------------ next episode

    private fun maybeOfferNext() {
        val n = next ?: return
        if (nextDismissed || countdown >= 0) return
        val d = player.duration
        if (d == C.TIME_UNSET || d <= 0) return
        val left = d - player.currentPosition
        // During the end credits.
        if (left in 1..minOf(35_000L, d / 25)) showNext(n, 10)
    }

    private var countdownToken = 0

    private fun showNext(n: Pair<String, String>, seconds: Int) {
        countdown = seconds
        val token = ++countdownToken
        nextCard.visibility = View.VISIBLE
        nextCard.requestFocus()
        tick(n, token)
    }

    private fun tick(n: Pair<String, String>, token: Int) {
        if (token != countdownToken || countdown < 0) return
        nextLabel.text = "Next in $countdown s\n${n.second}\n\nOK: play now   ·   Back: keep watching"
        if (countdown == 0) {
            playNext()
            return
        }
        handler.postDelayed({
            // The countdown pauses while the video is paused.
            if (player.isPlaying || player.playbackState == Player.STATE_ENDED) countdown--
            tick(n, token)
        }, 1000)
    }

    private fun hideNext() {
        countdown = -1
        countdownToken++
        nextCard.visibility = View.GONE
    }

    private fun playNext() {
        val n = next ?: return finish()
        hideNext()
        saveProgress(force = true)
        load(n.first, null)
    }

    private fun onEnded() {
        saveProgress(force = true)
        repo.saveProgress(fileId, player.duration, player.duration)
        val n = next
        if (n != null && !nextDismissed) {
            if (countdown < 0) showNext(n, 5)
        } else {
            finish()
        }
    }

    // ------------------------------------------------------------ errors

    private fun showError(error: PlaybackException) {
        val cause = generateSequence<Throwable>(error) { it.cause }.firstOrNull { it is Smb.PlaybackError }?.message
        errorView.text = cause ?: when (error.errorCode) {
            PlaybackException.ERROR_CODE_DECODER_INIT_FAILED, PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED, PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES ->
                "This TV can't decode this video's format (for example 10-bit H.264 or a very high resolution)."
            PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND, PlaybackException.ERROR_CODE_IO_NO_PERMISSION ->
                "The file can't be opened. Is the USB drive still plugged in?"
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED, PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
                "The network folder can't be reached. Is the NAS switched on?"
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED, PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED ->
                "This file's format isn't supported or the file is damaged."
            else -> "Playback failed: ${error.errorCodeName}"
        }
        errorView.text = errorView.text.toString() + "\n\nPress Back to return."
        errorView.visibility = View.VISIBLE
    }

    // ------------------------------------------------------------ remote control

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (nextCard.visibility == View.VISIBLE && event.action == KeyEvent.ACTION_DOWN) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                    playNext(); return true
                }
                KeyEvent.KEYCODE_BACK -> {
                    nextDismissed = true
                    hideNext()
                    if (player.playbackState == Player.STATE_ENDED) finish()
                    return true
                }
            }
        }
        if (event.action == KeyEvent.ACTION_DOWN && !playerView.isControllerFullyVisible) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_DPAD_LEFT -> { player.seekBack(); playerView.showController(); return true }
                KeyEvent.KEYCODE_DPAD_RIGHT -> { player.seekForward(); playerView.showController(); return true }
                KeyEvent.KEYCODE_MEDIA_NEXT -> if (next != null) { playNext(); return true }
            }
        }
        return playerView.dispatchKeyEvent(event) || super.dispatchKeyEvent(event)
    }

    override fun onPause() {
        super.onPause()
        saveProgress(force = true)
        handler.removeCallbacks(saver)
        player.pause()
    }

    override fun onResume() {
        super.onResume()
        handler.post(saver)
    }

    override fun onDestroy() {
        saveProgress(force = true)
        handler.removeCallbacksAndMessages(null)
        player.release()
        super.onDestroy()
    }

    // ------------------------------------------------------------ views

    private lateinit var titleView: TextView

    private fun buildViews() {
        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        playerView = PlayerView(this).apply {
            useController = true
            setShowSubtitleButton(true)
            setShowNextButton(false)
            setShowPreviousButton(false)
            controllerShowTimeoutMs = 4000
            setShowBuffering(PlayerView.SHOW_BUFFERING_ALWAYS)
            keepScreenOn = true
            subtitleView?.setStyle(
                CaptionStyleCompat(Color.WHITE, Color.argb(140, 0, 0, 0), Color.TRANSPARENT, CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW, Color.BLACK, Typeface.DEFAULT_BOLD),
            )
            subtitleView?.setFractionalTextSize(0.058f)
        }
        root.addView(playerView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        titleView = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 18f
            setShadowLayer(6f, 0f, 1f, Color.BLACK)
            setPadding(dp(40), dp(24), dp(40), 0)
        }
        root.addView(titleView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP))
        playerView.setControllerVisibilityListener(PlayerView.ControllerVisibilityListener { v -> titleView.visibility = v })

        nextLabel = TextView(this).apply { setTextColor(Color.WHITE); textSize = 16f }
        nextCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply { setColor(Color.argb(235, 24, 24, 24)); cornerRadius = dp(8).toFloat(); setStroke(dp(2), Color.WHITE) }
            setPadding(dp(20), dp(16), dp(20), dp(16))
            isFocusable = true
            visibility = View.GONE
            addView(nextLabel)
        }
        root.addView(nextCard, FrameLayout.LayoutParams(dp(380), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.END).apply {
            setMargins(0, 0, dp(40), dp(110))
        })

        errorView = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 18f
            gravity = Gravity.CENTER
            setBackgroundColor(Color.argb(220, 20, 20, 20))
            setPadding(dp(40), dp(30), dp(40), dp(30))
            visibility = View.GONE
        }
        root.addView(errorView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        setContentView(root)
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
