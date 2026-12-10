package io.github.pylypenko99.anitube.data.hosts

import io.github.pylypenko99.anitube.data.SiteException
import io.github.pylypenko99.anitube.data.Stream
import io.github.pylypenko99.anitube.data.UrlUtils
import okhttp3.OkHttpClient
import org.jsoup.Jsoup

object FourSharedHost {
    fun resolve(client: OkHttpClient, embed: String): Stream {
        val page = Hosts.page(client, embed)
        return parseHtml(page)
    }

    fun parseHtml(page: String): Stream {
        val doc = Jsoup.parse(page)
        if (doc.select(".error4shared").isNotEmpty()) {
            throw SiteException("файл видалено з хостингу")
        }
        for (source in doc.select("video source[src]")) {
            val src = source.attr("src")
            if (UrlUtils.isHttp(src)) {
                return Stream(url = src)
            }
        }
        throw SiteException("змінилася сторінка плеєра")
    }
}
