package io.github.pylypenko99.anitube.player

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.ui.AspectRatioFrameLayout
import io.github.pylypenko99.anitube.PlaybackRequest
import io.github.pylypenko99.anitube.data.AppPreferences
import io.github.pylypenko99.anitube.data.Episode
import io.github.pylypenko99.anitube.data.HistoryEntry
import io.github.pylypenko99.anitube.data.HistoryStore
import io.github.pylypenko99.anitube.data.SiteClient
import io.github.pylypenko99.anitube.data.SiteConstants
import io.github.pylypenko99.anitube.data.SiteException
import io.github.pylypenko99.anitube.data.Stream
import io.github.pylypenko99.anitube.data.hosts.VttShifter
import java.io.File
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

sealed interface PlaybackLoadState {
    data object Loading : PlaybackLoadState
    data object Ready : PlaybackLoadState
    data class Failed(val message: String) : PlaybackLoadState
}

data class PlayerUiState(
    val animeTitle: String,
    val episodeIndex: Int,
    val episodes: List<Episode>,
    val loadState: PlaybackLoadState = PlaybackLoadState.Loading,
    val resolvedStream: Stream? = null,
    val availableHeights: List<Int> = emptyList(),
    val selectedHeight: Int? = null,
    val hasSubtitles: Boolean = false,
    val subtitlesEnabled: Boolean = true,
    val playbackSpeed: Float = 1f,
    val resizeMode: Int = AspectRatioFrameLayout.RESIZE_MODE_FIT,
    val autoplayCountdownSec: Int? = null,
    val isPlaying: Boolean = false,
    val playWhenReady: Boolean = true,
    val playbackState: Int = Player.STATE_IDLE,
) {
    val currentEpisode: Episode?
        get() = episodes.getOrNull(episodeIndex)

    val hasPrevious: Boolean
        get() = episodeIndex > 0

    val hasNext: Boolean
        get() = episodeIndex + 1 < episodes.size

    val keepScreenOn: Boolean
        get() = loadState is PlaybackLoadState.Loading ||
            autoplayCountdownSec != null ||
            isPlaying ||
            (playWhenReady && (playbackState == Player.STATE_BUFFERING || playbackState == Player.STATE_READY))
}

@OptIn(UnstableApi::class)
class PlayerViewModel(
    private val context: Context,
    private val httpClient: OkHttpClient,
    private val siteClient: SiteClient,
    private val historyStore: HistoryStore,
    val preferences: AppPreferences,
    private val request: PlaybackRequest,
) : ViewModel() {

    val player: ExoPlayer = ExoPlayer.Builder(context)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                .build(),
            /* handleAudioFocus = */ true,
        )
        .setHandleAudioBecomingNoisy(true)
        .build()

    private val _state = MutableStateFlow(
        PlayerUiState(
            animeTitle = request.animeTitle,
            episodeIndex = request.startIndex.coerceIn(0, (request.episodes.size - 1).coerceAtLeast(0)),
            episodes = request.episodes,
        ),
    )
    val state: StateFlow<PlayerUiState> = _state.asStateFlow()

    val historyEntry: StateFlow<HistoryEntry?> = historyStore.entries
        .map { list -> list.firstOrNull { it.url == request.animeUrl } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), historyStore.get(request.animeUrl))

    private var loadJob: Job? = null
    private var progressJob: Job? = null
    private var countdownJob: Job? = null

    init {
        player.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                val msg = error.cause?.message?.takeIf { it.isNotBlank() }
                    ?: error.localizedMessage
                    ?: "Помилка відтворення відео"
                _state.update {
                    it.copy(
                        loadState = PlaybackLoadState.Failed(msg),
                        isPlaying = false,
                        playWhenReady = false,
                    )
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
                updateTrackMetadata(tracks)
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _state.update { it.copy(isPlaying = isPlaying) }
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                _state.update { it.copy(playWhenReady = playWhenReady) }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                _state.update { it.copy(playbackState = playbackState) }
                if (playbackState == Player.STATE_ENDED) {
                    onEpisodeEnded()
                }
            }
        })
        startProgressLoop()
        loadEpisode(_state.value.episodeIndex)
    }

    fun retry() {
        loadEpisode(_state.value.episodeIndex)
    }

    fun previousEpisode() {
        val idx = _state.value.episodeIndex - 1
        if (idx >= 0) switchEpisode(idx)
    }

    fun nextEpisode() {
        val idx = _state.value.episodeIndex + 1
        if (idx < _state.value.episodes.size) switchEpisode(idx)
    }

    fun selectEpisode(index: Int) {
        if (index in _state.value.episodes.indices && index != _state.value.episodeIndex) {
            switchEpisode(index)
        }
    }

    fun setPlaybackSpeed(speed: Float) {
        player.setPlaybackSpeed(speed)
        _state.update { it.copy(playbackSpeed = speed) }
    }

    fun cycleResizeMode() {
        val next = when (_state.value.resizeMode) {
            AspectRatioFrameLayout.RESIZE_MODE_FIT -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
            AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_FILL
            else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
        }
        _state.update { it.copy(resizeMode = next) }
    }

    fun cancelAutoplayCountdown() {
        countdownJob?.cancel()
        countdownJob = null
        _state.update { it.copy(autoplayCountdownSec = null) }
    }

    fun selectQuality(height: Int?) {
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().apply {
            if (height == null) {
                clearVideoSizeConstraints()
                setMinVideoSize(0, 0)
            } else {
                setMaxVideoSize(Int.MAX_VALUE, height)
                setMinVideoSize(0, height)
            }
        }.build()
        _state.update { it.copy(selectedHeight = height) }
    }

    fun toggleSubtitles() {
        val next = !_state.value.subtitlesEnabled
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !next)
            .build()
        _state.update { it.copy(subtitlesEnabled = next) }
    }

    fun saveProgressNow(checkNearEnd: Boolean = false) {
        val ep = _state.value.currentEpisode ?: return
        val durMs = player.duration
        val posMs = player.currentPosition
        if (durMs <= 0L || durMs == C.TIME_UNSET || posMs < 0L) return
        val posSec = posMs / 1000.0
        val durSec = durMs / 1000.0
        historyStore.updatePosition(request.animeUrl, ep, posSec, durSec)
        if (checkNearEnd && HistoryStore.nearEnd(posSec, durSec)) {
            historyStore.finished(request.animeUrl, ep.title)
        }
    }

    private fun switchEpisode(index: Int) {
        cancelAutoplayCountdown()
        saveProgressNow(checkNearEnd = true)
        loadEpisode(index)
    }

    private fun loadEpisode(index: Int) {
        val ep = _state.value.episodes.getOrNull(index) ?: return
        loadJob?.cancel()
        cancelAutoplayCountdown()
        player.stop()

        _state.update {
            it.copy(
                episodeIndex = index,
                loadState = PlaybackLoadState.Loading,
                resolvedStream = null,
                availableHeights = emptyList(),
                selectedHeight = null,
                hasSubtitles = false,
            )
        }

        loadJob = viewModelScope.launch {
            try {
                historyStore.started(
                    animeUrl = request.animeUrl,
                    title = request.animeTitle,
                    posterUrl = request.posterUrl,
                    groupPath = request.groupPath,
                    episode = ep,
                    total = request.episodes.size,
                )
                val resumeSec = historyStore.get(request.animeUrl)?.resumePosition(ep)
                val stream = siteClient.stream(ep.url)
                val subtitleConfigs = buildSubtitleConfigurations(stream)
                val mediaSource = buildMediaSource(stream, subtitleConfigs)

                val startPosMs = if (resumeSec != null && resumeSec > 0.0) {
                    (resumeSec * 1000.0).toLong()
                } else {
                    0L
                }
                player.setMediaSource(mediaSource, startPosMs)
                player.setPlaybackSpeed(_state.value.playbackSpeed)
                player.prepare()
                player.playWhenReady = true
                _state.update {
                    it.copy(
                        loadState = PlaybackLoadState.Ready,
                        resolvedStream = stream,
                        hasSubtitles = subtitleConfigs.isNotEmpty(),
                        playWhenReady = true,
                        playbackState = player.playbackState,
                        isPlaying = player.isPlaying,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = (e as? SiteException)?.message ?: "Не вдалося отримати відео"
                _state.update {
                    it.copy(
                        loadState = PlaybackLoadState.Failed(msg),
                        isPlaying = false,
                        playWhenReady = false,
                    )
                }
            }
        }
    }

    private suspend fun buildSubtitleConfigurations(
        stream: Stream,
    ): List<MediaItem.SubtitleConfiguration> = withContext(Dispatchers.IO) {
        if (stream.subtitles.isEmpty()) return@withContext emptyList()
        val configs = mutableListOf<MediaItem.SubtitleConfiguration>()
        stream.subtitles.forEachIndexed { idx, subUrl ->
            val mime = subtitleMimeType(subUrl)
            val uri = if (stream.subtitleDelayMs != 0L && mime == MimeTypes.TEXT_VTT) {
                val shiftedFile = downloadAndShiftVtt(subUrl, stream.headers, stream.subtitleDelayMs, idx)
                if (shiftedFile != null) Uri.fromFile(shiftedFile) else Uri.parse(subUrl)
            } else {
                Uri.parse(subUrl)
            }
            configs.add(
                MediaItem.SubtitleConfiguration.Builder(uri)
                    .setMimeType(mime)
                    .setLanguage("uk")
                    .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                    .build(),
            )
        }
        configs
    }

    private fun downloadAndShiftVtt(
        url: String,
        headers: Map<String, String>,
        delayMs: Long,
        index: Int,
    ): File? = runCatching {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", headers["User-Agent"] ?: SiteConstants.USER_AGENT)
            .apply {
                headers.forEach { (k, v) ->
                    if (!k.equals("User-Agent", ignoreCase = true)) header(k, v)
                }
            }
            .build()
        val raw = httpClient.newCall(req).execute().use { resp ->
            if (resp.code !in 200..299) return null
            resp.body.string()
        }
        val shifted = VttShifter.shift(raw, delayMs)
        val outFile = File(context.cacheDir, "sub_shifted_$index.vtt")
        outFile.writeText(shifted)
        outFile
    }.getOrNull()

    private fun subtitleMimeType(url: String): String {
        val clean = url.substringBefore('?').substringBefore('#').lowercase()
        return when {
            clean.endsWith(".srt") -> MimeTypes.APPLICATION_SUBRIP
            clean.endsWith(".ass") || clean.endsWith(".ssa") -> MimeTypes.TEXT_SSA
            else -> MimeTypes.TEXT_VTT
        }
    }

    private fun buildMediaSource(
        stream: Stream,
        subtitles: List<MediaItem.SubtitleConfiguration>,
    ): androidx.media3.exoplayer.source.MediaSource {
        val okFactory = OkHttpDataSource.Factory(httpClient).apply {
            if (stream.headers.isNotEmpty()) {
                setDefaultRequestProperties(stream.headers)
            }
        }
        val dataSourceFactory = DefaultDataSource.Factory(context, okFactory)
        val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory)

        val videoItem = MediaItem.Builder()
            .setUri(stream.url)
            .setSubtitleConfigurations(subtitles)
            .build()
        val videoSource = mediaSourceFactory.createMediaSource(videoItem)
        if (stream.audio.isEmpty()) return videoSource

        val audioSources = stream.audio.map { audioUrl ->
            mediaSourceFactory.createMediaSource(MediaItem.fromUri(audioUrl))
        }
        return MergingMediaSource(videoSource, *audioSources.toTypedArray())
    }

    private fun updateTrackMetadata(tracks: Tracks) {
        val heights = sortedSetOf<Int>(compareByDescending { it })
        var hasText = false
        for (group in tracks.groups) {
            if (group.type == C.TRACK_TYPE_VIDEO) {
                for (i in 0 until group.length) {
                    val h = group.getTrackFormat(i).height
                    if (h > 0) heights.add(h)
                }
            } else if (group.type == C.TRACK_TYPE_TEXT) {
                hasText = true
            }
        }
        _state.update {
            it.copy(
                availableHeights = heights.toList(),
                hasSubtitles = hasText || it.hasSubtitles,
            )
        }
    }

    private fun startProgressLoop() {
        progressJob = viewModelScope.launch {
            while (isActive) {
                delay(10_000L)
                if (player.isPlaying) {
                    saveProgressNow(checkNearEnd = false)
                }
            }
        }
    }

    private fun onEpisodeEnded() {
        val ep = _state.value.currentEpisode ?: return
        historyStore.finished(request.animeUrl, ep.title)
        if (!preferences.autoplay.value || !_state.value.hasNext) return
        if (countdownJob?.isActive == true) return

        countdownJob = viewModelScope.launch {
            for (sec in 5 downTo 1) {
                _state.update { it.copy(autoplayCountdownSec = sec) }
                delay(1000L)
            }
            _state.update { it.copy(autoplayCountdownSec = null) }
            nextEpisode()
        }
    }

    override fun onCleared() {
        loadJob?.cancel()
        progressJob?.cancel()
        countdownJob?.cancel()
        saveProgressNow(checkNearEnd = true)
        player.release()
        super.onCleared()
    }
}
