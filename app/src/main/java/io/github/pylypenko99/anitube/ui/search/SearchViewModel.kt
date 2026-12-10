package io.github.pylypenko99.anitube.ui.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.pylypenko99.anitube.data.Card
import io.github.pylypenko99.anitube.data.CatalogSource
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

data class SearchUiState(
    val query: String = "",
    val submittedQuery: String? = null,
    val cards: List<Card> = emptyList(),
    val found: Int? = null,
    val notice: String? = null,
    val nextPage: NextPage? = null,
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val error: String? = null,
)

class SearchViewModel(
    private val siteClient: SiteClient,
) : ViewModel() {
    private val _state = MutableStateFlow(SearchUiState())
    val state: StateFlow<SearchUiState> = _state.asStateFlow()

    private val seenUrls = HashSet<String>()
    private var activeJob: Job? = null

    fun onQueryChange(value: String) {
        _state.update { it.copy(query = value) }
    }

    fun submit() {
        val q = _state.value.query.trim()
        if (q.isEmpty()) return
        search(q)
    }

    fun submitQuery(query: String) {
        val q = query.trim()
        if (q.isEmpty()) return
        search(q)
    }

    fun clear() {
        activeJob?.cancel()
        seenUrls.clear()
        _state.value = SearchUiState()
    }

    fun retry() {
        val q = _state.value.submittedQuery ?: _state.value.query.trim()
        if (q.isNotEmpty()) search(q)
    }

    private fun search(query: String) {
        activeJob?.cancel()
        activeJob = viewModelScope.launch {
            seenUrls.clear()
            _state.update {
                it.copy(
                    query = query,
                    submittedQuery = query,
                    cards = emptyList(),
                    found = null,
                    notice = null,
                    nextPage = null,
                    isLoading = true,
                    isLoadingMore = false,
                    error = null,
                )
            }
            try {
                val source = CatalogSource.Search(query)
                val page = siteClient.listing(source.firstPage())
                val unique = page.cards.filter { seenUrls.add(it.url) }
                _state.update {
                    it.copy(
                        cards = unique,
                        found = page.found,
                        notice = page.notice,
                        nextPage = page.next,
                        isLoading = false,
                        error = null,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        isLoading = false,
                        error = (e as? SiteException)?.message ?: "Не вдалося виконати пошук",
                    )
                }
            }
        }
    }

    fun loadMore() {
        val current = _state.value
        val q = current.submittedQuery ?: return
        val next = current.nextPage ?: return
        if (current.isLoading || current.isLoadingMore) return
        val pageRef = CatalogSource.Search(q).page(next) ?: return

        viewModelScope.launch {
            _state.update { it.copy(isLoadingMore = true, error = null) }
            try {
                val page = siteClient.listing(pageRef)
                val newCards = page.cards.filter { seenUrls.add(it.url) }
                _state.update {
                    it.copy(
                        cards = it.cards + newCards,
                        nextPage = page.next,
                        isLoadingMore = false,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        isLoadingMore = false,
                        error = (e as? SiteException)?.message ?: "Не вдалося завантажити наступну сторінку",
                    )
                }
            }
        }
    }
}
