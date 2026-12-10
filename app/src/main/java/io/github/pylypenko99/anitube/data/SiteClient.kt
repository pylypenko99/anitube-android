package io.github.pylypenko99.anitube.data

import io.github.pylypenko99.anitube.data.hosts.Hosts
import io.github.pylypenko99.anitube.data.hosts.MegaProxy
import io.github.pylypenko99.anitube.data.hosts.UfdubHost
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request

class SiteClient(
    private val httpClient: OkHttpClient,
    private val sessionStore: SessionStore,
    private val megaProxy: MegaProxy,
) {
    val session: StateFlow<Session?> = sessionStore.session

    private fun isOwnUrl(url: String): Boolean {
        val host = UrlUtils.hostOf(url) ?: return false
        return url.startsWith("https://", ignoreCase = true) &&
            UrlUtils.domainIs(host, SiteConstants.DOMAIN)
    }

    private fun applySessionHeaders(builder: Request.Builder, url: String) {
        val s = sessionStore.session.value
        val ua = desktopUserAgent(s?.userAgent)
        builder.header("User-Agent", ua)
        if (s != null && isOwnUrl(url)) {
            val cookieHeader = s.cookieHeader()
            if (cookieHeader.isNotEmpty()) {
                builder.header("Cookie", cookieHeader)
            }
        }
    }

    private suspend fun executeText(request: Request): String = withContext(Dispatchers.IO) {
        try {
            httpClient.newCall(request).execute().use { response ->
                val code = response.code
                if (code !in 200..299) {
                    Hosts.unexpectedStatus(code)
                }
                response.body.string()
            }
        } catch (e: SiteException) {
            throw e
        } catch (e: SocketTimeoutException) {
            throw SiteException("сайт не відповів вчасно (тайм-аут)", e)
        } catch (e: IOException) {
            throw SiteException("немає з'єднання з сайтом: ${e.message ?: "помилка мережі"}", e)
        }
    }

    suspend fun listing(page: PageRef): ListingPage {
        val url = when (page) {
            is PageRef.Url -> page.url
            is PageRef.Search -> {
                val encoded = URLEncoder.encode(page.query, StandardCharsets.UTF_8.name())
                "${SiteConstants.BASE}/index.php?do=search&subaction=search&story=$encoded&search_start=${page.start}"
            }
        }
        val req = Request.Builder().url(url).apply { applySessionHeaders(this, url) }.build()
        val html = executeText(req)
        return SiteParser.parseListing(html)
    }

    suspend fun anime(url: String): AnimePage {
        val pageReq = Request.Builder().url(url).apply { applySessionHeaders(this, url) }.build()
        val html = executeText(pageReq)
        val details = SiteParser.parseDetails(html)
        val newsId = details.newsId ?: return AnimePage(details = details, groups = emptyList())
        val userHash = details.userHash
            ?: throw SiteException("на сторінці немає ключа dle_login_hash")

        val playlistUrl = "${SiteConstants.BASE}/engine/ajax/playlists.php"
        val form = FormBody.Builder()
            .add("news_id", newsId)
            .add("xfield", "playlist")
            .add("user_hash", userHash)
            .build()
        val playlistReq = Request.Builder()
            .url(playlistUrl)
            .post(form)
            .header("X-Requested-With", "XMLHttpRequest")
            .header("Referer", url)
            .apply { applySessionHeaders(this, playlistUrl) }
            .build()
        val body = executeText(playlistReq)
        val groups = SiteParser.parsePlaylistResponse(body).map { group ->
            if (group.episodes.size == 1 && Hosts.hostOf(group.episodes[0].url) == Hosts.Host.UFDUB) {
                val expanded = runCatching {
                    UfdubHost.episodes(httpClient, group.episodes[0].url)
                }.getOrNull()
                if (!expanded.isNullOrEmpty()) group.copy(episodes = expanded) else group
            } else {
                group
            }
        }
        return AnimePage(details = details, groups = groups)
    }

    suspend fun stream(embedUrl: String): Stream = withContext(Dispatchers.IO) {
        Hosts.resolve(httpClient, embedUrl, megaProxy)
    }

    suspend fun identify(cookies: List<Cookie>, userAgent: String): Session? = withContext(Dispatchers.IO) {
        val ua = desktopUserAgent(userAgent)
        val cookieHeader = Session.formatCookieHeader(cookies)
        val req = Request.Builder()
            .url("${SiteConstants.BASE}/")
            .header("User-Agent", ua)
            .apply {
                if (cookieHeader.isNotEmpty()) header("Cookie", cookieHeader)
            }
            .build()
        val html = executeText(req)
        val who = SiteParser.whoami(html)
        if (!who.loggedIn) return@withContext null
        Session(
            name = who.name.orEmpty(),
            profile = who.profile,
            userAgent = ua,
            cookies = cookies,
        )
    }

    companion object {
        fun desktopUserAgent(raw: String?): String =
            if (
                raw.isNullOrBlank() ||
                raw.contains("Mobile", ignoreCase = true) ||
                raw.contains("Android", ignoreCase = true) ||
                raw.contains("iPhone", ignoreCase = true)
            ) {
                SiteConstants.USER_AGENT
            } else {
                raw
            }
    }

    suspend fun logout(session: Session) = withContext(Dispatchers.IO) {
        runCatching {
            val cookieHeader = session.cookieHeader()
            val ua = desktopUserAgent(session.userAgent)
            val homeReq = Request.Builder()
                .url("${SiteConstants.BASE}/")
                .header("User-Agent", ua)
                .apply { if (cookieHeader.isNotEmpty()) header("Cookie", cookieHeader) }
                .build()
            val homeHtml = executeText(homeReq)
            val hash = SiteParser.jsString(homeHtml, "dle_login_hash") ?: return@runCatching
            val logoutReq = Request.Builder()
                .url("${SiteConstants.BASE}/index.php?action=logout&hash=$hash")
                .header("User-Agent", ua)
                .apply { if (cookieHeader.isNotEmpty()) header("Cookie", cookieHeader) }
                .build()
            httpClient.newCall(logoutReq).execute().close()
        }
    }
}
