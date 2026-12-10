package io.github.pylypenko99.anitube.data.hosts

import io.github.pylypenko99.anitube.data.SiteConstants
import io.github.pylypenko99.anitube.data.SiteException
import io.github.pylypenko99.anitube.data.SiteParser
import io.github.pylypenko99.anitube.data.Stream
import java.io.IOException
import okhttp3.OkHttpClient
import okhttp3.Request

object SibnetHost {
    fun resolve(client: OkHttpClient, embed: String): Stream {
        val req = Request.Builder()
            .url(embed)
            .header("User-Agent", SiteConstants.USER_AGENT)
            .header("Referer", "${SiteConstants.BASE}/")
            .build()
        val body = try {
            client.newCall(req).execute().use { response ->
                if (response.code !in 200..299) {
                    Hosts.unexpectedStatus(response.code)
                }
                response.body.string()
            }
        } catch (e: SiteException) {
            throw e
        } catch (e: IOException) {
            throw SiteException("сайт недоступний (з України sibnet заблоковано)", e)
        }
        val path = parseHtml(body)
            ?: throw SiteException("відео видалено або змінилася сторінка плеєра")
        return Stream(
            url = "https://video.sibnet.ru$path",
            headers = mapOf("Referer" to embed),
        )
    }

    fun parseHtml(html: String): String? {
        val idx = html.indexOf("player.src(")
        if (idx < 0) return null
        val src = SiteParser.jsString(html.substring(idx), "src") ?: return null
        return if (src.startsWith("/v/") && src.endsWith(".mp4")) src else null
    }
}
