package io.github.pylypenko99.anitube

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import io.github.pylypenko99.anitube.data.CatalogLayout
import io.github.pylypenko99.anitube.data.CatalogSource
import io.github.pylypenko99.anitube.notifications.EpisodeNotificationScheduler
import io.github.pylypenko99.anitube.player.PlayerActivity
import io.github.pylypenko99.anitube.ui.account.AccountSheet
import io.github.pylypenko99.anitube.ui.account.LoginScreen
import io.github.pylypenko99.anitube.ui.bookmarks.BookmarksScreen
import io.github.pylypenko99.anitube.ui.catalog.CatalogScreen
import io.github.pylypenko99.anitube.ui.catalog.CatalogViewModel
import io.github.pylypenko99.anitube.ui.detail.AnimeDetailScreen
import io.github.pylypenko99.anitube.ui.detail.AnimeDetailViewModel
import io.github.pylypenko99.anitube.ui.history.HistoryScreen
import io.github.pylypenko99.anitube.ui.search.SearchScreen
import io.github.pylypenko99.anitube.ui.search.SearchViewModel
import io.github.pylypenko99.anitube.ui.theme.AniTubeTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

@Serializable
data object CatalogRoute

@Serializable
data object SearchRoute

@Serializable
data object BookmarksRoute

@Serializable
data object HistoryRoute

@Serializable
data class AnimeDetailRoute(
    val url: String,
    val title: String,
    val posterUrl: String? = null,
)

@Serializable
data object LoginRoute

private data class TopTab(
    val route: Any,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
)

class MainActivity : ComponentActivity() {

    private val pendingDeepLink = MutableStateFlow<AnimeDetailRoute?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        extractDeepLink(intent)
        setContent {
            val themeMode by appContainer.preferences.themeMode.collectAsStateWithLifecycle()
            AniTubeTheme(themeMode = themeMode) {
                AniTubeRoot(
                    pendingDeepLink = pendingDeepLink,
                    onConsumeDeepLink = { pendingDeepLink.value = null },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractDeepLink(intent)
    }

    private fun extractDeepLink(intent: Intent?) {
        val url = intent?.getStringExtra(EXTRA_OPEN_URL) ?: return
        val title = intent.getStringExtra(EXTRA_OPEN_TITLE).orEmpty()
        val poster = intent.getStringExtra(EXTRA_OPEN_POSTER)
        pendingDeepLink.value = AnimeDetailRoute(url = url, title = title, posterUrl = poster)
    }

    companion object {
        const val EXTRA_OPEN_URL = "open_url"
        const val EXTRA_OPEN_TITLE = "open_title"
        const val EXTRA_OPEN_POSTER = "open_poster"
    }
}

@Composable
private fun AniTubeRoot(
    pendingDeepLink: StateFlow<AnimeDetailRoute?>,
    onConsumeDeepLink: () -> Unit,
) {
    val context = LocalContext.current
    val container = context.appContainer
    val navController = rememberNavController()
    val scope = rememberCoroutineScope()

    val catalogViewModel: CatalogViewModel = viewModel {
        CatalogViewModel(container.siteClient)
    }

    val historyEntries by container.historyStore.entries.collectAsStateWithLifecycle()
    val bookmarkEntries by container.bookmarkStore.entries.collectAsStateWithLifecycle()
    val session by container.sessionStore.session.collectAsStateWithLifecycle()
    val autoplay by container.preferences.autoplay.collectAsStateWithLifecycle()
    val useExternalPlayer by container.preferences.useExternalPlayer.collectAsStateWithLifecycle()
    val themeMode by container.preferences.themeMode.collectAsStateWithLifecycle()
    val catalogLayout by container.preferences.catalogLayout.collectAsStateWithLifecycle()
    val notificationsEnabled by container.preferences.notificationsEnabled.collectAsStateWithLifecycle()
    val searchHistory by container.preferences.searchHistory.collectAsStateWithLifecycle()
    val deepLink by pendingDeepLink.collectAsStateWithLifecycle()

    LaunchedEffect(deepLink) {
        val target = deepLink ?: return@LaunchedEffect
        navController.navigate(target)
        onConsumeDeepLink()
    }

    var showAccountSheet by rememberSaveable { mutableStateOf(false) }

    val tabs = listOf(
        TopTab(CatalogRoute, "Каталог", Icons.Filled.Explore, Icons.Outlined.Explore),
        TopTab(SearchRoute, "Пошук", Icons.Filled.Search, Icons.Outlined.Search),
        TopTab(BookmarksRoute, "Закладки", Icons.Filled.Bookmarks, Icons.Outlined.Bookmarks),
        TopTab(HistoryRoute, "Історія", Icons.Filled.History, Icons.Outlined.History),
    )

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDest = navBackStackEntry?.destination
    val showBottomBar = currentDest?.hasRoute<CatalogRoute>() == true ||
        currentDest?.hasRoute<SearchRoute>() == true ||
        currentDest?.hasRoute<BookmarksRoute>() == true ||
        currentDest?.hasRoute<HistoryRoute>() == true

    val historyByUrl = remember(historyEntries) { historyEntries.associateBy { it.url } }

    Scaffold(
        bottomBar = {
            if (showBottomBar) {
                NavigationBar {
                    tabs.forEach { tab ->
                        val selected = when (tab.route) {
                            CatalogRoute -> currentDest?.hasRoute<CatalogRoute>() == true
                            SearchRoute -> currentDest?.hasRoute<SearchRoute>() == true
                            BookmarksRoute -> currentDest?.hasRoute<BookmarksRoute>() == true
                            HistoryRoute -> currentDest?.hasRoute<HistoryRoute>() == true
                            else -> false
                        }
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                navController.navigate(tab.route) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = {
                                Icon(
                                    imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                    contentDescription = tab.label,
                                )
                            },
                            label = { Text(tab.label) },
                        )
                    }
                }
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = CatalogRoute,
            modifier = Modifier.padding(bottom = innerPadding.calculateBottomPadding()),
        ) {
            composable<CatalogRoute> {
                CatalogScreen(
                    viewModel = catalogViewModel,
                    historyEntries = historyEntries,
                    session = session,
                    catalogLayout = catalogLayout,
                    onToggleLayout = {
                        val next = if (catalogLayout == CatalogLayout.LIST) {
                            CatalogLayout.GRID
                        } else {
                            CatalogLayout.LIST
                        }
                        container.preferences.setCatalogLayout(next)
                    },
                    onOpenAnime = { card ->
                        navController.navigate(
                            AnimeDetailRoute(
                                url = card.url,
                                title = card.title,
                                posterUrl = card.posterUrl,
                            ),
                        )
                    },
                    onOpenAccount = { showAccountSheet = true },
                )
            }

            composable<SearchRoute> {
                val vm: SearchViewModel = viewModel {
                    SearchViewModel(container.siteClient)
                }
                SearchScreen(
                    viewModel = vm,
                    historyEntries = historyEntries,
                    searchHistory = searchHistory,
                    onAddHistory = container.preferences::addSearchQuery,
                    onRemoveHistory = container.preferences::removeSearchQuery,
                    onClearHistory = container.preferences::clearSearchHistory,
                    onOpenAnime = { card ->
                        navController.navigate(
                            AnimeDetailRoute(
                                url = card.url,
                                title = card.title,
                                posterUrl = card.posterUrl,
                            ),
                        )
                    },
                )
            }

            composable<BookmarksRoute> {
                BookmarksScreen(
                    entries = bookmarkEntries,
                    historyByUrl = historyByUrl,
                    onOpenEntry = { entry ->
                        navController.navigate(
                            AnimeDetailRoute(
                                url = entry.url,
                                title = entry.title,
                                posterUrl = entry.posterUrl,
                            ),
                        )
                    },
                    onChangeStatus = { entry, status ->
                        container.bookmarkStore.setStatus(
                            url = entry.url,
                            title = entry.title,
                            posterUrl = entry.posterUrl,
                            status = status,
                        )
                    },
                    onRemove = { url -> container.bookmarkStore.remove(url) },
                    onRestore = { entry -> container.bookmarkStore.restore(entry) },
                )
            }

            composable<HistoryRoute> {
                HistoryScreen(
                    entries = historyEntries,
                    onOpenEntry = { entry ->
                        navController.navigate(
                            AnimeDetailRoute(
                                url = entry.url,
                                title = entry.title,
                                posterUrl = entry.posterUrl,
                            ),
                        )
                    },
                    onRemove = { url -> container.historyStore.remove(url) },
                    onRestore = { entry -> container.historyStore.restore(entry) },
                )
            }

            composable<AnimeDetailRoute> { entry ->
                val route = entry.toRoute<AnimeDetailRoute>()
                val vm: AnimeDetailViewModel = viewModel(key = route.url) {
                    AnimeDetailViewModel(
                        url = route.url,
                        initialTitle = route.title,
                        initialPosterUrl = route.posterUrl,
                        siteClient = container.siteClient,
                        historyStore = container.historyStore,
                        bookmarkStore = container.bookmarkStore,
                    )
                }
                AnimeDetailScreen(
                    viewModel = vm,
                    historyByUrl = historyByUrl,
                    useExternalPlayer = useExternalPlayer,
                    onBack = { navController.popBackStack() },
                    onOpenAnime = { url, title, posterUrl ->
                        navController.navigate(
                            AnimeDetailRoute(
                                url = url,
                                title = title,
                                posterUrl = posterUrl,
                            ),
                        )
                    },
                    onOpenGenre = { link ->
                        catalogViewModel.selectSource(CatalogSource.Genre(link))
                        navController.navigate(CatalogRoute) {
                            popUpTo(navController.graph.findStartDestination().id) {
                                inclusive = false
                            }
                            launchSingleTop = true
                        }
                    },
                    onOpenYear = { link ->
                        catalogViewModel.selectSource(CatalogSource.Year(link))
                        navController.navigate(CatalogRoute) {
                            popUpTo(navController.graph.findStartDestination().id) {
                                inclusive = false
                            }
                            launchSingleTop = true
                        }
                    },
                    onPlay = { request ->
                        container.activePlayback = request
                        context.startActivity(PlayerActivity.intent(context))
                    },
                )
            }

            composable<LoginRoute> {
                LoginScreen(
                    siteClient = container.siteClient,
                    sessionStore = container.sessionStore,
                    onSuccess = { navController.popBackStack() },
                    onBack = { navController.popBackStack() },
                )
            }
        }
    }

    if (showAccountSheet) {
        AccountSheet(
            session = session,
            autoplay = autoplay,
            useExternalPlayer = useExternalPlayer,
            themeMode = themeMode,
            catalogLayout = catalogLayout,
            notificationsEnabled = notificationsEnabled,
            onToggleAutoplay = container.preferences::setAutoplay,
            onToggleExternalPlayer = container.preferences::setUseExternalPlayer,
            onSelectThemeMode = container.preferences::setThemeMode,
            onSelectCatalogLayout = container.preferences::setCatalogLayout,
            onToggleNotifications = { enabled ->
                container.preferences.setNotificationsEnabled(enabled)
                EpisodeNotificationScheduler.syncSchedule(context, enabled)
            },
            onExportHistoryJson = container.historyStore::exportJson,
            onImportHistoryJson = container.historyStore::importJson,
            onLoginClick = { navController.navigate(LoginRoute) },
            onLogoutClick = {
                val old = session
                container.sessionStore.forget()
                android.webkit.CookieManager.getInstance().removeAllCookies(null)
                if (old != null) {
                    scope.launch { container.siteClient.logout(old) }
                }
            },
            onDismiss = { showAccountSheet = false },
        )
    }
}
