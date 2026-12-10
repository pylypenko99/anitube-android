package io.github.pylypenko99.anitube.data.hosts

import io.github.pylypenko99.anitube.data.SiteConstants
import io.github.pylypenko99.anitube.data.SiteException
import io.github.pylypenko99.anitube.data.SiteParser
import io.github.pylypenko99.anitube.data.Stream
import java.io.IOException
import java.net.SocketTimeoutException
import okhttp3.OkHttpClient
import okhttp3.Request

object MonstroHost {
    fun videoId(embed: String): String? {
        val idx = embed.indexOf("/embed/")
        if (idx < 0) return null
        val tail = embed.substring(idx + "/embed/".length)
        val id = tail.split('/', '?', '#').firstOrNull().orEmpty()
        if (id.isEmpty() || !id.all { it.isDigit() }) return null
        return id
    }

    fun resolve(client: OkHttpClient, embed: String): Stream {
        val id = videoId(embed) ?: throw SiteException("незрозуміла адреса відео")
        val url = "https://www.secvideo1.online/embed/$id/"
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", SiteConstants.USER_AGENT)
            .build()
        val html = try {
            client.newCall(req).execute().use { response ->
                when (response.code) {
                    404 -> throw SiteException("відео видалено з хостингу")
                    in 200..299 -> response.body.string()
                    else -> Hosts.unexpectedStatus(response.code)
                }
            }
        } catch (e: SiteException) {
            throw e
        } catch (e: SocketTimeoutException) {
            throw SiteException("сайт не відповів вчасно (тайм-аут)", e)
        } catch (e: IOException) {
            throw SiteException("немає з'єднання з сайтом: ${e.message ?: "помилка мережі"}", e)
        }
        return parseHtml(html) ?: throw SiteException("змінилася сторінка плеєра")
    }

    fun parseHtml(html: String): Stream? {
        val idx = html.indexOf("new Playerjs(")
        if (idx < 0) return null
        val config = html.substring(idx)
        val file = SiteParser.jsString(config, "file") ?: return null
        val url = Hosts.bestQuality(Hosts.playerjsList(file)) ?: return null
        return Stream(url = url)
    }
}
