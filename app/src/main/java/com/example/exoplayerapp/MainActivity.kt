package com.example.exoplayerapp

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

/**
 * Плеер mp3.
 *  - Сверху панель управления (play/pause, перемотка, следующий/предыдущий).
 *  - Ниже список ВСЕХ mp3 с телефона; тап по треку запускает его,
 *    а весь список становится плейлистом.
 * Состояние (что играет, позиция) переживает поворот экрана.
 */
@UnstableApi
class MainActivity : ComponentActivity() {
    private var player: ExoPlayer? = null
    private lateinit var playerControls: PlayerView
    private lateinit var emptyText: TextView

    private val adapter = TrackAdapter { track -> onTrackClicked(track) }
    private var tracks: List<Track> = emptyList()

    // --- Состояние воспроизведения, которое нужно пережить пересоздание Activity ---
    private var audioId = -1L          // id играющего mp3 (обновляется при смене трека)
    private var playbackPosition = 0L
    private var playWhenReady = true

    private val audioPermission =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }

    private val requestPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) loadTracks() else showMessage(getString(R.string.no_permission))
        }

    // Слушатель событий плеера
    private val playerListener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            // Сменился трек (авто-переход, "следующий", тап по списку) — запоминаем и подсвечиваем
            val id = mediaItem?.mediaId?.toLongOrNull() ?: return
            audioId = id
            adapter.setPlayingId(id)
        }

        override fun onPlayerError(error: PlaybackException) {
            Toast.makeText(
                this@MainActivity,
                "${getString(R.string.playback_error)}: ${error.errorCodeName}",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        playerControls = findViewById(R.id.playerControls)
        emptyText = findViewById(R.id.emptyText)

        findViewById<RecyclerView>(R.id.trackList).apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            adapter = this@MainActivity.adapter
        }

        // Восстановление после поворота
        if (savedInstanceState != null) {
            audioId = savedInstanceState.getLong(KEY_AUDIO_ID, -1L)
            playbackPosition = savedInstanceState.getLong(KEY_POSITION, 0L)
            playWhenReady = savedInstanceState.getBoolean(KEY_PLAY_WHEN_READY, true)
        }

        findViewById<Button>(R.id.refreshButton).setOnClickListener { refreshTracks() }

        refreshTracks()
    }

    override fun onStart() {
        super.onStart()
        initializePlayer()
    }

    override fun onStop() {
        super.onStop()
        releasePlayer()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        player?.let {
            playbackPosition = it.currentPosition
            playWhenReady = it.playWhenReady
        }
        outState.putLong(KEY_AUDIO_ID, audioId)
        outState.putLong(KEY_POSITION, playbackPosition)
        outState.putBoolean(KEY_PLAY_WHEN_READY, playWhenReady)
        // Сам список треков в Bundle НЕ кладём: он может быть огромным,
        // а Bundle ограничен ~1 МБ. Список просто перечитывается из MediaStore.
    }

    // ---------------------------------------------------------------- список треков

    private fun refreshTracks() {
        val granted = ContextCompat.checkSelfPermission(this, audioPermission) ==
                PackageManager.PERMISSION_GRANTED
        if (granted) loadTracks() else requestPermission.launch(audioPermission)
    }

    private fun loadTracks() {
        // Чтение MediaStore — в фоновом потоке, чтобы не вешать интерфейс
        Thread {
            try {
                val list = AudioRepository.loadMp3(applicationContext)
                runOnUiThread {
                    if (isDestroyed) return@runOnUiThread
                    // Если состав или порядок списка изменился, плейлист внутри плеера устарел.
                    // Пересоздаём плеер: играющий трек и позиция запоминаются в releasePlayer()
                    // и восстанавливаются в initializePlayer().
                    val listChanged = list != tracks
                    tracks = list
                    adapter.submit(list)
                    adapter.setPlayingId(audioId)
                    showMessage(if (list.isEmpty()) getString(R.string.no_mp3) else null)
                    if (listChanged) releasePlayer()
                    initializePlayer()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    if (!isDestroyed) showMessage(getString(R.string.load_error))
                }
            }
        }.start()
    }

    private fun showMessage(text: String?) {
        emptyText.text = text
        emptyText.visibility = if (text == null) View.GONE else View.VISIBLE
    }

    private fun onTrackClicked(track: Track) {
        val index = tracks.indexOfFirst { it.id == track.id }
        if (index < 0) return

        val current = player
        if (current != null) {
            // Плейлист уже загружен — просто переходим на нужный трек
            current.seekTo(index, 0L)
            current.play()
        } else {
            audioId = track.id
            playbackPosition = 0L
            playWhenReady = true
            initializePlayer()
        }
    }

    // ---------------------------------------------------------------- плеер

    private fun initializePlayer() {
        if (player != null) return
        // Не создаём плеер, если экран не на виду (например, список догрузился в фоне)
        if (!lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) return

        val startIndex = tracks.indexOfFirst { it.id == audioId }
        if (startIndex < 0) return      // ничего не выбрано, список не загружен или трек пропал

        val exoPlayer = ExoPlayer.Builder(this)
            .setSeekBackIncrementMs(5_000)
            .setSeekForwardIncrementMs(5_000)
            .build()
        exoPlayer.addListener(playerListener)
        playerControls.player = exoPlayer

        exoPlayer.setMediaItems(tracks.map { it.toMediaItem() }, startIndex, playbackPosition)
        exoPlayer.playWhenReady = playWhenReady
        exoPlayer.prepare()

        player = exoPlayer
    }

    private fun releasePlayer() {
        player?.let {
            // Запоминаем состояние ПЕРЕД освобождением — потом его уже не достать
            playbackPosition = it.currentPosition
            playWhenReady = it.playWhenReady
            it.removeListener(playerListener)
            playerControls.player = null
            it.release()
        }
        player = null
    }

    companion object {
        private const val KEY_AUDIO_ID = "audio_id"
        private const val KEY_POSITION = "position"
        private const val KEY_PLAY_WHEN_READY = "play_when_ready"
    }
}