package io.github.pylypenko99.anitube.data.hosts

import io.github.pylypenko99.anitube.data.SiteException
import io.github.pylypenko99.anitube.data.Stream
import io.github.pylypenko99.anitube.data.UrlUtils
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import java.util.Base64
import okhttp3.OkHttpClient

object TortugaHost {
    internal data class Pair(val key: String, val value: String)

    fun resolve(client: OkHttpClient, embed: String): Stream {
        val html = Hosts.page(client, embed)
        return parse(html)
    }

    fun parse(html: String): Stream {
        if (html.contains("File not found")) {
            throw SiteException("відео видалено з хостингу")
        }
        val marker = "new TortugaCore("
        val start = html.indexOf(marker)
        if (start < 0) throw SiteException("змінилася сторінка плеєра")
        val options = stringFields(html.substring(start + marker.length))
        val decodedFile = field(options, "file")
        val url = decodedFile?.takeIf { UrlUtils.isHttp(it) }
            ?: throw SiteException("не вдалося розшифрувати посилання на відео")
        val subtitles = field(options, "subtitle")?.let { raw ->
            Hosts.playerjsList(raw).map { it.url }
        }.orEmpty()
        return Stream(url = url, subtitles = subtitles)
    }

    private fun field(options: List<Pair>, name: String): String? {
        val option = options.firstOrNull { it.key == name } ?: return null
        return decode(option.value)
    }

    internal fun stringFields(src: String): List<Pair> {
        val fields = mutableListOf<Pair>()
        val trimmed = src.trimStart()
        if (!trimmed.startsWith("{")) return fields
        var rest = trimmed.substring(1)
        while (true) {
            rest = rest.trimStart(' ', '\t', '\r', '\n', '\u000B', '\u000C', ',')
            val keyLen = rest.indexOfFirst { !(it.isLetterOrDigit() || it == '_') }
                .let { if (it < 0) rest.length else it }
            if (keyLen == 0) return fields
            val key = rest.substring(0, keyLen)
            val colon = rest.substring(keyLen).trimStart(' ', '\t', '\r', '\n', '\u000B', '\u000C')
            if (!colon.startsWith(":")) return fields
            val value = colon.substring(1).trimStart(' ', '\t', '\r', '\n', '\u000B', '\u000C')
            if (value.isNotEmpty() && (value[0] == '"' || value[0] == '\'')) {
                val quote = value[0]
                val end = value.indexOf(quote, startIndex = 1)
                if (end < 0) return fields
                fields.add(Pair(key = key, value = value.substring(1, end)))
                rest = value.substring(end + 1)
                continue
            }
            val end = value.indexOfAny(charArrayOf(',', '}'))
            if (end < 0 || value[end] != ',') return fields
            rest = value.substring(end)
        }
    }

    private fun decode(value: String): String? {
        val raw = value.trimEnd('=')
        val buf = runCatching { Base64.getDecoder().decode(raw) }.getOrNull() ?: return null
        if (buf.isEmpty()) return null
        val seed = buf[0].toInt() and 0xFF
        val out = ByteArray(buf.size - 1)
        for (i in out.indices) {
            val b = buf[i + 1].toInt() and 0xFF
            val k = (seed + 13 + 7 * i) and 0xFF
            out[i] = (b xor k).toByte()
        }
        val decoder = StandardCharsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        return try {
            decoder.decode(ByteBuffer.wrap(out)).toString()
        } catch (_: CharacterCodingException) {
            null
        }
    }
}
