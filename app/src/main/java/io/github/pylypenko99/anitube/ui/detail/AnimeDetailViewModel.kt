package io.github.pylypenko99.anitube.ui.detail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.pylypenko99.anitube.data.BookmarkEntry
import io.github.pylypenko99.anitube.data.BookmarkStatus
import io.github.pylypenko99.anitube.data.BookmarkStore
import io.github.pylypenko99.anitube.data.Details
import io.github.pylypenko99.anitube.data.Episode
import io.github.pylypenko99.anitube.data.Group
import io.github.pylypenko99.anitube.data.HistoryEntry
import io.github.pylypenko99.anitube.data.HistoryStore
import io.github.pylypenko99.anitube.data.SiteClient
import io.github.pylypenko99.anitube.data.SiteException
import io.github.pylypenko99.anitube.data.Stream
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AnimeDetailUiState(
    val url: String,
    val title: String,
    val posterUrl: String?,
    val details: Details? = null,
    val groups: List<Group> = emptyList(),
    val selectedGroupIndex: Int = 0,
    val resumeEpisodeIndex: Int = 0,
    val historyEntry: HistoryEntry? = null,
    val bookmark: BookmarkEntry? = null,
    val isLoading: Boolean = true,
    val error: String? = null,
    val resolvingExternalEpisode: String? = null,
    val transientMessage: String? = null,
) {
    val selectedGroup: Group?
        get() = groups.getOrNull(selectedGroupIndex)
}

class AnimeDetailViewModel(
    private val url: String,
    initialTitle: String,
    initialPosterUrl: String?,
    private val siteClient: SiteClient,
    private val historyStore: HistoryStore,
    private val bookmarkStore: BookmarkStore,
) : ViewModel() {

    private data class LoadState(
        val details: Details? = null,
        val groups: List<Group> = emptyList(),
        val selectedGroupIndex: Int? = null,
        val isLoading: Boolean = true,
        val error: String? = null,
        val resolvingExternalEpisode: String? = null,
        val transientMessage: String? = null,
    )

    private val loadState = MutableStateFlow(LoadState())
    private val entryFlow = historyStore.entries.map { list -> list.firstOrNull { it.url == url } }
    private val bookmarkFlow = bookmarkStore.entries.map { list -> list.firstOrNull { it.url == url } }

    val state: StateFlow<AnimeDetailUiState> = combine(loadState, entryFlow, bookmarkFlow) { loaded, entry, bookmark ->
        val groups = loaded.groups
        val groupIdx = (loaded.selectedGroupIndex ?: defaultGroupIndex(groups, entry))
            .coerceIn(0, (groups.size - 1).coerceAtLeast(0))
        val selectedGroup = groups.getOrNull(groupIdx)
        val resumeLoc = entry?.resumeIn(groups)
        val epIdx = if (resumeLoc != null && resumeLoc.groupIndex == groupIdx && selectedGroup != null) {
            resumeLoc.episodeIndex.coerceIn(0, (selectedGroup.episodes.size - 1).coerceAtLeast(0))
        } else {
            0
        }
        AnimeDetailUiState(
            url = url,
            title = loaded.details?.title?.takeIf { it.isNotEmpty() } ?: initialTitle,
            posterUrl = loaded.details?.posterUrl ?: initialPosterUrl,
            details = loaded.details,
            groups = groups,
            selectedGroupIndex = groupIdx,
            resumeEpisodeIndex = epIdx,
            historyEntry = entry,
            bookmark = bookmark,
            isLoading = loaded.isLoading,
            error = loaded.error,
            resolvingExternalEpisode = loaded.resolvingExternalEpisode,
            transientMessage = loaded.transientMessage,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = AnimeDetailUiState(
            url = url,
            title = initialTitle,
            posterUrl = initialPosterUrl,
            historyEntry = historyStore.get(url),
            bookmark = bookmarkStore.get(url),
        ),
    )

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            loadState.update { it.copy(isLoading = true, error = null) }
            try {
                val page = siteClient.anime(url)
                val entry = historyStore.get(url)
                val initialGroup = defaultGroupIndex(page.groups, entry)
                val bestGroup = page.groups.maxByOrNull { it.episodes.size }
                if (bestGroup != null && bestGroup.episodes.isNotEmpty()) {
                    bookmarkStore.updateEpisodeSnapshot(
                        url = url,
                        episodeCount = bestGroup.episodes.size,
                        lastEpisodeTitle = bestGroup.episodes.lastOrNull()?.title,
                    )
                }
                loadState.update {
                    it.copy(
                        details = page.details,
                        groups = page.groups,
                        selectedGroupIndex = it.selectedGroupIndex ?: initialGroup,
                        isLoading = false,
                        error = null,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                loadState.update {
                    it.copy(
                        isLoading = false,
                        error = (e as? SiteException)?.message ?: "Не вдалося завантажити сторінку аніме",
                    )
                }
            }
        }
    }

    fun selectGroup(index: Int) {
        loadState.update { it.copy(selectedGroupIndex = index) }
    }

    fun toggleEpisodeWatched(episode: Episode) {
        val current = state.value
        val group = current.selectedGroup ?: return
        historyStore.toggleWatched(
            animeUrl = url,
            title = current.title,
            posterUrl = current.posterUrl,
            groupPath = group.path,
            episode = episode,
            total = group.episodes.size,
        )
    }

    fun markPreviousWatched(episodeIndex: Int) {
        val current = state.value
        val group = current.selectedGroup ?: return
        historyStore.markPreviousWatched(
            animeUrl = url,
            title = current.title,
            posterUrl = current.posterUrl,
            groupPath = group.path,
            episodes = group.episodes,
            upToIndexExclusive = episodeIndex,
        )
    }

    fun setBookmarkStatus(status: BookmarkStatus?) {
        val current = state.value
        if (status == null) {
            bookmarkStore.remove(url)
            return
        }
        val bestGroup = current.groups.maxByOrNull { it.episodes.size }
        bookmarkStore.setStatus(
            url = url,
            title = current.title,
            posterUrl = current.posterUrl,
            status = status,
            episodeCount = bestGroup?.episodes?.size,
            lastEpisodeTitle = bestGroup?.episodes?.lastOrNull()?.title,
        )
    }

    fun resolveForExternalPlayer(
        episode: Episode,
        onResolved: (Stream, String) -> Unit,
    ) {
        val current = state.value
        val group = current.selectedGroup ?: return
        viewModelScope.launch {
            loadState.update { it.copy(resolvingExternalEpisode = episode.title, transientMessage = null) }
            try {
                historyStore.started(
                    animeUrl = url,
                    title = current.title,
                    posterUrl = current.posterUrl,
                    groupPath = group.path,
                    episode = episode,
                    total = group.episodes.size,
                )
                val stream = siteClient.stream(episode.url)
                loadState.update { it.copy(resolvingExternalEpisode = null) }
                onResolved(stream, "${current.title} — ${episode.title}")
            } catch (e: CancellationException) {
                loadState.update { it.copy(resolvingExternalEpisode = null) }
                throw e
            } catch (e: Exception) {
                val msg = (e as? SiteException)?.message ?: "Не вдалося отримати відео"
                loadState.update { it.copy(resolvingExternalEpisode = null, transientMessage = msg) }
            }
        }
    }

    fun showTransientMessage(message: String) {
        loadState.update { it.copy(transientMessage = message) }
    }

    fun clearTransientMessage() {
        loadState.update { it.copy(transientMessage = null) }
    }

    private fun defaultGroupIndex(groups: List<Group>, entry: HistoryEntry?): Int {
        if (groups.isEmpty()) return 0
        entry?.resumeIn(groups)?.let { return it.groupIndex }
        val playableIdx = groups.indexOfFirst { it.playable }
        return if (playableIdx >= 0) playableIdx else 0
    }
}
