package io.github.pylypenko99.anitube.ui.catalog

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.NewReleases
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.ViewAgenda
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.pylypenko99.anitube.data.Card
import io.github.pylypenko99.anitube.data.CatalogLayout
import io.github.pylypenko99.anitube.data.CatalogSource
import io.github.pylypenko99.anitube.data.HistoryEntry
import io.github.pylypenko99.anitube.data.Link
import io.github.pylypenko99.anitube.data.Session
import io.github.pylypenko99.anitube.ui.AnimeCardItem
import io.github.pylypenko99.anitube.ui.AnimeGridCardItem
import io.github.pylypenko99.anitube.ui.EmptyState
import io.github.pylypenko99.anitube.ui.ErrorState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CatalogScreen(
    viewModel: CatalogViewModel,
    historyEntries: List<HistoryEntry>,
    session: Session?,
    catalogLayout: CatalogLayout,
    onToggleLayout: () -> Unit,
    onOpenAnime: (Card) -> Unit,
    onOpenAccount: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val historyByUrl = remember(historyEntries) { historyEntries.associateBy { it.url } }
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    val listState = rememberLazyListState()
    val gridState = rememberLazyGridState()

    var showGenresSheet by rememberSaveable { mutableStateOf(false) }
    var showYearsSheet by rememberSaveable { mutableStateOf(false) }

    val shouldLoadMore by remember(catalogLayout) {
        derivedStateOf {
            val layoutInfo = if (catalogLayout == CatalogLayout.GRID) {
                val total = gridState.layoutInfo.totalItemsCount
                val lastVisible = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                total > 0 && lastVisible >= total - 4
            } else {
                val total = listState.layoutInfo.totalItemsCount
                val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                total > 0 && lastVisible >= total - 4
            }
            layoutInfo
        }
    }

    LaunchedEffect(shouldLoadMore, state.nextPage, state.isLoadingMore) {
        if (shouldLoadMore && state.nextPage != null && !state.isLoadingMore && !state.isLoading) {
            viewModel.loadMore()
        }
    }

    Scaffold(
        modifier = modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = state.source.title(),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (state.lastPage != null && state.pagesLoaded > 0) {
                            Text(
                                text = "Стор. ${state.pagesLoaded} з ${state.lastPage}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                },
                actions = {
                    IconButton(onClick = onToggleLayout) {
                        Icon(
                            imageVector = if (catalogLayout == CatalogLayout.GRID) {
                                Icons.Outlined.ViewAgenda
                            } else {
                                Icons.Outlined.GridView
                            },
                            contentDescription = if (catalogLayout == CatalogLayout.GRID) "Список" else "Сітка",
                        )
                    }
                    IconButton(onClick = onOpenAccount) {
                        BadgedBox(
                            badge = {
                                if (session != null) {
                                    Badge(containerColor = MaterialTheme.colorScheme.primary)
                                }
                            },
                        ) {
                            Icon(
                                imageVector = if (session != null) {
                                    Icons.Filled.AccountCircle
                                } else {
                                    Icons.Outlined.AccountCircle
                                },
                                contentDescription = "Акаунт і налаштування",
                            )
                        }
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            FilterChipsRow(
                source = state.source,
                hasGenres = state.genres.isNotEmpty(),
                hasYears = state.years.isNotEmpty(),
                onSelectLatest = { viewModel.selectSource(CatalogSource.Latest) },
                onOpenGenres = { showGenresSheet = true },
                onOpenYears = { showYearsSheet = true },
            )

            PullToRefreshBox(
                isRefreshing = state.isRefreshing,
                onRefresh = viewModel::refresh,
                modifier = Modifier.fillMaxSize(),
            ) {
                when {
                    state.isLoading && state.cards.isEmpty() -> {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    }
                    state.error != null && state.cards.isEmpty() -> {
                        ErrorState(
                            message = state.error!!,
                            onRetry = viewModel::refresh,
                        )
                    }
                    state.cards.isEmpty() -> {
                        EmptyState(
                            icon = Icons.Outlined.Movie,
                            title = "Нічого не знайдено",
                            subtitle = state.notice,
                        )
                    }
                    catalogLayout == CatalogLayout.GRID -> {
                        LazyVerticalGrid(
                            state = gridState,
                            columns = GridCells.Adaptive(minSize = 156.dp),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            state.notice?.let { notice ->
                                item(key = "notice", span = { GridItemSpan(maxLineSpan) }) {
                                    Card(
                                        colors = CardDefaults.cardColors(
                                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                        ),
                                    ) {
                                        Text(
                                            text = notice,
                                            style = MaterialTheme.typography.bodyMedium,
                                            modifier = Modifier.padding(12.dp),
                                        )
                                    }
                                }
                            }
                            items(
                                items = state.cards,
                                key = { it.url },
                            ) { card ->
                                AnimeGridCardItem(
                                    card = card,
                                    historyEntry = historyByUrl[card.url],
                                    onClick = { onOpenAnime(card) },
                                )
                            }
                            if (state.isLoadingMore) {
                                item(key = "loading_more", span = { GridItemSpan(maxLineSpan) }) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(16.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        CircularProgressIndicator(modifier = Modifier.size(28.dp))
                                    }
                                }
                            } else if (state.error != null) {
                                item(key = "load_more_error", span = { GridItemSpan(maxLineSpan) }) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(8.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = state.error!!,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.weight(1f),
                                        )
                                        TextButton(onClick = viewModel::loadMore) {
                                            Text("Повторити")
                                        }
                                    }
                                }
                            }
                        }
                    }
                    else -> {
                        LazyColumn(
                            state = listState,
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            state.notice?.let { notice ->
                                item(key = "notice") {
                                    Card(
                                        colors = CardDefaults.cardColors(
                                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                        ),
                                    ) {
                                        Text(
                                            text = notice,
                                            style = MaterialTheme.typography.bodyMedium,
                                            modifier = Modifier.padding(12.dp),
                                        )
                                    }
                                }
                            }
                            items(
                                items = state.cards,
                                key = { it.url },
                            ) { card ->
                                AnimeCardItem(
                                    card = card,
                                    historyEntry = historyByUrl[card.url],
                                    onClick = { onOpenAnime(card) },
                                )
                            }
                            if (state.isLoadingMore) {
                                item(key = "loading_more") {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(16.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        CircularProgressIndicator(modifier = Modifier.size(28.dp))
                                    }
                                }
                            } else if (state.error != null) {
                                item(key = "load_more_error") {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(8.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = state.error!!,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.weight(1f),
                                        )
                                        TextButton(onClick = viewModel::loadMore) {
                                            Text("Повторити")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showGenresSheet) {
        GenresPickerSheet(
            genres = state.genres,
            selectedUrl = (state.source as? CatalogSource.Genre)?.link?.url,
            onSelect = { link ->
                showGenresSheet = false
                viewModel.selectSource(CatalogSource.Genre(link))
            },
            onDismiss = { showGenresSheet = false },
        )
    }

    if (showYearsSheet) {
        YearsPickerSheet(
            years = state.years,
            selectedUrl = (state.source as? CatalogSource.Year)?.link?.url,
            onSelect = { link ->
                showYearsSheet = false
                viewModel.selectSource(CatalogSource.Year(link))
            },
            onDismiss = { showYearsSheet = false },
        )
    }
}

@Composable
private fun FilterChipsRow(
    source: CatalogSource,
    hasGenres: Boolean,
    hasYears: Boolean,
    onSelectLatest: () -> Unit,
    onOpenGenres: () -> Unit,
    onOpenYears: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FilterChip(
            selected = source is CatalogSource.Latest,
            onClick = onSelectLatest,
            label = { Text("Новинки") },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Outlined.NewReleases,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
            },
        )
        val selectedGenre = source as? CatalogSource.Genre
        FilterChip(
            selected = selectedGenre != null,
            onClick = onOpenGenres,
            enabled = hasGenres,
            label = { Text(selectedGenre?.link?.name ?: "Жанри") },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Outlined.Category,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
            },
            trailingIcon = if (selectedGenre != null) {
                {
                    IconButton(
                        onClick = onSelectLatest,
                        modifier = Modifier.size(18.dp),
                    ) {
                        Icon(Icons.Outlined.Close, contentDescription = "Скинути жанр")
                    }
                }
            } else {
                null
            },
        )
        val selectedYear = source as? CatalogSource.Year
        FilterChip(
            selected = selectedYear != null,
            onClick = onOpenYears,
            enabled = hasYears,
            label = { Text(selectedYear?.link?.name ?: "Роки") },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Outlined.CalendarMonth,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
            },
            trailingIcon = if (selectedYear != null) {
                {
                    IconButton(
                        onClick = onSelectLatest,
                        modifier = Modifier.size(18.dp),
                    ) {
                        Icon(Icons.Outlined.Close, contentDescription = "Скинути рік")
                    }
                }
            } else {
                null
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GenresPickerSheet(
    genres: List<Link>,
    selectedUrl: String?,
    onSelect: (Link) -> Unit,
    onDismiss: () -> Unit,
) {
    var filter by rememberSaveable { mutableStateOf("") }
    val filtered = remember(genres, filter) {
        val q = filter.trim()
        if (q.isEmpty()) genres else genres.filter { it.name.contains(q, ignoreCase = true) }
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
        ) {
            Text(
                text = "Жанри",
                style = MaterialTheme.typography.titleLarge,
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = filter,
                onValueChange = { filter = it },
                placeholder = { Text("Фільтр жанрів…") },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                trailingIcon = if (filter.isNotEmpty()) {
                    {
                        IconButton(onClick = { filter = "" }) {
                            Icon(Icons.Outlined.Close, contentDescription = "Очистити")
                        }
                    }
                } else {
                    null
                },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            LazyColumn(
                modifier = Modifier.height(360.dp),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                items(filtered, key = { it.url }) { genre ->
                    val isSelected = genre.url == selectedUrl
                    Surface(
                        onClick = { onSelect(genre) },
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                        } else {
                            MaterialTheme.colorScheme.surface
                        },
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = genre.name,
                            style = MaterialTheme.typography.bodyLarge,
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun YearsPickerSheet(
    years: List<Link>,
    selectedUrl: String?,
    onSelect: (Link) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
        ) {
            Text(
                text = "Рік виходу",
                style = MaterialTheme.typography.titleLarge,
            )
            Spacer(Modifier.height(12.dp))
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 84.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 28.dp),
                modifier = Modifier.height(360.dp),
            ) {
                items(years, key = { it.url }) { year ->
                    val isSelected = year.url == selectedUrl
                    Surface(
                        onClick = { onSelect(year) },
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        },
                        contentColor = if (isSelected) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        shape = MaterialTheme.shapes.small,
                    ) {
                        Box(
                            modifier = Modifier.padding(vertical = 12.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = year.name,
                                style = MaterialTheme.typography.titleSmall,
                            )
                        }
                    }
                }
            }
        }
    }
}
