package io.github.pylypenko99.anitube.data.hosts

import io.github.pylypenko99.anitube.data.Episode
import io.github.pylypenko99.anitube.data.SiteConstants
import io.github.pylypenko99.anitube.data.SiteException
import io.github.pylypenko99.anitube.data.Stream
import okhttp3.OkHttpClient
import okhttp3.Request

object UfdubHost {
    private data class ArrayItem(
        val title: String,
        val kind: String,
        val url: String,
        val tail: String,
    )

    fun episodes(client: OkHttpClient, embed: String): List<Episode> {
        val req = Request.Builder()
            .url(embed)
            .header("User-Agent", SiteConstants.USER_AGENT)
            .build()
        val body = Hosts.executeText(client, req)
        return parseHtml(body) ?: throw SiteException("змінилася сторінка плеєра")
    }

    fun resolve(client: OkHttpClient, embed: String): Stream {
        if (embed.contains("VIDEOS.php")) {
            return Stream(url = embed)
        }
        val list = episodes(client, embed)
        if (list.isEmpty()) throw SiteException("у цьому плеєрі немає серій")
        return Stream(url = list[0].url)
    }

    fun parseHtml(html: String): List<Episode>? {
        val idx = html.indexOf("var a")
        if (idx < 0) return null
        var rest = html.substring(idx + "var a".length).trimStart()
        if (!rest.startsWith("=")) return null
        rest = rest.substring(1).trimStart()
        if (!rest.startsWith("[")) return null
        rest = rest.substring(1)
        val items = mutableListOf<Episode>()
        while (rest.trimStart().startsWith("[")) {
            val item = arrayItem(rest.trimStart()) ?: break
            if (item.kind == "mp4") {
                items.add(Episode(title = item.title, url = item.url))
            }
            rest = item.tail
            if (rest.trimStart().startsWith(",")) {
                rest = rest.trimStart().substring(1).trimStart()
            }
        }
        return items
    }

    private fun arrayItem(src: String): ArrayItem? {
        var rest = src.substring(1).trimStart()
        val values = ArrayList<String>(4)
        for (count in 0 until 4) {
            if (rest.isEmpty()) return null
            val quote = rest[0]
            if (quote != '\'' && quote != '"') return null
            val body = rest.substring(1)
            val end = body.indexOf(quote)
            if (end < 0) return null
            values.add(body.substring(0, end))
            rest = body.substring(end + 1).trimStart()
            if (rest.startsWith(",")) {
                rest = rest.substring(1).trimStart()
                continue
            }
            break
        }
        if (!rest.startsWith("]")) return null
        if (values.size < 3) return null
        return ArrayItem(
            title = values[0],
            kind = values[1],
            url = values[2],
            tail = rest.substring(1),
        )
    }
}
