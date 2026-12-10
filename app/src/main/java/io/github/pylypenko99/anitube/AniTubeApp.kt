package io.github.pylypenko99.anitube

import android.app.Application
import android.content.Context
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import io.github.pylypenko99.anitube.data.AppPreferences
import io.github.pylypenko99.anitube.data.BookmarkStore
import io.github.pylypenko99.anitube.data.Episode
import io.github.pylypenko99.anitube.data.HistoryStore
import io.github.pylypenko99.anitube.data.SessionStore
import io.github.pylypenko99.anitube.data.SiteClient
import io.github.pylypenko99.anitube.data.SiteConstants
import io.github.pylypenko99.anitube.data.hosts.MegaProxy
import io.github.pylypenko99.anitube.notifications.EpisodeNotificationScheduler
import java.io.File
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient

data class PlaybackRequest(
    val animeUrl: String,
    val animeTitle: String,
    val posterUrl: String?,
    val groupPath: List<String>,
    val episodes: List<Episode>,
    val startIndex: Int,
)

class AppContainer(context: Context) {
    val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .addInterceptor { chain ->
            val orig = chain.request()
            if (orig.header("User-Agent") != null) {
                chain.proceed(orig)
            } else {
                chain.proceed(
                    orig.newBuilder()
                        .header("User-Agent", SiteConstants.USER_AGENT)
                        .build(),
                )
            }
        }
        .build()

    val megaProxy = MegaProxy(httpClient)
    val sessionStore = SessionStore(File(context.filesDir, "session.json"))
    val historyStore = HistoryStore(File(context.filesDir, "history.json"))
    val bookmarkStore = BookmarkStore(File(context.filesDir, "bookmarks.json"))
    val preferences = AppPreferences(context.getSharedPreferences("anitube_prefs", Context.MODE_PRIVATE))
    val siteClient = SiteClient(httpClient, sessionStore, megaProxy)

    @Volatile
    var activePlayback: PlaybackRequest? = null
}

class AniTubeApp : Application(), SingletonImageLoader.Factory {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        EpisodeNotificationScheduler.syncSchedule(this, container.preferences.notificationsEnabled.value)
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components {
                add(OkHttpNetworkFetcherFactory(callFactory = { container.httpClient }))
            }
            .build()
}

val Context.appContainer: AppContainer
    get() = (applicationContext as AniTubeApp).container
