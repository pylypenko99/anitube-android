package io.github.pylypenko99.anitube.ui.detail

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DoneAll
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import io.github.pylypenko99.anitube.PlaybackRequest
import io.github.pylypenko99.anitube.data.BookmarkStatus
import io.github.pylypenko99.anitube.data.Details
import io.github.pylypenko99.anitube.data.Episode
import io.github.pylypenko99.anitube.data.FranchiseItem
import io.github.pylypenko99.anitube.data.Group
import io.github.pylypenko99.anitube.data.HistoryEntry
import io.github.pylypenko99.anitube.data.HistoryStore
import io.github.pylypenko99.anitube.data.Link
import io.github.pylypenko99.anitube.data.Screenshot
import io.github.pylypenko99.anitube.data.Trailer
import io.github.pylypenko99.anitube.data.fieldValue
import io.github.pylypenko99.anitube.player.ExternalPlayer
import io.github.pylypenko99.anitube.ui.ErrorState
import io.github.pylypenko99.anitube.ui.MetaBadge
import io.github.pylypenko99.anitube.ui.PosterImage
import io.github.pylypenko99.anitube.ui.openInBrowser
import io.github.pylypenko99.anitube.ui.shareLink

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AnimeDetailScreen(
    viewModel: AnimeDetailViewModel,
    historyByUrl: Map<String, HistoryEntry>,
    useExternalPlayer: Boolean,
    onBack: () -> Unit,
    onOpenAnime: (url: String, title: String, posterUrl: String?) -> Unit,
    onOpenGenre: (Link) -> Unit,
    onOpenYear: (Link) -> Unit,
    onPlay: (PlaybackRequest) -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    val snackbarHostState = remember { SnackbarHostState() }

    var showGroupSheet by rememberSaveable { mutableStateOf(false) }
    var showFranchiseSheet by rememberSaveable { mutableStateOf(false) }
    var showBookmarkSheet by rememberSaveable { mutableStateOf(false) }
    var expandDescription by rememberSaveable { mutableStateOf(false) }
    var reverseOrder by rememberSaveable { mutableStateOf(false) }
    var selectedChunk by rememberSaveable(state.selectedGroupIndex) { mutableIntStateOf(-1) }
    var activeScreenshotIndex by rememberSaveable { mutableStateOf<Int?>(null) }

    LaunchedEffect(state.transientMessage) {
        val msg = state.transientMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearTransientMessage()
    }

    val launchExternal: (Episode) -> Unit = { episode ->
        viewModel.resolveForExternalPlayer(episode) { stream, title ->
            ExternalPlayer.launch(context, stream, title).onFailure { err ->
                viewModel.showTransientMessage(err.message ?: "Не знайдено стороннього відеоплеєра")
            }
        }
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = state.title,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Назад")
                    }
                },
                actions = {
                    IconButton(onClick = { showBookmarkSheet = true }) {
                        Icon(
                            imageVector = if (state.bookmark != null) {
                                Icons.Filled.Bookmark
                            } else {
                                Icons.Outlined.BookmarkBorder
                            },
                            contentDescription = "Закладки",
                            tint = if (state.bookmark != null) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                        )
                    }
                    IconButton(onClick = { shareLink(context, state.title, state.url) }) {
                        Icon(Icons.Outlined.Share, contentDescription = "Поділитися")
                    }
                    IconButton(onClick = { openInBrowser(context, state.url) }) {
                        Icon(Icons.Outlined.OpenInBrowser, contentDescription = "Відкрити в браузері")
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        },
    ) { innerPadding ->
        when {
            state.isLoading && state.details == null -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }
            }
            state.error != null && state.details == null -> {
                ErrorState(
                    message = state.error!!,
                    onRetry = viewModel::load,
                    modifier = Modifier.padding(innerPadding),
                )
            }
            else -> {
                val details = state.details ?: Details(title = state.title, posterUrl = state.posterUrl)
                val selectedGroup = state.selectedGroup
                val deadReason = selectedGroup?.deadReason

                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                ) {
                    item(key = "header") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            PosterImage(
                                url = state.posterUrl,
                                contentDescription = state.title,
                                modifier = Modifier
                                    .width(124.dp)
                                    .aspectRatio(2f / 3f),
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = state.title,
                                    style = MaterialTheme.typography.titleLarge,
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    details.fields.fieldValue("Рік")?.let {
                                        MetaBadge(text = it)
                                    }
                                    details.fields.fieldValue("Серій")?.let {
                                        MetaBadge(text = it)
                                    }
                                    details.fields.fieldValue("Рейтинг")?.let {
                                        MetaBadge(
                                            text = it,
                                            icon = Icons.Rounded.Star,
                                            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                                        )
                                    }
                                }

                                if (selectedGroup != null && selectedGroup.episodes.isNotEmpty()) {
                                    val targetEp = selectedGroup.episodes.getOrNull(state.resumeEpisodeIndex)
                                    val hasResume = state.historyEntry != null &&
                                        targetEp != null &&
                                        state.historyEntry!!.inProgress(targetEp)
                                    val ctaText = when {
                                        deadReason != null -> "Плеєр не працює"
                                        !selectedGroup.playable -> "Відкрити у браузері"
                                        hasResume -> "Продовжити · ${targetEp!!.title}"
                                        targetEp != null -> "Дивитися · ${targetEp.title}"
                                        else -> "Дивитися"
                                    }
                                    Button(
                                        onClick = {
                                            if (!selectedGroup.playable) {
                                                targetEp?.let { openInBrowser(context, it.url) }
                                            } else if (useExternalPlayer && targetEp != null) {
                                                launchExternal(targetEp)
                                            } else {
                                                onPlay(
                                                    PlaybackRequest(
                                                        animeUrl = state.url,
                                                        animeTitle = state.title,
                                                        posterUrl = state.posterUrl,
                                                        groupPath = selectedGroup.path,
                                                        episodes = selectedGroup.episodes,
                                                        startIndex = state.resumeEpisodeIndex,
                                                    ),
                                                )
                                            }
                                        },
                                        enabled = deadReason == null,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Icon(
                                            imageVector = if (selectedGroup.playable) {
                                                Icons.Rounded.PlayArrow
                                            } else {
                                                Icons.Outlined.OpenInBrowser
                                            },
                                            contentDescription = null,
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = ctaText,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    val summary = state.historyEntry?.summary().orEmpty()
                    if (summary.isNotEmpty()) {
                        item(key = "history_summary") {
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = summary,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.padding(12.dp),
                                )
                            }
                        }
                    }

                    if (details.description.isNotBlank()) {
                        item(key = "description") {
                            Card(
                                onClick = { expandDescription = !expandDescription },
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .animateContentSize(),
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text(
                                        text = details.description,
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = if (expandDescription) Int.MAX_VALUE else 4,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (!expandDescription && details.description.length > 180) {
                                        Text(
                                            text = "Показати повністю",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.padding(top = 4.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (details.fields.isNotEmpty()) {
                        item(key = "fields") {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                for (field in details.fields) {
                                    Row(modifier = Modifier.fillMaxWidth()) {
                                        Text(
                                            text = "${field.name}: ",
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        Text(
                                            text = field.value,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (details.yearLink != null || details.genreLinks.isNotEmpty()) {
                        item(key = "clickable_links") {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                details.yearLink?.let { year ->
                                    AssistChip(
                                        onClick = { onOpenYear(year) },
                                        label = { Text(year.name) },
                                    )
                                }
                                details.genreLinks.forEach { genre ->
                                    AssistChip(
                                        onClick = { onOpenGenre(genre) },
                                        label = { Text(genre.name) },
                                    )
                                }
                            }
                        }
                    }

                    details.trailer?.let { trailer ->
                        item(key = "trailer") {
                            TrailerCard(
                                trailer = trailer,
                                onClick = { openInBrowser(context, trailer.url) },
                            )
                        }
                    }

                    if (details.screenshots.isNotEmpty()) {
                        item(key = "screenshots") {
                            ScreenshotsSection(
                                screenshots = details.screenshots,
                                onOpenScreenshot = { idx -> activeScreenshotIndex = idx },
                            )
                        }
                    }

                    if (details.franchise.size > 1) {
                        item(key = "franchise") {
                            FranchiseSection(
                                items = details.franchise,
                                currentNewsId = details.newsId,
                                currentUrl = state.url,
                                historyByUrl = historyByUrl,
                                onSelect = { item -> onOpenAnime(item.url, item.title, item.posterUrl) },
                                onShowAll = { showFranchiseSheet = true },
                            )
                        }
                    }

                    if (state.groups.isNotEmpty() && selectedGroup != null) {
                        item(key = "group_picker") {
                            OutlinedCard(
                                onClick = { showGroupSheet = true },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Tune,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Варіант перегляду (${state.groups.size})",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        Text(
                                            text = selectedGroup.label,
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Icon(
                                        imageVector = Icons.Outlined.ExpandMore,
                                        contentDescription = "Обрати варіант",
                                    )
                                }
                            }
                        }

                        if (deadReason != null) {
                            item(key = "dead_warning") {
                                Card(
                                    colors = CardDefaults.cardColors(
                                        containerColor = MaterialTheme.colorScheme.errorContainer,
                                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                                    ),
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(12.dp),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(Icons.Outlined.WarningAmber, contentDescription = null)
                                        Text(
                                            text = "${selectedGroup.player}: $deadReason. Оберіть інший плеєр.",
                                            style = MaterialTheme.typography.bodyMedium,
                                        )
                                    }
                                }
                            }
                        } else if (!selectedGroup.playable) {
                            item(key = "browser_hint") {
                                Card(
                                    colors = CardDefaults.cardColors(
                                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                    ),
                                ) {
                                    Text(
                                        text = "Плеєр ${selectedGroup.player} не підтримується напряму — натискання на серію відкриє її у браузері.",
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.padding(12.dp),
                                    )
                                }
                            }
                        }

                        val totalEpisodes = selectedGroup.episodes.size
                        val chunkSize = 50
                        val chunkCount = (totalEpisodes + chunkSize - 1) / chunkSize
                        val activeChunk = if (totalEpisodes <= chunkSize) {
                            0
                        } else {
                            val fallbackChunk = (state.resumeEpisodeIndex / chunkSize).coerceIn(0, (chunkCount - 1).coerceAtLeast(0))
                            if (selectedChunk in 0 until chunkCount) selectedChunk else fallbackChunk
                        }

                        item(key = "episodes_header") {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "Серії ($totalEpisodes)",
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                if (totalEpisodes > 1) {
                                    TextButton(onClick = { reverseOrder = !reverseOrder }) {
                                        Icon(Icons.Outlined.SwapVert, contentDescription = null)
                                        Spacer(Modifier.width(4.dp))
                                        Text(if (reverseOrder) "Новіші" else "Старіші")
                                    }
                                }
                            }
                        }

                        if (chunkCount > 1) {
                            item(key = "episode_chunks") {
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    itemsIndexed((0 until chunkCount).toList()) { chunkIdx, _ ->
                                        val start = chunkIdx * chunkSize + 1
                                        val end = minOf((chunkIdx + 1) * chunkSize, totalEpisodes)
                                        FilterChip(
                                            selected = activeChunk == chunkIdx,
                                            onClick = { selectedChunk = chunkIdx },
                                            label = { Text("$start–$end") },
                                        )
                                    }
                                }
                            }
                        }

                        val rangeStart = activeChunk * chunkSize
                        val rangeEnd = minOf(rangeStart + chunkSize, totalEpisodes)
                        val indexedEpisodes = (rangeStart until rangeEnd)
                            .map { idx -> idx to selectedGroup.episodes[idx] }
                            .let { list -> if (reverseOrder) list.reversed() else list }

                        itemsIndexed(
                            items = indexedEpisodes,
                            key = { _, (origIdx, ep) -> "${selectedGroup.label}_${origIdx}_${ep.url}" },
                        ) { _, (index, episode) ->
                            EpisodeRow(
                                episode = episode,
                                historyEntry = state.historyEntry,
                                playable = selectedGroup.playable,
                                dead = deadReason != null,
                                canMarkPrevious = index > 0,
                                onPlayClick = {
                                    if (!selectedGroup.playable) {
                                        openInBrowser(context, episode.url)
                                    } else if (useExternalPlayer) {
                                        launchExternal(episode)
                                    } else {
                                        onPlay(
                                            PlaybackRequest(
                                                animeUrl = state.url,
                                                animeTitle = state.title,
                                                posterUrl = state.posterUrl,
                                                groupPath = selectedGroup.path,
                                                episodes = selectedGroup.episodes,
                                                startIndex = index,
                                            ),
                                        )
                                    }
                                },
                                onOpenExternal = { launchExternal(episode) },
                                onMarkPreviousWatched = { viewModel.markPreviousWatched(index) },
                                onToggleWatched = { viewModel.toggleEpisodeWatched(episode) },
                                onOpenBrowser = { openInBrowser(context, episode.url) },
                            )
                        }
                    } else if (!state.isLoading) {
                        item(key = "no_episodes") {
                            Text(
                                text = "Серії на сайті відсутні",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }

    if (showGroupSheet && state.groups.isNotEmpty()) {
        GroupPickerSheet(
            groups = state.groups,
            selectedIndex = state.selectedGroupIndex,
            onSelect = { idx ->
                showGroupSheet = false
                viewModel.selectGroup(idx)
            },
            onDismiss = { showGroupSheet = false },
        )
    }

    val franchise = state.details?.franchise.orEmpty()
    if (showFranchiseSheet && franchise.size > 1) {
        FranchisePickerSheet(
            items = franchise,
            currentNewsId = state.details?.newsId,
            currentUrl = state.url,
            historyByUrl = historyByUrl,
            onSelect = { item ->
                showFranchiseSheet = false
                if (!isCurrentFranchiseItem(item, state.details?.newsId, state.url)) {
                    onOpenAnime(item.url, item.title, item.posterUrl)
                }
            },
            onDismiss = { showFranchiseSheet = false },
        )
    }

    if (showBookmarkSheet) {
        BookmarkPickerSheet(
            current = state.bookmark?.status,
            onSelect = { status ->
                showBookmarkSheet = false
                viewModel.setBookmarkStatus(status)
            },
            onDismiss = { showBookmarkSheet = false },
        )
    }

    val screenshots = state.details?.screenshots.orEmpty()
    val shotIdx = activeScreenshotIndex
    if (shotIdx != null && shotIdx in screenshots.indices) {
        ScreenshotViewerDialog(
            screenshots = screenshots,
            initialIndex = shotIdx,
            onDismiss = { activeScreenshotIndex = null },
        )
    }

    state.resolvingExternalEpisode?.let { epTitle ->
        AlertDialog(
            onDismissRequest = {},
            confirmButton = {},
            title = { Text("Підготовка відео") },
            text = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(28.dp))
                    Text(
                        text = "Отримую посилання: $epTitle…",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            },
        )
    }
}

private fun isCurrentFranchiseItem(
    item: FranchiseItem,
    currentNewsId: String?,
    currentUrl: String,
): Boolean = (item.newsId != null && item.newsId == currentNewsId) || item.url == currentUrl

@Composable
private fun FranchiseSection(
    items: List<FranchiseItem>,
    currentNewsId: String?,
    currentUrl: String,
    historyByUrl: Map<String, HistoryEntry>,
    onSelect: (FranchiseItem) -> Unit,
    onShowAll: () -> Unit,
) {
    val rowState = rememberLazyListState()
    val currentIdx = remember(items, currentNewsId, currentUrl) {
        items.indexOfFirst { isCurrentFranchiseItem(it, currentNewsId, currentUrl) }
    }
    LaunchedEffect(items, currentIdx) {
        if (currentIdx > 0) {
            rowState.scrollToItem(currentIdx)
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "Сезони та частини (${items.size})",
                style = MaterialTheme.typography.titleMedium,
            )
            if (items.size > 3) {
                TextButton(onClick = onShowAll) {
                    Text("Усі")
                }
            }
        }
        LazyRow(
            state = rowState,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            itemsIndexed(items, key = { idx, item -> "${idx}_${item.url}" }) { idx, item ->
                val isCurrent = isCurrentFranchiseItem(item, currentNewsId, currentUrl)
                val historyEntry = historyByUrl[item.url]
                OutlinedCard(
                    onClick = { if (!isCurrent) onSelect(item) },
                    border = if (isCurrent) {
                        BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                    } else {
                        CardDefaults.outlinedCardBorder()
                    },
                    colors = CardDefaults.outlinedCardColors(
                        containerColor = if (isCurrent) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                        } else {
                            MaterialTheme.colorScheme.surface
                        },
                    ),
                    modifier = Modifier.width(256.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        PosterImage(
                            url = item.posterUrl,
                            contentDescription = item.title,
                            modifier = Modifier
                                .width(56.dp)
                                .aspectRatio(2f / 3f),
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                MetaBadge(
                                    text = "#${idx + 1}",
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                if (isCurrent) {
                                    MetaBadge(
                                        text = "Зараз",
                                        containerColor = MaterialTheme.colorScheme.primary,
                                        contentColor = MaterialTheme.colorScheme.onPrimary,
                                    )
                                } else {
                                    item.dubSub?.let { MetaBadge(text = it) }
                                }
                            }
                            Text(
                                text = item.title,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val metaLine = listOfNotNull(
                                item.year,
                                item.episodes?.substringBefore(" ("),
                            ).joinToString(" · ")
                            if (metaLine.isNotEmpty()) {
                                Text(
                                    text = metaLine,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (historyEntry != null) {
                                Text(
                                    text = historyEntry.progress(),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FranchisePickerSheet(
    items: List<FranchiseItem>,
    currentNewsId: String?,
    currentUrl: String,
    historyByUrl: Map<String, HistoryEntry>,
    onSelect: (FranchiseItem) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
        ) {
            Text(
                text = "Сезони та частини (${items.size})",
                style = MaterialTheme.typography.titleLarge,
            )
            Spacer(Modifier.height(10.dp))
            LazyColumn(
                modifier = Modifier.height(440.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 28.dp),
            ) {
                itemsIndexed(items, key = { idx, item -> "${idx}_${item.url}" }) { idx, item ->
                    val isCurrent = isCurrentFranchiseItem(item, currentNewsId, currentUrl)
                    val historyEntry = historyByUrl[item.url]
                    Surface(
                        onClick = { onSelect(item) },
                        color = if (isCurrent) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            PosterImage(
                                url = item.posterUrl,
                                contentDescription = item.title,
                                modifier = Modifier
                                    .width(48.dp)
                                    .aspectRatio(2f / 3f),
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "#${idx + 1}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    if (isCurrent) {
                                        MetaBadge(
                                            text = "Зараз",
                                            containerColor = MaterialTheme.colorScheme.primary,
                                            contentColor = MaterialTheme.colorScheme.onPrimary,
                                        )
                                    }
                                    item.dubSub?.let { MetaBadge(text = it) }
                                }
                                Text(
                                    text = item.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                val meta = listOfNotNull(
                                    item.year,
                                    item.episodes?.substringBefore(" ("),
                                    historyEntry?.progress(),
                                ).joinToString(" · ")
                                if (meta.isNotEmpty()) {
                                    Text(
                                        text = meta,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            if (isCurrent) {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = "Поточний",
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EpisodeRow(
    episode: Episode,
    historyEntry: HistoryEntry?,
    playable: Boolean,
    dead: Boolean,
    canMarkPrevious: Boolean,
    onPlayClick: () -> Unit,
    onOpenExternal: () -> Unit,
    onMarkPreviousWatched: () -> Unit,
    onToggleWatched: () -> Unit,
    onOpenBrowser: () -> Unit,
) {
    val watched = historyEntry?.isWatched(episode) == true
    val inProgress = historyEntry?.inProgress(episode) == true
    val pos = if (inProgress) historyEntry?.resume?.position else null
    val dur = if (inProgress) historyEntry?.resume?.duration else null
    var menuExpanded by remember { mutableStateOf(false) }

    Surface(
        onClick = onPlayClick,
        enabled = !dead,
        shape = MaterialTheme.shapes.small,
        tonalElevation = if (inProgress) 3.dp else 1.dp,
        color = when {
            dead -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
            inProgress -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
            else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
        },
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = when {
                        watched -> Icons.Rounded.CheckCircle
                        inProgress || playable -> Icons.Outlined.PlayArrow
                        else -> Icons.Outlined.OpenInBrowser
                    },
                    contentDescription = null,
                    tint = when {
                        watched || inProgress -> MaterialTheme.colorScheme.primary
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = episode.title,
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (dead) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (pos != null) {
                        val durStr = dur?.let { " / ${HistoryStore.clock(it)}" }.orEmpty()
                        Text(
                            text = "Зупинено на ${HistoryStore.clock(pos)}$durStr",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                Box {
                    IconButton(onClick = { menuExpanded = true }) {
                        Icon(
                            imageVector = Icons.Outlined.MoreVert,
                            contentDescription = "Дії з серією",
                        )
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                    ) {
                        if (playable && !dead) {
                            DropdownMenuItem(
                                text = { Text("Відкрити в сторонньому плеєрі") },
                                leadingIcon = {
                                    Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null)
                                },
                                onClick = {
                                    menuExpanded = false
                                    onOpenExternal()
                                },
                            )
                        }
                        DropdownMenuItem(
                            text = {
                                Text(if (watched) "Зняти позначку перегляду" else "Позначити переглянутою")
                            },
                            leadingIcon = { Icon(Icons.Outlined.CheckCircle, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onToggleWatched()
                            },
                        )
                        if (canMarkPrevious) {
                            DropdownMenuItem(
                                text = { Text("Позначити попередні переглянутими") },
                                leadingIcon = { Icon(Icons.Outlined.DoneAll, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    onMarkPreviousWatched()
                                },
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Відкрити серію в браузері") },
                            leadingIcon = { Icon(Icons.Outlined.OpenInBrowser, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onOpenBrowser()
                            },
                        )
                    }
                }
            }
            if (pos != null && dur != null && dur > 0.0) {
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { (pos / dur).toFloat().coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GroupPickerSheet(
    groups: List<Group>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
        ) {
            Text(
                text = "Варіанти серій",
                style = MaterialTheme.typography.titleLarge,
            )
            Spacer(Modifier.height(10.dp))
            LazyColumn(
                modifier = Modifier.height(420.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 28.dp),
            ) {
                itemsIndexed(groups) { idx, group ->
                    val isSelected = idx == selectedIndex
                    val dead = group.deadReason != null
                    Surface(
                        onClick = { onSelect(idx) },
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = group.label,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                )
                                Text(
                                    text = buildString {
                                        append("${group.episodes.size} сер.")
                                        if (dead) append(" · не працює")
                                        else if (!group.playable) append(" · у браузері")
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (dead) {
                                        MaterialTheme.colorScheme.error
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                )
                            }
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = "Обрано",
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TrailerCard(
    trailer: Trailer,
    onClick: () -> Unit,
) {
    OutlinedCard(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column {
            if (!trailer.thumbnailUrl.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f),
                    contentAlignment = Alignment.Center,
                ) {
                    AsyncImage(
                        model = trailer.thumbnailUrl,
                        contentDescription = "Трейлер",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    Surface(
                        color = Color.Black.copy(alpha = 0.65f),
                        shape = CircleShape,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = "Переглянути трейлер",
                            tint = Color.White,
                            modifier = Modifier
                                .padding(12.dp)
                                .size(32.dp),
                        )
                    }
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.PlayArrow,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = "Дивитися трейлер (YouTube)",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    imageVector = Icons.Outlined.OpenInBrowser,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ScreenshotsSection(
    screenshots: List<Screenshot>,
    onOpenScreenshot: (Int) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "Кадри (${screenshots.size})",
            style = MaterialTheme.typography.titleMedium,
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            itemsIndexed(screenshots, key = { idx, item -> "${idx}_${item.fullUrl}" }) { idx, shot ->
                Surface(
                    onClick = { onOpenScreenshot(idx) },
                    shape = RoundedCornerShape(12.dp),
                    tonalElevation = 2.dp,
                ) {
                    AsyncImage(
                        model = shot.thumbUrl,
                        contentDescription = "Кадр ${idx + 1}",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .width(184.dp)
                            .aspectRatio(16f / 9f)
                            .clip(RoundedCornerShape(12.dp)),
                    )
                }
            }
        }
    }
}

@Composable
private fun ScreenshotViewerDialog(
    screenshots: List<Screenshot>,
    initialIndex: Int,
    onDismiss: () -> Unit,
) {
    val pagerState = rememberPagerState(initialPage = initialIndex) { screenshots.size }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black),
        ) {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize(),
            ) { page ->
                AsyncImage(
                    model = screenshots[page].fullUrl,
                    contentDescription = "Кадр ${page + 1}",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .padding(horizontal = 16.dp, vertical = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Surface(
                    color = Color.Black.copy(alpha = 0.6f),
                    contentColor = Color.White,
                    shape = RoundedCornerShape(16.dp),
                ) {
                    Text(
                        text = "${pagerState.currentPage + 1} / ${screenshots.size}",
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Outlined.Close, contentDescription = "Закрити", tint = Color.White)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BookmarkPickerSheet(
    current: BookmarkStatus?,
    onSelect: (BookmarkStatus?) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "Закладки",
                style = MaterialTheme.typography.titleLarge,
            )
            Spacer(Modifier.height(4.dp))
            BookmarkStatus.entries.forEach { status ->
                val isSelected = status == current
                Surface(
                    onClick = { onSelect(status) },
                    color = if (isSelected) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = status.label,
                            style = MaterialTheme.typography.titleSmall,
                        )
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = "Обрано",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }
            if (current != null) {
                TextButton(
                    onClick = { onSelect(null) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Вилучити із закладок", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}
