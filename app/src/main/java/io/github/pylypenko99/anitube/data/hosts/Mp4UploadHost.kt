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
        } ?: throw SiteException("змінилася сторінка плеєра")

        return Stream(
            url = url,
            headers = mapOf("Referer" to "https://www.mp4upload.com/"),
        )
    }
}
