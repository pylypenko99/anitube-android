package io.github.pylypenko99.anitube.data.hosts

import io.github.pylypenko99.anitube.data.SiteException
import io.github.pylypenko99.anitube.data.SiteParser
import io.github.pylypenko99.anitube.data.Stream
import io.github.pylypenko99.anitube.data.UrlUtils
import okhttp3.OkHttpClient

object AshdiHost {
    fun resolve(client: OkHttpClient, embed: String): Stream {
        val html = Hosts.page(client, embed)
        return parseHtml(html) ?: throw SiteException("плеєр не віддав посилання на відео")
    }

    fun parseHtml(html: String): Stream? {
        val idx = html.indexOf("new Playerjs(")
        val config = if (idx >= 0) html.substring(idx) else html
        val file = SiteParser.jsString(config, "file")?.trim() ?: return null
        if (!UrlUtils.isHttp(file)) return null
        return Stream(url = file)
    }
}
