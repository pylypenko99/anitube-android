package io.github.pylypenko99.anitube.data.hosts

import io.github.pylypenko99.anitube.data.SiteConstants
import io.github.pylypenko99.anitube.data.SiteException
import io.github.pylypenko99.anitube.data.Stream
import java.io.IOException
import java.net.SocketTimeoutException
import java.nio.charset.StandardCharsets
import java.util.Base64
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

object FenixHost {
    private const val SITE = "https://fenixplay.xyz"
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    internal data class Claims(
        val episode: Long,
        val edition: String,
        val label: String?,
    )

    internal data class Access(
        val mediaOrigin: String,
        val mediaToken: String,
        val slug: String,
        val playbackToken: String,
    )

    fun resolve(client: OkHttpClient, embed: String): Stream {
        val c = claims(embed) ?: throw SiteException("незрозуміла адреса серії")
        val embedHtml = Hosts.page(client, embed)
        val access = accessOf(embedHtml) ?: throw SiteException("змінилася сторінка плеєра")

        val apiUrl = "$SITE/api/playback/${access.slug}/episodes/${c.edition}/${c.episode}"
        val req = Request.Builder()
            .url(apiUrl)
            .header("User-Agent", SiteConstants.USER_AGENT)
            .header("X-Fenix-Playback", access.playbackToken)
            .build()
        val apiBody = try {
            client.newCall(req).execute().use { response ->
                when (response.code) {
                    200 -> response.body.string()
                    403 -> throw SiteException("плеєр не дав доступу до серії, спробуйте ще раз")
                    429 -> throw SiteException("плеєр обмежив кількість серій, зачекайте кілька хвилин")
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

        val root = try {
            json.parseToJsonElement(apiBody).jsonObject
        } catch (e: Exception) {
            throw SiteException("незрозуміла відповідь плеєра: ${e.javaClass.simpleName}", e)
        }
        val episodeObj = root["episode"] as? JsonObject
            ?: throw SiteException("у серії немає відео")
        return stream(episodeObj, c.label, access)
            ?: throw SiteException("у серії немає відео")
    }

    internal fun claims(embed: String): Claims? {
        val vodIdx = embed.indexOf("/vod/")
        if (vodIdx < 0) return null
        val tail = embed.substring(vodIdx + "/vod/".length)
        val payload = tail.split('.', '?', '#').firstOrNull()?.takeIf { it.isNotEmpty() } ?: return null
        val bytes = runCatching { Base64.getUrlDecoder().decode(payload) }.getOrNull() ?: return null
        val obj = runCatching {
            json.parseToJsonElement(String(bytes, StandardCharsets.UTF_8)).jsonObject
        }.getOrNull() ?: return null
        val episode = obj["e"]?.jsonPrimitive?.longOrNull ?: return null
        val edition = (obj["v"]?.jsonPrimitive?.content ?: "tv").lowercase()
        val label = obj["l"]?.jsonPrimitive?.content
        return Claims(episode = episode, edition = edition, label = label)
    }

    internal fun accessOf(html: String): Access? {
        val media = inlineJson(html, "window.FENIX_MEDIA_ACCESS") ?: return null
        val playlist = inlineJson(html, "window.FENIX_PLAYLIST") ?: return null
        val playback = playlist["playback"] as? JsonObject ?: return null
        if ((playback["version"]?.jsonPrimitive?.longOrNull ?: 0L) != 1L) return null
        val origin = media["origin"]?.jsonPrimitive?.content?.trimEnd('/') ?: return null
        val mediaToken = media["token"]?.jsonPrimitive?.content ?: return null
        val slug = playlist["slug"]?.jsonPrimitive?.content ?: return null
        val playbackToken = playback["token"]?.jsonPrimitive?.content ?: return null
        return Access(
            mediaOrigin = origin,
            mediaToken = mediaToken,
            slug = slug,
            playbackToken = playbackToken,
        )
    }

    private fun inlineJson(html: String, name: String): JsonObject? {
        var search = html
        while (true) {
            val pos = search.indexOf(name)
            if (pos < 0) return null
            search = search.substring(pos + name.length)
            val after = search.trimStart()
            if (!after.startsWith("=")) continue
            val value = after.substring(1)
            val end = value.indexOf("};")
            if (end < 0) continue
            val parsed = runCatching {
                json.parseToJsonElement(value.substring(0, end + 1)).jsonObject
            }.getOrNull()
            if (parsed != null) return parsed
        }
    }

    internal fun stream(episode: JsonObject, label: String?, access: Access): Stream? {
        val tracks = episode["tracks"]?.jsonArray?.mapNotNull { it as? JsonObject }.orEmpty()
        var track: JsonObject? = null
        if (label != null) {
            track = tracks.firstOrNull { it["label"]?.jsonPrimitive?.content == label }
        }
        if (track == null) track = tracks.firstOrNull { isUkrainian(it) && isDub(it) }
        if (track == null) track = tracks.firstOrNull { isUkrainian(it) }
        if (track == null) track = tracks.firstOrNull { isDub(it) }
        if (track == null && tracks.isNotEmpty()) track = tracks[0]

        val rawUrl = track?.get("hls_url")?.jsonPrimitive?.content
            ?: episode["hls_master_url"]?.jsonPrimitive?.content
            ?: return null

        val sub = subtitle(episode, track)
        val subtitles = if (sub != null) {
            sub["url"]?.jsonPrimitive?.content?.let { listOf(authorize(it, access)) }.orEmpty()
        } else {
            emptyList()
        }
        val delayMs = sub?.get("offset_ms")?.jsonPrimitive?.longOrNull ?: 0L
        return Stream(
            url = authorize(rawUrl, access),
            subtitles = subtitles,
            subtitleDelayMs = delayMs,
        )
    }

    private fun isUkrainian(t: JsonObject): Boolean {
        val lang = t["language"]?.jsonPrimitive?.content ?: return false
        return lang == "uk" || lang == "ukr" || lang == "ua"
    }

    private fun isDub(t: JsonObject): Boolean {
        val kind = t["track_type"]?.jsonPrimitive?.content ?: return false
        return kind.contains("dub")
    }

    private fun subtitle(episode: JsonObject, track: JsonObject?): JsonObject? {
        val subtitles = episode["subtitles"]?.jsonArray?.mapNotNull { it as? JsonObject }.orEmpty()
        val dubbed = track?.get("language")?.jsonPrimitive?.content == "uk"
        if (dubbed) {
            val studio = track?.get("label")?.jsonPrimitive?.content
            return subtitles.firstOrNull { s ->
                isUkrainianSub(s) && isKind(s, "signs") &&
                    s["voice_studio_name"]?.jsonPrimitive?.content == studio
            }
        }
        var defaultSub: JsonObject? = null
        var ukrainian: JsonObject? = null
        var first: JsonObject? = null
        for (s in subtitles) {
            if (!isKind(s, "full")) continue
            if (first == null) first = s
            if (ukrainian == null && isUkrainianSub(s)) ukrainian = s
            if (defaultSub == null && isUkrainianSub(s) &&
                s["is_default"]?.jsonPrimitive?.booleanOrNull == true
            ) {
                defaultSub = s
            }
        }
        return defaultSub ?: ukrainian ?: first
    }

    private fun isUkrainianSub(s: JsonObject): Boolean =
        s["language"]?.jsonPrimitive?.content == "uk"

    private fun isKind(s: JsonObject, kind: String): Boolean =
        s["kind"]?.jsonPrimitive?.content == kind

    internal fun authorize(url: String, access: Access): String {
        if (!url.startsWith(access.mediaOrigin)) return url
        val rest = url.substring(access.mediaOrigin.length)
        if (!rest.startsWith("/")) return url
        val separator = if (url.contains('?')) "&" else "?"
        return "${url}${separator}token=${access.mediaToken}"
    }
}
