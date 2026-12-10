package io.github.pylypenko99.anitube.data.hosts

import io.github.pylypenko99.anitube.data.SiteConstants
import io.github.pylypenko99.anitube.data.SiteException
import io.github.pylypenko99.anitube.data.Stream
import okhttp3.OkHttpClient
import okhttp3.Request

object UnimayHost {
    fun uuid(embed: String): String? {
        val trimmed = embed.trimEnd('/')
        val slash = trimmed.lastIndexOf('/')
        val id = if (slash >= 0) trimmed.substring(slash + 1) else trimmed
        if (id.isEmpty() || id.contains('/')) return null
        return id
    }

    fun resolve(client: OkHttpClient, embed: String): Stream {
        val id = uuid(embed) ?: throw SiteException("незрозуміла адреса серії")
        val req = Request.Builder()
            .url(embed)
            .header("User-Agent", SiteConstants.USER_AGENT)
            .build()
        val body = Hosts.executeText(client, req)
        parseHtml(body)
        return Stream(url = "https://api.unimay.media/v1/hls/$id.m3u8")
    }

    fun parseHtml(html: String) {
        if (html.contains("Файл не знайдено")) {
            throw SiteException("файл не знайдено")
        }
    }
}
