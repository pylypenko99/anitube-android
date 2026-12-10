package io.github.pylypenko99.anitube.data

import io.github.pylypenko99.anitube.data.hosts.Hosts
import kotlinx.serialization.Serializable

object SiteConstants {
    const val BASE = "https://anitube.in.ua"
    const val DOMAIN = "anitube.in.ua"
    const val USER_AGENT =
        "Mozilla/5.0 (X11; Linux x86_64; rv:140.0) Gecko/20100101 Firefox/140.0"
}

@Serializable
data class Cookie(
    val name: String,
    val value: String,
)

@Serializable
data class Episode(
    val title: String,
    /** Embedded player URL (ashdi.vip, fenixplay.xyz, …). */
    val url: String,
)

data class Field(
    val name: String,
    val value: String,
)

fun List<Field>.fieldValue(prefix: String): String? =
    firstOrNull { it.name.startsWith(prefix) }?.value

/** Episode group: category -> studio -> player. */
data class Group(
    val path: List<String> = emptyList(),
    val episodes: List<Episode> = emptyList(),
) {
    /** e.g. "СУБТИТРИ · MrCrashFox · ASHDI" */
    val label: String
        get() = if (path.isEmpty()) {
            "Серії"
        } else {
            path.joinToString(" · ") { stripPlayer(it) }
        }

    /** Player name from the last level without "ПЛЕЄР ". */
    val player: String
        get() = path.lastOrNull()?.let(::stripPlayer).orEmpty()

    /** Whether direct stream extraction is supported for this group's player. */
    val playable: Boolean
        get() = episodes.isNotEmpty() && Hosts.hostOf(episodes[0].url) != null

    /** Reason why this player no longer works, if its host is dead. */
    val deadReason: String?
        get() = episodes.firstOrNull()?.let { Hosts.dead(it.url) }

    companion object {
        private fun stripPlayer(label: String): String =
            label.removePrefix("ПЛЕЄР ")
    }
}

/** Direct stream URL with required headers and optional audio/subtitle tracks. */
data class Stream(
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    val audio: List<String> = emptyList(),
    val subtitles: List<String> = emptyList(),
    val subtitleDelayMs: Long = 0L,
)

data class Card(
    val title: String = "",
    val url: String = "",
    val posterUrl: String? = null,
    val age: String? = null,
    val rating: String? = null,
    val added: String? = null,
    val fields: List<Field> = emptyList(),
    val description: String = "",
) {
    fun field(prefix: String): String? = fields.fieldValue(prefix)
}

data class FranchiseItem(
    val newsId: String? = null,
    val title: String,
    val url: String,
    val posterUrl: String? = null,
    val year: String? = null,
    val episodes: String? = null,
    val dubSub: String? = null,
)

data class Trailer(
    val url: String,
    val thumbnailUrl: String? = null,
)

data class Screenshot(
    val thumbUrl: String,
    val fullUrl: String,
)

data class Details(
    val title: String = "",
    val posterUrl: String? = null,
    val fields: List<Field> = emptyList(),
    val description: String = "",
    val newsId: String? = null,
    val userHash: String? = null,
    val franchise: List<FranchiseItem> = emptyList(),
    val yearLink: Link? = null,
    val genreLinks: List<Link> = emptyList(),
    val trailer: Trailer? = null,
    val screenshots: List<Screenshot> = emptyList(),
)

data class Link(
    val name: String,
    val url: String,
)

sealed interface NextPage {
    data class Url(val url: String) : NextPage
    data class Search(val start: Int) : NextPage
}

data class ListingPage(
    val cards: List<Card> = emptyList(),
    val next: NextPage? = null,
    val lastPage: Int? = null,
    val found: Int? = null,
    val notice: String? = null,
    val genres: List<Link> = emptyList(),
    val years: List<Link> = emptyList(),
    val loggedIn: Boolean = false,
)

data class Who(
    val loggedIn: Boolean = false,
    val name: String? = null,
    val profile: String? = null,
)

data class AnimePage(
    val details: Details,
    val groups: List<Group>,
)

sealed interface CatalogSource {
    data object Latest : CatalogSource
    data class Genre(val link: Link) : CatalogSource
    data class Year(val link: Link) : CatalogSource
    data class Search(val query: String) : CatalogSource

    fun title(): String = when (this) {
        Latest -> "Новинки"
        is Genre -> "Жанр: ${link.name}"
        is Year -> "Рік: ${link.name}"
        is Search -> "Пошук: $query"
    }

    fun firstPage(): PageRef = when (this) {
        Latest -> PageRef.Url("${SiteConstants.BASE}/anime/")
        is Genre -> PageRef.Url(link.url)
        is Year -> PageRef.Url(link.url)
        is Search -> PageRef.Search(query = query, start = 1)
    }

    fun page(next: NextPage): PageRef? = when (next) {
        is NextPage.Url -> PageRef.Url(next.url)
        is NextPage.Search -> when (this) {
            is Search -> PageRef.Search(query = query, start = next.start)
            else -> null
        }
    }
}

sealed interface PageRef {
    data class Url(val url: String) : PageRef
    data class Search(val query: String, val start: Int) : PageRef
}

/** User-facing error matching the Ukrainian diagnostics from anitube-tui-zig. */
class SiteException(message: String, cause: Throwable? = null) : Exception(message, cause)

object UrlUtils {
    fun isHttp(url: String): Boolean =
        url.startsWith("https://", ignoreCase = true) || url.startsWith("http://", ignoreCase = true)

    fun domainIs(host: String, domain: String): Boolean {
        val h = host.lowercase()
        val d = domain.lowercase()
        return h == d || h.endsWith(".$d")
    }

    fun hostOf(url: String): String? {
        val schemeEnd = url.indexOf("://")
        if (schemeEnd < 0) return null
        val afterScheme = url.substring(schemeEnd + 3)
        val authorityEnd = afterScheme.indexOfAny(charArrayOf('/', '?', '#'))
        val authority = if (authorityEnd >= 0) afterScheme.substring(0, authorityEnd) else afterScheme
        if (authority.isEmpty()) return null
        val at = authority.lastIndexOf('@')
        val hostPort = if (at >= 0) authority.substring(at + 1) else authority
        val host = if (hostPort.startsWith("[")) {
            val close = hostPort.indexOf(']')
            if (close < 0) return null else hostPort.substring(0, close + 1)
        } else {
            val colon = hostPort.indexOf(':')
            if (colon >= 0) hostPort.substring(0, colon) else hostPort
        }
        return host.ifEmpty { null }
    }
}
