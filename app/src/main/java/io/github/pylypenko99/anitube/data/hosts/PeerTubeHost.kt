package io.github.pylypenko99.anitube.data.hosts

import io.github.pylypenko99.anitube.data.SiteConstants
import io.github.pylypenko99.anitube.data.SiteException
import io.github.pylypenko99.anitube.data.Stream
import io.github.pylypenko99.anitube.data.UrlUtils
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

object PeerTubeHost {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private data class AudioTrack(val id: String, val url: String)
    private data class VariantCandidate(val pixels: Long, val url: String, val audioUrl: String?)
    private data class PendingVariant(val pixels: Long, val audioGroup: String?)

    fun resolve(client: OkHttpClient, embed: String): Stream {
        val part = Hosts.peerTubeVideo(embed) ?: throw SiteException("незрозуміла адреса відео")
        val apiUrl = "${part.origin}/api/v1/videos/${part.id}"
        val apiBody = Hosts.executeText(
            client,
            Request.Builder().url(apiUrl).header("User-Agent", SiteConstants.USER_AGENT).build(),
        )
        val parsed = try {
            json.parseToJsonElement(apiBody).jsonObject
        } catch (e: Exception) {
            throw SiteException("незрозуміла відповідь інстансу: ${e.javaClass.simpleName}", e)
        }

        val master = masterPlaylist(parsed)
        if (master == null) {
            val fileUrl = bestFile(parsed)
                ?: throw SiteException("інстанс не віддав файлів відео")
            return Stream(url = fileUrl)
        }

        val masterBody = try {
            Hosts.executeText(
                client,
                Request.Builder().url(master).header("User-Agent", SiteConstants.USER_AGENT).build(),
            )
        } catch (e: SiteException) {
            throw SiteException("інстанс не віддав плейлист: ${e.message}", e)
        }
        return variant(masterBody, master) ?: throw SiteException("у відео немає варіантів")
    }

    private fun masterPlaylist(api: JsonObject): String? {
        val playlists = api["streamingPlaylists"]?.jsonArray ?: return null
        for (el in playlists) {
            val obj = el as? JsonObject ?: continue
            val url = obj["playlistUrl"]?.jsonPrimitive?.content
            if (!url.isNullOrEmpty()) return url
        }
        return null
    }

    fun variant(master: String, masterUrl: String): Stream? {
        val audioTracks = mutableListOf<AudioTrack>()
        val lines = master.split('\n').map { it.trimEnd('\r') }

        for (line in lines) {
            if (!line.startsWith("#EXT-X-MEDIA:TYPE=AUDIO")) continue
            val group = attribute(line, "GROUP-ID") ?: continue
            val uri = attribute(line, "URI") ?: continue
            audioTracks.add(AudioTrack(id = group, url = absolute(masterUrl, uri)))
        }

        var best: VariantCandidate? = null
        var pending: PendingVariant? = null
        for (line in lines) {
            if (line.startsWith("#EXT-X-STREAM-INF")) {
                var pixels = 0L
                val res = attribute(line, "RESOLUTION")
                if (res != null) {
                    val parts = res.split('x', limit = 2)
                    if (parts.size == 2) {
                        val w = parts[0].toLongOrNull()
                        val h = parts[1].toLongOrNull()
                        if (w != null && h != null) {
                            pixels = w * h
                        }
                    }
                }
                pending = PendingVariant(pixels = pixels, audioGroup = attribute(line, "AUDIO"))
            } else if (line.trim().isNotEmpty() && !line.startsWith("#")) {
                val info = pending ?: continue
                pending = null
                if (best == null || info.pixels >= best.pixels) {
                    val audioUrl = info.audioGroup?.let { group ->
                        audioTracks.lastOrNull { it.id == group }?.url
                    }
                    best = VariantCandidate(
                        pixels = info.pixels,
                        url = absolute(masterUrl, line.trim()),
                        audioUrl = audioUrl,
                    )
                }
            }
        }

        val winner = best ?: return null
        return Stream(
            url = winner.url,
            audio = listOfNotNull(winner.audioUrl),
        )
    }

    fun bestFile(api: JsonObject): String? {
        var bestPixels = 0L
        var bestUrl: String? = null
        val files = api["files"]?.jsonArray ?: return null
        for (el in files) {
            val obj = el as? JsonObject ?: continue
            val url = obj["fileUrl"]?.jsonPrimitive?.content ?: continue
            val pixels = (obj["resolution"] as? JsonObject)?.get("id")?.jsonPrimitive?.longOrNull ?: 0L
            if (bestUrl == null || pixels >= bestPixels) {
                bestPixels = pixels
                bestUrl = url
            }
        }
        return bestUrl
    }

    fun attribute(line: String, key: String): String? {
        val target = "$key="
        var i = 0
        while (i + target.length <= line.length) {
            if (!line.regionMatches(i, target, 0, target.length)) {
                i++
                continue
            }
            val rest = line.substring(i + target.length)
            val quoted = rest.startsWith("\"")
            val body = if (quoted) rest.substring(1) else rest
            val end = if (quoted) {
                val q = body.indexOf('"')
                if (q < 0) return null else q
            } else {
                val c = body.indexOf(',')
                if (c < 0) body.length else c
            }
            return body.substring(0, end)
        }
        return null
    }

    fun absolute(base: String, uri: String): String {
        if (UrlUtils.isHttp(uri)) return uri
        if (uri.startsWith("/")) {
            val schemeEnd = base.indexOf("://")
            if (schemeEnd >= 0) {
                val pathStart = base.indexOf('/', startIndex = schemeEnd + 3)
                if (pathStart >= 0) {
                    return base.substring(0, pathStart) + uri
                }
            }
        }
        val slash = base.lastIndexOf('/')
        val dir = if (slash >= 0) base.substring(0, slash + 1) else ""
        return dir + uri
    }
}
