package io.github.pylypenko99.anitube.ui.catalog

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.pylypenko99.anitube.data.Card
import io.github.pylypenko99.anitube.data.CatalogSource
import io.github.pylypenko99.anitube.data.Link
import io.github.pylypenko99.anitube.data.NextPage
import io.github.pylypenko99.anitube.data.SiteClient
import io.github.pylypenko99.anitube.data.SiteException
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class CatalogUiState(
    val source: CatalogSource = CatalogSource.Latest,
    val cards: List<Card> = emptyList(),
    val genres: List<Link> = emptyList(),
    val years: List<Link> = emptyList(),
    val nextPage: NextPage? = null,
    val pagesLoaded: Int = 0,
    val lastPage: Int? = null,
    val notice: String? = null,
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val isLoadingMore: Boolean = false,
    val error: String? = null,
)

class CatalogViewModel(
    private val siteClient: SiteClient,
) : ViewModel() {
    private val _state = MutableStateFlow(CatalogUiState())
    val state: StateFlow<CatalogUiState> = _state.asStateFlow()

    private val seenUrls = HashSet<String>()
    private var activeJob: Job? = null

    init {
        load(CatalogSource.Latest, isRefresh = false)
    }

    fun selectSource(source: CatalogSource) {
        load(source, isRefresh = false)
    }

    fun refresh() {
        load(_state.value.source, isRefresh = true)
    }

    fun loadMore() {
        val current = _state.value
        val next = current.nextPage ?: return
        if (current.isLoading || current.isLoadingMore || current.isRefreshing) return
        val pageRef = current.source.page(next) ?: return

        viewModelScope.launch {
            _state.update { it.copy(isLoadingMore = true, error = null) }
            try {
                val page = siteClient.listing(pageRef)
                val newCards = page.cards.filter { seenUrls.add(it.url) }
                _state.update { state ->
                    state.copy(
                        cards = state.cards + newCards,
                        nextPage = page.next,
                        pagesLoaded = state.pagesLoaded + 1,
                        lastPage = page.lastPage ?: state.lastPage,
                        genres = if (page.genres.isNotEmpty()) page.genres else state.genres,
                        years = if (page.years.isNotEmpty()) page.years else state.years,
                        isLoadingMore = false,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        isLoadingMore = false,
                        error = (e as? SiteException)?.message ?: "Не вдалося завантажити сторінку",
                    )
                }
            }
        }
    }

    private fun load(source: CatalogSource, isRefresh: Boolean) {
        activeJob?.cancel()
        activeJob = viewModelScope.launch {
            if (!isRefresh) {
                seenUrls.clear()
                _state.update {
                    it.copy(
                        source = source,
                        cards = emptyList(),
                        nextPage = null,
                        pagesLoaded = 0,
                        lastPage = null,
                        notice = null,
                        isLoading = true,
                        isRefreshing = false,
                        isLoadingMore = false,
                        error = null,
                    )
                }
            } else {
                _state.update { it.copy(isRefreshing = true, error = null) }
            }

            try {
                val page = siteClient.listing(source.firstPage())
                seenUrls.clear()
                val unique = page.cards.filter { seenUrls.add(it.url) }
                _state.update { state ->
                    state.copy(
                        source = source,
                        cards = unique,
                        nextPage = page.next,
                        pagesLoaded = 1,
                        lastPage = page.lastPage,
                        notice = page.notice,
                        genres = if (page.genres.isNotEmpty()) page.genres else state.genres,
                        years = if (page.years.isNotEmpty()) page.years else state.years,
                        isLoading = false,
                        isRefreshing = false,
                        isLoadingMore = false,
                        error = null,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        isLoading = false,
                        isRefreshing = false,
                        error = (e as? SiteException)?.message ?: "Не вдалося завантажити каталог",
                    )
                }
            }
        }
    }
}
