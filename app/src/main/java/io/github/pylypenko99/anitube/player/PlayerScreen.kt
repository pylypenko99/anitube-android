package io.github.pylypenko99.anitube.player

import android.app.Activity
import android.content.Context
import android.media.AudioManager
import android.view.View
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.outlined.AspectRatio
import androidx.compose.material.icons.outlined.Brightness6
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material.icons.outlined.PictureInPictureAlt
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import io.github.pylypenko99.anitube.data.Episode
import io.github.pylypenko99.anitube.data.HistoryEntry
import io.github.pylypenko99.anitube.ui.openInBrowser
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

private sealed interface PlayerHud {
    data class Brightness(val percent: Int) : PlayerHud
    data class Volume(val percent: Int) : PlayerHud
    data class Scale(val label: String) : PlayerHud
}

@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(
    viewModel: PlayerViewModel,
    inPipMode: Boolean,
    onEnterPip: () -> Unit,
    onBack: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val autoplay by viewModel.preferences.autoplay.collectAsStateWithLifecycle()
    val historyEntry by viewModel.historyEntry.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val activity = context as? Activity
    val audioManager = remember(context) {
        context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    }

    var controlsVisible by remember { mutableStateOf(true) }
    var optionsSheetOpen by remember { mutableStateOf(false) }
    var episodesSheetOpen by remember { mutableStateOf(false) }
    var isLocked by rememberSaveable { mutableStateOf(false) }
    var unlockOverlayVisible by remember { mutableStateOf(false) }
    var unlockOverlayTrigger by remember { mutableIntStateOf(0) }
    var playerViewRef by remember { mutableStateOf<PlayerView?>(null) }

    var activeHud by remember { mutableStateOf<PlayerHud?>(null) }
    var hudTrigger by remember { mutableIntStateOf(0) }
    var isDraggingGesture by remember { mutableStateOf(false) }
    var dragBrightness by remember { mutableFloatStateOf(-1f) }
    var dragVolume by remember { mutableFloatStateOf(-1f) }

    DisposableEffect(activity, state.keepScreenOn) {
        val window = activity?.window
        if (state.keepScreenOn) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    LaunchedEffect(state.loadState) {
        if (state.loadState is PlaybackLoadState.Failed) {
            isLocked = false
            unlockOverlayVisible = false
        }
    }

    LaunchedEffect(isLocked, unlockOverlayTrigger) {
        if (isLocked && unlockOverlayVisible) {
            delay(3000L)
            unlockOverlayVisible = false
        }
    }

    LaunchedEffect(hudTrigger, isDraggingGesture) {
        if (activeHud != null && !isDraggingGesture) {
            delay(1500L)
            activeHud = null
        }
    }

    BackHandler(enabled = isLocked) {
        unlockOverlayVisible = true
        unlockOverlayTrigger++
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    playerViewRef = this
                    player = viewModel.player
                    keepScreenOn = true
                    setShowNextButton(false)
                    setShowPreviousButton(false)
                    setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                    setControllerVisibilityListener(
                        PlayerView.ControllerVisibilityListener { visibility ->
                            controlsVisible = visibility == View.VISIBLE
                        },
                    )
                }
            },
            update = { view ->
                view.keepScreenOn = state.keepScreenOn
                view.resizeMode = state.resizeMode
                view.useController = !isLocked && !inPipMode
                if (isLocked || inPipMode) {
                    view.hideController()
                }
            },
            onRelease = { it.player = null },
            modifier = Modifier.fillMaxSize(),
        )

        // When controls are hidden, intercept vertical drags for brightness (left) and volume (right)
        // and taps to reveal the controller, leaving visible controller touches untouched.
        if (!controlsVisible && !isLocked && !inPipMode && !optionsSheetOpen && !episodesSheetOpen) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTapGestures {
                            playerViewRef?.showController()
                        }
                    }
                    .pointerInput(audioManager) {
                        var isLeftSide = true
                        detectVerticalDragGestures(
                            onDragStart = { offset ->
                                isDraggingGesture = true
                                isLeftSide = offset.x < size.width / 2f
                                if (isLeftSide) {
                                    val cur = activity?.window?.attributes?.screenBrightness ?: -1f
                                    dragBrightness = if (cur in 0.01f..1f) cur else 0.5f
                                } else {
                                    val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                                    val curVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                                    dragVolume = curVol.toFloat() / maxVol.toFloat()
                                }
                            },
                            onVerticalDrag = { change, dragAmount ->
                                change.consume()
                                val delta = -dragAmount / (size.height.coerceAtLeast(1) * 0.65f)
                                if (isLeftSide && activity != null) {
                                    dragBrightness = (dragBrightness + delta).coerceIn(0.01f, 1f)
                                    val lp = activity.window.attributes
                                    lp.screenBrightness = dragBrightness
                                    activity.window.attributes = lp
                                    activeHud = PlayerHud.Brightness((dragBrightness * 100f).roundToInt())
                                } else if (!isLeftSide) {
                                    val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                                    dragVolume = (dragVolume + delta).coerceIn(0f, 1f)
                                    val targetVol = (dragVolume * maxVol).roundToInt().coerceIn(0, maxVol)
                                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, targetVol, 0)
                                    activeHud = PlayerHud.Volume((dragVolume * 100f).roundToInt())
                                }
                            },
                            onDragEnd = {
                                isDraggingGesture = false
                                hudTrigger++
                            },
                            onDragCancel = {
                                isDraggingGesture = false
                                hudTrigger++
                            },
                        )
                    },
            )
        }

        val loadState = state.loadState
        AnimatedVisibility(
            visible = !isLocked && !inPipMode &&
                (controlsVisible || optionsSheetOpen || episodesSheetOpen || loadState !is PlaybackLoadState.Ready),
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            PlayerTopBar(
                animeTitle = state.animeTitle,
                episodeTitle = state.currentEpisode?.title.orEmpty(),
                hasPrevious = state.hasPrevious,
                hasNext = state.hasNext,
                hasMultipleEpisodes = state.episodes.size > 1,
                resizeMode = state.resizeMode,
                onBack = onBack,
                onPrevious = viewModel::previousEpisode,
                onNext = viewModel::nextEpisode,
                onOpenEpisodes = { episodesSheetOpen = true },
                onCycleScale = {
                    viewModel.cycleResizeMode()
                    val nextMode = when (state.resizeMode) {
                        AspectRatioFrameLayout.RESIZE_MODE_FIT -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                        AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                        else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                    }
                    activeHud = PlayerHud.Scale(resizeModeLabel(nextMode))
                    hudTrigger++
                },
                onLock = {
                    isLocked = true
                    optionsSheetOpen = false
                    episodesSheetOpen = false
                    controlsVisible = false
                    unlockOverlayVisible = true
                    unlockOverlayTrigger++
                    playerViewRef?.hideController()
                },
                onEnterPip = onEnterPip,
                onOpenOptions = { optionsSheetOpen = true },
            )
        }

        activeHud?.let { hud ->
            val (icon, text) = when (hud) {
                is PlayerHud.Brightness -> Icons.Outlined.Brightness6 to "Яскравість ${hud.percent}%"
                is PlayerHud.Volume -> Icons.AutoMirrored.Outlined.VolumeUp to "Гучність ${hud.percent}%"
                is PlayerHud.Scale -> Icons.Outlined.AspectRatio to hud.label
            }
            HudPill(
                icon = icon,
                text = text,
                modifier = Modifier.align(Alignment.Center),
            )
        }

        when (loadState) {
            PlaybackLoadState.Loading -> {
                CircularProgressIndicator(
                    modifier = Modifier.align(Alignment.Center),
                    color = Color.White,
                )
            }
            is PlaybackLoadState.Failed -> {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = loadState.message,
                        color = Color.White,
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button(onClick = viewModel::retry) {
                            Text("Повторити")
                        }
                        state.currentEpisode?.let { ep ->
                            OutlinedButton(
                                onClick = { openInBrowser(context, ep.url) },
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                            ) {
                                Icon(Icons.Outlined.OpenInBrowser, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("У браузері")
                            }
                        }
                    }
                }
            }
            PlaybackLoadState.Ready -> Unit
        }

        if (!isLocked && !inPipMode) {
            state.autoplayCountdownSec?.let { sec ->
                val nextEpTitle = state.episodes.getOrNull(state.episodeIndex + 1)?.title.orEmpty()
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shape = RoundedCornerShape(16.dp),
                    tonalElevation = 6.dp,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                        .padding(end = 20.dp, bottom = 72.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column {
                            Text(
                                text = "Наступна серія через $sec с",
                                style = MaterialTheme.typography.titleSmall,
                            )
                            if (nextEpTitle.isNotEmpty()) {
                                Text(
                                    text = nextEpTitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        TextButton(onClick = viewModel::cancelAutoplayCountdown) {
                            Text("Скасувати")
                        }
                        Button(onClick = viewModel::nextEpisode) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text("Зараз")
                        }
                    }
                }
            }
        }

        if (isLocked && !inPipMode) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTapGestures {
                            unlockOverlayVisible = !unlockOverlayVisible
                            if (unlockOverlayVisible) unlockOverlayTrigger++
                        }
                    },
            ) {
                AnimatedVisibility(
                    visible = unlockOverlayVisible,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .windowInsetsPadding(
                            WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
                        )
                        .padding(bottom = 24.dp),
                ) {
                    Surface(
                        onClick = {
                            isLocked = false
                            unlockOverlayVisible = false
                            playerViewRef?.useController = true
                            playerViewRef?.showController()
                        },
                        color = Color.Black.copy(alpha = 0.78f),
                        contentColor = Color.White,
                        shape = RoundedCornerShape(24.dp),
                        tonalElevation = 6.dp,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(Icons.Default.Lock, contentDescription = null)
                            Text(
                                text = "Екран заблоковано · Розблокувати",
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                }
            }
        }
    }

    if (episodesSheetOpen) {
        EpisodesPickerSheet(
            episodes = state.episodes,
            currentIndex = state.episodeIndex,
            historyEntry = historyEntry,
            onSelect = { idx ->
                episodesSheetOpen = false
                viewModel.selectEpisode(idx)
            },
            onDismiss = { episodesSheetOpen = false },
        )
    }

    if (optionsSheetOpen) {
        PlayerOptionsSheet(
            state = state,
            autoplay = autoplay,
            onToggleAutoplay = { viewModel.preferences.setAutoplay(!autoplay) },
            onSelectSpeed = viewModel::setPlaybackSpeed,
            onSelectQuality = viewModel::selectQuality,
            onToggleSubtitles = viewModel::toggleSubtitles,
            onCycleScale = {
                viewModel.cycleResizeMode()
            },
            onOpenExternal = {
                val stream = state.resolvedStream ?: return@PlayerOptionsSheet
                optionsSheetOpen = false
                viewModel.saveProgressNow(checkNearEnd = false)
                viewModel.player.pause()
                val epTitle = state.currentEpisode?.title.orEmpty()
                val title = if (epTitle.isNotEmpty()) "${state.animeTitle} — $epTitle" else state.animeTitle
                ExternalPlayer.launch(context, stream, title).onFailure { err ->
                    Toast.makeText(
                        context,
                        err.message ?: "Не знайдено стороннього відеоплеєра",
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            },
            onDismiss = { optionsSheetOpen = false },
        )
    }
}

@Composable
private fun HudPill(
    icon: ImageVector,
    text: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        color = Color.Black.copy(alpha = 0.78f),
        contentColor = Color.White,
        shape = RoundedCornerShape(24.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(icon, contentDescription = null)
            Text(text = text, style = MaterialTheme.typography.titleSmall)
        }
    }
}

@Composable
private fun PlayerTopBar(
    animeTitle: String,
    episodeTitle: String,
    hasPrevious: Boolean,
    hasNext: Boolean,
    hasMultipleEpisodes: Boolean,
    resizeMode: Int,
    onBack: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onOpenEpisodes: () -> Unit,
    onCycleScale: () -> Unit,
    onLock: () -> Unit,
    onEnterPip: () -> Unit,
    onOpenOptions: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.78f), Color.Transparent)))
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top))
            .padding(horizontal = 6.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад", tint = Color.White)
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = animeTitle,
                color = Color.White,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (episodeTitle.isNotEmpty()) {
                Text(
                    text = episodeTitle,
                    color = Color.White.copy(alpha = 0.8f),
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        IconButton(onClick = onPrevious, enabled = hasPrevious) {
            Icon(
                Icons.Default.SkipPrevious,
                contentDescription = "Попередня серія",
                tint = if (hasPrevious) Color.White else Color.White.copy(alpha = 0.35f),
            )
        }
        IconButton(onClick = onNext, enabled = hasNext) {
            Icon(
                Icons.Default.SkipNext,
                contentDescription = "Наступна серія",
                tint = if (hasNext) Color.White else Color.White.copy(alpha = 0.35f),
            )
        }
        if (hasMultipleEpisodes) {
            IconButton(onClick = onOpenEpisodes) {
                Icon(
                    Icons.AutoMirrored.Filled.FormatListBulleted,
                    contentDescription = "Список серій",
                    tint = Color.White,
                )
            }
        }
        IconButton(onClick = onCycleScale) {
            Icon(
                Icons.Outlined.AspectRatio,
                contentDescription = resizeModeLabel(resizeMode),
                tint = Color.White,
            )
        }
        IconButton(onClick = onLock) {
            Icon(
                Icons.Outlined.LockOpen,
                contentDescription = "Заблокувати екран",
                tint = Color.White,
            )
        }
        IconButton(onClick = onEnterPip) {
            Icon(
                Icons.Outlined.PictureInPictureAlt,
                contentDescription = "Картинка в картинці",
                tint = Color.White,
            )
        }
        IconButton(onClick = onOpenOptions) {
            Icon(
                Icons.Outlined.Settings,
                contentDescription = "Налаштування плеєра",
                tint = Color.White,
            )
        }
    }
}

@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EpisodesPickerSheet(
    episodes: List<Episode>,
    currentIndex: Int,
    historyEntry: HistoryEntry?,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val listState = rememberLazyListState()
    LaunchedEffect(currentIndex) {
        if (currentIndex > 0) {
            listState.scrollToItem((currentIndex - 1).coerceAtLeast(0))
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
        ) {
            Text(
                text = "Серії (${episodes.size})",
                style = MaterialTheme.typography.titleLarge,
            )
            Spacer(Modifier.height(10.dp))
            LazyColumn(
                state = listState,
                modifier = Modifier.height(260.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                itemsIndexed(episodes) { idx, ep ->
                    val isCurrent = idx == currentIndex
                    val watched = historyEntry?.isWatched(ep) == true
                    Surface(
                        onClick = { onSelect(idx) },
                        color = if (isCurrent) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            if (watched) {
                                Icon(
                                    Icons.Rounded.CheckCircle,
                                    contentDescription = "Переглянуто",
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                            Text(
                                text = ep.title,
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (isCurrent) {
                                Icon(Icons.Default.Check, contentDescription = "Зараз", tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }
        }
    }
}

@kotlin.OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun PlayerOptionsSheet(
    state: PlayerUiState,
    autoplay: Boolean,
    onToggleAutoplay: () -> Unit,
    onSelectSpeed: (Float) -> Unit,
    onSelectQuality: (Int?) -> Unit,
    onToggleSubtitles: () -> Unit,
    onCycleScale: () -> Unit,
    onOpenExternal: () -> Unit,
    onDismiss: () -> Unit,
) {
    val speeds = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)

    ModalBottomSheet(onDismissRequest = onDismiss) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 28.dp),
        ) {
            item {
                Text("Налаштування плеєра", style = MaterialTheme.typography.titleLarge)
            }
            item {
                Text("Швидкість відтворення", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    speeds.forEach { spd ->
                        val label = if (spd == 1f) "1×" else "${spd.toString().removeSuffix(".0")}×"
                        FilterChip(
                            selected = state.playbackSpeed == spd,
                            onClick = { onSelectSpeed(spd) },
                            label = { Text(label) },
                        )
                    }
                }
            }
            if (state.availableHeights.isNotEmpty()) {
                item {
                    Text("Якість відео", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = state.selectedHeight == null,
                            onClick = { onSelectQuality(null) },
                            label = { Text("Авто") },
                        )
                        state.availableHeights.forEach { h ->
                            FilterChip(
                                selected = state.selectedHeight == h,
                                onClick = { onSelectQuality(h) },
                                label = { Text("${h}p") },
                            )
                        }
                    }
                }
            }
            item {
                HorizontalDivider()
            }
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("Масштаб: ${resizeModeLabel(state.resizeMode)}", style = MaterialTheme.typography.bodyLarge)
                    TextButton(onClick = onCycleScale) {
                        Text("Змінити")
                    }
                }
            }
            if (state.hasSubtitles) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("Субтитри", style = MaterialTheme.typography.bodyLarge)
                        Switch(checked = state.subtitlesEnabled, onCheckedChange = { onToggleSubtitles() })
                    }
                }
            }
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(Icons.AutoMirrored.Filled.PlaylistPlay, contentDescription = null)
                        Text("Автопродовження", style = MaterialTheme.typography.bodyLarge)
                    }
                    Switch(checked = autoplay, onCheckedChange = { onToggleAutoplay() })
                }
            }
            if (state.resolvedStream != null) {
                item {
                    OutlinedButton(
                        onClick = onOpenExternal,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Відкрити в сторонньому плеєрі")
                    }
                }
            }
        }
    }
}

@OptIn(UnstableApi::class)
private fun resizeModeLabel(mode: Int): String = when (mode) {
    AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> "Обрізати (Zoom)"
    AspectRatioFrameLayout.RESIZE_MODE_FILL -> "Розтягнути"
    else -> "Вписати (Fit)"
}
