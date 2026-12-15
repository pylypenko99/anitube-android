package io.github.pylypenko99.anitube.data.hosts

import io.github.pylypenko99.anitube.data.SiteException
import io.github.pylypenko99.anitube.data.SiteParser
import io.github.pylypenko99.anitube.data.Stream
import io.github.pylypenko99.anitube.data.UrlUtils
import okhttp3.OkHttpClient

object Mp4UploadHost {
    fun resolve(client: OkHttpClient, embed: String): Stream {
        val page = Hosts.page(client, embed)
        return parseHtml(page)
    }

    fun parseHtml(page: String): Stream {
        if (page.trim() == "File was deleted") {
            throw SiteException("файл видалено з хостингу")
        }
        val marker = "player.src("
        val idx = page.indexOf(marker)
        val url = if (idx >= 0) {
            SiteParser.jsString(page.substring(idx + marker.length), "src")
                ?.takeIf { UrlUtils.isHttp(it) }
        } else {
            null
        } ?: videoTagSrc(page) ?: throw SiteException("змінилася сторінка плеєра")

        return Stream(
            url = url,
            headers = mapOf("Referer" to "https://www.mp4upload.com/"),
        )
    }

    /** З грудня 2026: плеєр vjs10 і звичайний `<video src="…">`. */
    private fun videoTagSrc(page: String): String? {
        val tag = page.indexOf("<video").takeIf { it >= 0 } ?: return null
        val src = page.indexOf(" src=\"", tag).takeIf { it >= 0 } ?: return null
        val start = src + " src=\"".length
        val end = page.indexOf('"', start).takeIf { it >= 0 } ?: return null
        return page.substring(start, end).takeIf { UrlUtils.isHttp(it) }
    }
}
