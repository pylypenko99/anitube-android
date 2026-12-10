package io.github.pylypenko99.anitube.data.hosts

import io.github.pylypenko99.anitube.data.SiteConstants
import io.github.pylypenko99.anitube.data.SiteException
import io.github.pylypenko99.anitube.data.Stream
import io.github.pylypenko99.anitube.data.UrlUtils
import java.io.IOException
import java.net.SocketTimeoutException
import okhttp3.OkHttpClient
import okhttp3.Request

object Hosts {
    enum class Host(val displayName: String) {
        ASHDI("ASHDI"),
        FENIX("FENIX"),
        FOUR_SHARED("4SHARED"),
        GDRIVE("GG"),
        MEGA("MEGA"),
        MONSTRO("МОНСТР"),
        MOON("MOON"),
        MP4UPLOAD("MP4"),
        PEER_TUBE("PeerTube"),
        SIBNET("SIB"),
        TORTUGA("TRG"),
        UFDUB("UFDUB"),
        UNIMAY("Unimay"),
    }

    data class PeerTubeRef(val origin: String, val id: String)
    data class QualityItem(val label: String, val url: String)

    fun hostOf(embed: String): Host? {
        val domain = UrlUtils.hostOf(embed) ?: return null
        fun isDomain(name: String) = UrlUtils.domainIs(domain, name)
        return when {
            isDomain("ashdi.vip") -> Host.ASHDI
            isDomain("moonanime.net") -> Host.MOON
            isDomain("fenixplay.xyz") -> Host.FENIX
            isDomain("tortuga.tw") -> Host.TORTUGA
            isDomain("monstro.online") || isDomain("monstro.site") -> Host.MONSTRO
            isDomain("mega.nz") || isDomain("mega.co.nz") -> Host.MEGA
            isDomain("mp4upload.com") -> Host.MP4UPLOAD
            isDomain("4shared.com") -> Host.FOUR_SHARED
            isDomain("video.sibnet.ru") -> Host.SIBNET
            isDomain("drive.google.com") -> Host.GDRIVE
            isDomain("ufdub.com") -> Host.UFDUB
            isDomain("unimay.media") -> Host.UNIMAY
            peerTubeVideo(embed) != null -> Host.PEER_TUBE
            else -> null
        }
    }

    fun dead(embed: String): String? {
        val domain = UrlUtils.hostOf(embed) ?: return null
        if (UrlUtils.domainIs(domain, "protonvideo.to") || UrlUtils.domainIs(domain, "sblona.com")) {
            return "домен припарковано, відео більше немає"
        }
        return null
    }

    fun peerTubeVideo(url: String): PeerTubeRef? {
        val schemeEnd = url.indexOf("://")
        if (schemeEnd < 0) return null
        val afterScheme = url.substring(schemeEnd + 3)
        val pathStart = afterScheme.indexOf('/')
        if (pathStart < 0) return null
        val origin = url.substring(0, schemeEnd + 3 + pathStart)
        val path = afterScheme.substring(pathStart).split('?', '#').first()
        val id = when {
            path.startsWith("/videos/embed/") -> path.removePrefix("/videos/embed/")
            path.startsWith("/videos/watch/") -> path.removePrefix("/videos/watch/")
            else -> return null
        }.trimEnd('/')
        if (id.isEmpty() || id.contains('/')) return null
        return PeerTubeRef(origin = origin, id = id)
    }

    fun playerjsList(value: String): List<QualityItem> {
        val items = mutableListOf<QualityItem>()
        for (raw in value.split(',')) {
            val item = raw.trim()
            var label = ""
            var url = item
            if (item.startsWith("[")) {
                val close = item.indexOf(']', startIndex = 1)
                if (close < 0) continue
                label = item.substring(1, close).trim()
                url = item.substring(close + 1)
            }
            url = url.trim()
            if (UrlUtils.isHttp(url)) {
                items.add(QualityItem(label = label, url = url))
            }
        }
        return items
    }

    fun bestQuality(list: List<QualityItem>): String? {
        var best: QualityItem? = null
        var bestHeight = 0
        for (item in list) {
            val height = item.label.trimEnd('p', 'P').toIntOrNull() ?: 0
            if (best == null || height > bestHeight) {
                best = item
                bestHeight = height
            }
        }
        return best?.url
    }

    fun resolve(client: OkHttpClient, embed: String, megaProxy: MegaProxy): Stream {
        val host = hostOf(embed)
            ?: throw SiteException("цей плеєр не підтримується — відкрийте серію в браузері")
        return try {
            when (host) {
                Host.ASHDI -> AshdiHost.resolve(client, embed)
                Host.FENIX -> FenixHost.resolve(client, embed)
                Host.FOUR_SHARED -> FourSharedHost.resolve(client, embed)
                Host.GDRIVE -> GdriveHost.resolve(client, embed)
                Host.MEGA -> MegaHost.resolve(client, embed, megaProxy)
                Host.MONSTRO -> MonstroHost.resolve(client, embed)
                Host.MOON -> MoonHost.resolve(client, embed)
                Host.MP4UPLOAD -> Mp4UploadHost.resolve(client, embed)
                Host.PEER_TUBE -> PeerTubeHost.resolve(client, embed)
                Host.SIBNET -> SibnetHost.resolve(client, embed)
                Host.TORTUGA -> TortugaHost.resolve(client, embed)
                Host.UFDUB -> UfdubHost.resolve(client, embed)
                Host.UNIMAY -> UnimayHost.resolve(client, embed)
            }
        } catch (e: SiteException) {
            throw SiteException("${host.displayName}: ${e.message}", e)
        }
    }

    fun page(
        client: OkHttpClient,
        url: String,
        referer: String = "${SiteConstants.BASE}/",
    ): String {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", SiteConstants.USER_AGENT)
            .header("Referer", referer)
            .build()
        return executeText(client, req)
    }

    fun executeText(client: OkHttpClient, request: Request): String {
        try {
            client.newCall(request).execute().use { response ->
                val code = response.code
                if (code !in 200..299) {
                    unexpectedStatus(code)
                }
                return response.body.string()
            }
        } catch (e: SiteException) {
            throw e
        } catch (e: SocketTimeoutException) {
            throw SiteException("сайт не відповів вчасно (тайм-аут)", e)
        } catch (e: IOException) {
            throw SiteException("немає з'єднання з сайтом: ${e.message ?: "помилка мережі"}", e)
        }
    }

    fun unexpectedStatus(status: Int): Nothing {
        if (status == 429) {
            throw SiteException("сайт тимчасово обмежив запити (HTTP 429), зачекайте хвилину")
        }
        if (status in 400..499) {
            throw SiteException("сайт відхилив запит (HTTP $status)")
        }
        throw SiteException("сайт недоступний (HTTP $status)")
    }
}
