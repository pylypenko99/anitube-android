package io.github.pylypenko99.anitube.data.hosts

import io.github.pylypenko99.anitube.data.SiteConstants
import io.github.pylypenko99.anitube.data.SiteException
import io.github.pylypenko99.anitube.data.Stream
import java.io.IOException
import java.net.SocketTimeoutException
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import java.util.Base64
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request

object MoonHost {
    private const val ACCEPT = "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8"
    private const val LANGUAGE = "uk"
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    internal data class KeyFunction(val name: String, val key: String)

    fun resolve(client: OkHttpClient, embed: String): Stream {
        val req = Request.Builder()
            .url(embed)
            .header("User-Agent", SiteConstants.USER_AGENT)
            .header("Accept", ACCEPT)
            .header("Accept-Language", LANGUAGE)
            .build()
        val html = try {
            client.newCall(req).execute().use { response ->
                when (response.code) {
                    200 -> response.body.string()
                    404 -> throw SiteException("відео видалено з хостингу")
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
        val stream = parse(html)
        return stream.copy(
            headers = mapOf(
                "User-Agent" to SiteConstants.USER_AGENT,
                "Accept-Language" to LANGUAGE,
            ),
        )
    }

    fun parse(page: String): Stream {
        // З грудня 2026 сторінка плеєра ще й загорнута в AES-GCM + deflate.
        val html = unwrap(page) ?: page
        val script = loader(html) ?: throw SiteException("змінилася сторінка плеєра")
        val fn = keyFunction(script) ?: throw SiteException("змінилася сторінка плеєра")
        val video = jsVar(script, "rawVideo", fn.name, fn.key)
            ?: throw SiteException("змінилася сторінка плеєра")
        val url = Hosts.bestQuality(Hosts.playerjsList(video))
            ?: throw SiteException("відео недоступне")
        val subtitles = jsVar(script, "rawSubtitle", fn.name, fn.key)?.let { raw ->
            Hosts.playerjsList(raw).map { it.url }
        }.orEmpty()
        return Stream(url = url, subtitles = subtitles)
    }

    /**
     * Зовнішня обгортка: `<script type="application/octet-stream">` із base64. З байтів вирізано
     * 32 (`.slice(a,b)` у скрипті); XOR з `atob('<ключ>')` дає ключ AES-256-GCM. Решта — 12 байт IV
     * і шифротекст із тегом; всередині zlib зі старою сторінкою плеєра.
     */
    internal fun unwrap(page: String): String? {
        val open = page.indexOf("<script type=\"application/octet-stream\"").takeIf { it >= 0 } ?: return null
        val bodyStart = page.indexOf('>', open).takeIf { it >= 0 }?.plus(1) ?: return null
        val close = page.indexOf("</script>", bodyStart).takeIf { it >= 0 } ?: return null
        val script = page.substring(close)
        val slice = Regex("""\.slice\((\d+),(\d+)\)""").find(script) ?: return null
        val from = slice.groupValues[1].toIntOrNull() ?: return null
        val to = slice.groupValues[2].toIntOrNull() ?: return null
        val maskB64 = Regex("""atob\('([^']+)'\)""").find(script, slice.range.last)?.groupValues?.get(1)
            ?: return null
        val bytes = decodeBase64(page.substring(bodyStart, close).filterNot { it.isWhitespace() }) ?: return null
        val mask = decodeBase64(maskB64) ?: return null
        if (to != from + 32 || to > bytes.size || mask.size != 32) return null
        val key = ByteArray(32) { (mask[it].toInt() xor bytes[from + it].toInt()).toByte() }
        val sealed = bytes.copyOfRange(0, from) + bytes.copyOfRange(to, bytes.size)
        if (sealed.size < 12 + 16) return null
        return runCatching {
            val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                javax.crypto.Cipher.DECRYPT_MODE,
                javax.crypto.spec.SecretKeySpec(key, "AES"),
                javax.crypto.spec.GCMParameterSpec(128, sealed, 0, 12),
            )
            val plain = cipher.doFinal(sealed, 12, sealed.size - 12)
            java.util.zip.InflaterInputStream(plain.inputStream()).use { it.readBytes() }
                .toString(StandardCharsets.UTF_8)
        }.getOrNull()
    }

    private fun loader(html: String): String? {
        var rest = html
        while (true) {
            val pos = rest.indexOf("atob(\"")
            if (pos < 0) return null
            val tail = rest.substring(pos + "atob(\"".length)
            val end = tail.indexOf('"')
            if (end < 0) return null
            val payload = tail.substring(0, end)
            rest = tail.substring(end)
            val window = rest.take(80)
            if (!window.contains("Uint8Array.from")) continue
            val bytes = decodeBase64(payload) ?: return null
            if (bytes.size < 33) return null
            var state = bytes[0].toInt() and 0xFF
            val key = bytes.copyOfRange(1, 33)
            val out = ByteArray(bytes.size - 33)
            for (i in out.indices) {
                val b = bytes[i + 33].toInt() and 0xFF
                val k = key[i % 32].toInt() and 0xFF
                out[i] = (b xor k xor state).toByte()
                state = (b + k) and 0xFF
            }
            return decodeStrictUtf8(out)
        }
    }

    internal fun keyFunction(script: String): KeyFunction? {
        var search = script
        while (true) {
            val pos = search.indexOf("function")
            if (pos < 0) return null
            search = search.substring(pos + "function".length)
            val head = search.trimStart()
            val nameLen = head.indexOfFirst { !(it.isLetterOrDigit() || it == '_' || it == '$') }
                .let { if (it < 0) head.length else it }
            val name = head.substring(0, nameLen)
            val body = bodyOf(head.substring(nameLen))
            if (body != null && name.isNotEmpty()) {
                val quoteEnd = body.indexOf('"')
                if (quoteEnd < 0) return null
                return KeyFunction(name = name, key = body.substring(0, quoteEnd))
            }
        }
    }

    private fun bodyOf(rest: String): String? {
        var s = rest.trimStart()
        if (!s.startsWith("(")) return null
        val close = s.indexOf(')', startIndex = 1)
        if (close < 0) return null
        s = after(s.substring(close + 1), "{") ?: return null
        s = after(s, "var ") ?: return null
        s = after(s, "k") ?: return null
        s = after(s, "=") ?: return null
        return after(s, "\"")
    }

    private fun after(s: String, prefix: String): String? {
        val trimmed = s.trimStart()
        return if (trimmed.startsWith(prefix)) trimmed.substring(prefix.length) else null
    }

    internal fun jsVar(script: String, name: String, functionName: String, key: String): String? {
        val declaration = "var $name"
        var search = script
        while (true) {
            val pos = search.indexOf(declaration)
            if (pos < 0) return null
            search = search.substring(pos + declaration.length)
            val eq = search.trimStart()
            if (!eq.startsWith("=")) continue
            val value = eq.substring(1).trimStart()
            if (value.startsWith(functionName)) {
                val call = value.substring(functionName.length).trimStart()
                if (!call.startsWith("(\"")) return null
                val body = call.substring(2)
                val endQuote = body.indexOf('"')
                val encoded = if (endQuote >= 0) body.substring(0, endQuote) else body
                return xorDecode(encoded, key)
            }
            if (value.startsWith("\"")) {
                val end = stringEnd(value) ?: return null
                return runCatching {
                    json.parseToJsonElement(value.substring(0, end)).jsonPrimitive.content
                }.getOrNull()
            }
        }
    }

    private fun stringEnd(literal: String): Int? {
        var escaped = false
        for (i in 1 until literal.length) {
            val c = literal[i]
            if (escaped) {
                escaped = false
            } else if (c == '\\') {
                escaped = true
            } else if (c == '"') {
                return i + 1
            }
        }
        return null
    }

    private fun xorDecode(encoded: String, key: String): String? {
        if (key.isEmpty()) return null
        val bytes = decodeBase64(encoded) ?: return null
        val keyBytes = key.toByteArray(StandardCharsets.UTF_8)
        for (i in bytes.indices) {
            bytes[i] = ((bytes[i].toInt() and 0xFF) xor (keyBytes[i % keyBytes.size].toInt() and 0xFF)).toByte()
        }
        decodeStrictUtf8(bytes)?.let { return it }
        // Fallback: treat each byte as U+0000..U+00FF like JS decodeURIComponent(escape(r)) failure path.
        return buildString(bytes.size) {
            for (b in bytes) {
                append((b.toInt() and 0xFF).toChar())
            }
        }
    }

    private fun decodeBase64(text: String): ByteArray? =
        runCatching { Base64.getDecoder().decode(text) }.getOrNull()

    private fun decodeStrictUtf8(bytes: ByteArray): String? {
        val decoder = StandardCharsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        return try {
            decoder.decode(ByteBuffer.wrap(bytes)).toString()
        } catch (_: CharacterCodingException) {
            null
        }
    }
}
