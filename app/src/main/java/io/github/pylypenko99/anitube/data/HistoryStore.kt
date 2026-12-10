package io.github.pylypenko99.anitube.data

import java.io.File
import kotlin.math.roundToLong
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

@Serializable
data class ResumePoint(
    val title: String = "",
    val url: String = "",
    val position: Double? = null,
    val duration: Double? = null,
) {
    fun same(episode: Episode): Boolean =
        title == episode.title || url == episode.url
}

@Serializable
data class HistoryEntry(
    val url: String,
    val title: String = "",
    val posterUrl: String? = null,
    val updated: Long = 0L,
    val group: List<String> = emptyList(),
    val total: Int = 0,
    @SerialName("resume")
    val resume: ResumePoint = ResumePoint(),
    val watched: List<String> = emptyList(),
) {
    data class ResumeLocation(val groupIndex: Int, val episodeIndex: Int)

    fun isWatched(episode: Episode): Boolean =
        watched.any { it == episode.title }

    fun inProgress(episode: Episode): Boolean =
        resume.same(episode) && resume.position != null

    fun resumePosition(episode: Episode): Double? =
        if (resume.same(episode)) resume.position else null

    fun resumeIn(groups: List<Group>): ResumeLocation? {
        val gIndex = groups.indexOfFirst { it.path == group }
        if (gIndex < 0) return null
        val episodes = groups[gIndex].episodes
        if (episodes.isEmpty()) return null
        val eIndex = episodes.indexOfFirst { resume.same(it) }
        if (eIndex < 0) return null
        val done = resume.position == null && isWatched(episodes[eIndex])
        return if (done) {
            ResumeLocation(gIndex, minOf(eIndex + 1, episodes.size - 1))
        } else {
            ResumeLocation(gIndex, eIndex)
        }
    }

    fun summary(): String {
        val parts = mutableListOf<String>()
        val pos = resume.position
        if (pos != null) {
            val durText = resume.duration?.let { " / ${HistoryStore.clock(it)}" }.orEmpty()
            parts.add("зупинилися на «${resume.title}» · ${HistoryStore.clock(pos)}$durText")
        }
        val watchedCount = watched.size
        if (watchedCount > 0) {
            if (total == 0) {
                parts.add("переглянуто $watchedCount")
            } else {
                parts.add("переглянуто $watchedCount з $total")
            }
        }
        return parts.joinToString(" · ")
    }

    fun progress(): String {
        val pos = resume.position
        if (pos != null) {
            return "▶ ${resume.title} · ${HistoryStore.clock(pos)}"
        }
        val watchedCount = watched.size
        return when {
            watchedCount == 0 -> "▶ ${resume.title}"
            total == 0 -> "✓ $watchedCount"
            else -> "✓ $watchedCount з $total"
        }
    }

    val groupLabel: String
        get() = if (group.isEmpty()) "" else group.joinToString(" · ") { it.removePrefix("ПЛЕЄР ") }
}

@Serializable
private data class HistoryDocument(
    val anime: List<HistoryEntry> = emptyList(),
)

class HistoryStore(private val file: File?) {
    private val lock = Any()
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val _entries = MutableStateFlow(loadInitial())
    val entries: StateFlow<List<HistoryEntry>> = _entries.asStateFlow()

    private fun loadInitial(): List<HistoryEntry> {
        val f = file ?: return emptyList()
        if (!f.exists()) return emptyList()
        val text = runCatching { f.readText() }.getOrNull() ?: return emptyList()
        return try {
            decode(text)
        } catch (_: Exception) {
            val bad = File(f.parentFile, "${f.name}.bad")
            runCatching { f.renameTo(bad) }
            emptyList()
        }
    }

    fun get(animeUrl: String): HistoryEntry? =
        synchronized(lock) { _entries.value.firstOrNull { it.url == animeUrl } }

    fun started(
        animeUrl: String,
        title: String,
        posterUrl: String?,
        groupPath: List<String>,
        episode: Episode,
        total: Int,
        nowSeconds: Long = System.currentTimeMillis() / 1000L,
    ) {
        synchronized(lock) {
            val current = _entries.value.toMutableList()
            val existingIdx = current.indexOfFirst { it.url == animeUrl }
            val existing = if (existingIdx >= 0) current.removeAt(existingIdx) else null
            val nextResume = if (existing != null && existing.resume.same(episode)) {
                existing.resume.copy(title = episode.title, url = episode.url)
            } else {
                ResumePoint(title = episode.title, url = episode.url)
            }
            val updatedEntry = HistoryEntry(
                url = animeUrl,
                title = title.ifEmpty { existing?.title ?: animeUrl },
                posterUrl = posterUrl ?: existing?.posterUrl,
                updated = nowSeconds,
                group = groupPath,
                total = total,
                resume = nextResume,
                watched = existing?.watched.orEmpty(),
            )
            current.add(0, updatedEntry)
            while (current.size > LIMIT) {
                current.removeAt(current.lastIndex)
            }
            _entries.value = current
            saveLocked(current)
        }
    }

    fun updatePosition(
        animeUrl: String,
        episode: Episode,
        position: Double?,
        duration: Double?,
    ) {
        synchronized(lock) {
            val current = _entries.value.toMutableList()
            val idx = current.indexOfFirst { it.url == animeUrl }
            if (idx < 0) return
            val entry = current[idx]
            if (!entry.resume.same(episode)) return
            val p = finite(position)
            val d = finite(duration)
            val newPos = p ?: entry.resume.position
            val newDur = d ?: entry.resume.duration
            if (newPos == entry.resume.position && newDur == entry.resume.duration) return
            current[idx] = entry.copy(
                resume = entry.resume.copy(position = newPos, duration = newDur),
            )
            _entries.value = current
            saveLocked(current)
        }
    }

    fun finished(animeUrl: String, episodeTitle: String) {
        synchronized(lock) {
            val current = _entries.value.toMutableList()
            val idx = current.indexOfFirst { it.url == animeUrl }
            if (idx < 0) return
            val entry = current[idx]
            val newWatched = if (entry.watched.contains(episodeTitle)) {
                entry.watched
            } else {
                entry.watched + episodeTitle
            }
            val newResume = if (entry.resume.title == episodeTitle) {
                entry.resume.copy(position = null, duration = null)
            } else {
                entry.resume
            }
            current[idx] = entry.copy(watched = newWatched, resume = newResume)
            _entries.value = current
            saveLocked(current)
        }
    }

    fun toggleWatched(
        animeUrl: String,
        title: String,
        posterUrl: String?,
        groupPath: List<String>,
        episode: Episode,
        total: Int,
    ) {
        synchronized(lock) {
            val current = _entries.value.toMutableList()
            val idx = current.indexOfFirst { it.url == animeUrl }
            if (idx < 0) {
                val entry = HistoryEntry(
                    url = animeUrl,
                    title = title,
                    posterUrl = posterUrl,
                    updated = System.currentTimeMillis() / 1000L,
                    group = groupPath,
                    total = total,
                    resume = ResumePoint(title = episode.title, url = episode.url),
                    watched = listOf(episode.title),
                )
                current.add(0, entry)
                if (current.size > LIMIT) current.removeAt(current.lastIndex)
                _entries.value = current
                saveLocked(current)
                return
            }
            val entry = current[idx]
            val already = entry.watched.contains(episode.title)
            val newWatched = if (already) {
                entry.watched.filterNot { it == episode.title }
            } else {
                entry.watched + episode.title
            }
            val newResume = if (!already && entry.resume.same(episode)) {
                entry.resume.copy(position = null, duration = null)
            } else {
                entry.resume
            }
            current[idx] = entry.copy(watched = newWatched, resume = newResume)
            _entries.value = current
            saveLocked(current)
        }
    }

    fun remove(animeUrl: String): HistoryEntry? {
        synchronized(lock) {
            val current = _entries.value.toMutableList()
            val idx = current.indexOfFirst { it.url == animeUrl }
            if (idx < 0) return null
            val removed = current.removeAt(idx)
            _entries.value = current
            saveLocked(current)
            return removed
        }
    }

    fun restore(entry: HistoryEntry) {
        synchronized(lock) {
            val current = _entries.value.toMutableList()
            current.removeAll { it.url == entry.url }
            current.add(entry)
            current.sortByDescending { it.updated }
            while (current.size > LIMIT) current.removeAt(current.lastIndex)
            _entries.value = current
            saveLocked(current)
        }
    }

    fun saveNow() {
        synchronized(lock) {
            saveLocked(_entries.value)
        }
    }

    fun markPreviousWatched(
        animeUrl: String,
        title: String,
        posterUrl: String?,
        groupPath: List<String>,
        episodes: List<Episode>,
        upToIndexExclusive: Int,
        nowSeconds: Long = System.currentTimeMillis() / 1000L,
    ) {
        if (upToIndexExclusive <= 0 || episodes.isEmpty()) return
        val toMark = episodes.take(upToIndexExclusive).map { it.title }
        synchronized(lock) {
            val current = _entries.value.toMutableList()
            val idx = current.indexOfFirst { it.url == animeUrl }
            val existing = if (idx >= 0) current.removeAt(idx) else null
            val mergedWatched = (existing?.watched.orEmpty() + toMark).distinct()
            val currentEp = episodes.getOrNull(upToIndexExclusive) ?: episodes.last()
            val resume = if (existing != null) {
                if (existing.resume.title in toMark) {
                    existing.resume.copy(position = null, duration = null)
                } else {
                    existing.resume
                }
            } else {
                ResumePoint(title = currentEp.title, url = currentEp.url)
            }
            val updated = HistoryEntry(
                url = animeUrl,
                title = title.ifEmpty { existing?.title ?: animeUrl },
                posterUrl = posterUrl ?: existing?.posterUrl,
                updated = maxOf(existing?.updated ?: 0L, nowSeconds),
                group = if (groupPath.isNotEmpty()) groupPath else existing?.group.orEmpty(),
                total = episodes.size,
                resume = resume,
                watched = mergedWatched,
            )
            current.add(0, updated)
            current.sortByDescending { it.updated }
            while (current.size > LIMIT) current.removeAt(current.lastIndex)
            _entries.value = current
            saveLocked(current)
        }
    }

    fun exportJson(): String = synchronized(lock) {
        json.encodeToString(HistoryDocument.serializer(), HistoryDocument(anime = _entries.value))
    }

    /** Parses and merges an exported history JSON (compatible with anitube-tui-zig). */
    fun importJson(text: String): Int {
        val incoming = decode(text)
        synchronized(lock) {
            val byUrl = _entries.value.associateBy { it.url }.toMutableMap()
            for (item in incoming) {
                val existing = byUrl[item.url]
                if (existing == null) {
                    byUrl[item.url] = item
                } else {
                    val primary = if (item.updated >= existing.updated) item else existing
                    val secondary = if (item.updated >= existing.updated) existing else item
                    byUrl[item.url] = primary.copy(
                        posterUrl = primary.posterUrl ?: secondary.posterUrl,
                        watched = (existing.watched + item.watched).distinct(),
                    )
                }
            }
            val merged = byUrl.values.sortedByDescending { it.updated }.take(LIMIT)
            _entries.value = merged
            saveLocked(merged)
        }
        return incoming.size
    }

    private fun saveLocked(list: List<HistoryEntry>) {
        val f = file ?: return
        val parent = f.parentFile
        if (parent != null && !parent.exists()) parent.mkdirs()
        val encoded = json.encodeToString(HistoryDocument.serializer(), HistoryDocument(anime = list))
        val tmp = File(f.parentFile, "${f.name}.${System.nanoTime()}.tmp")
        runCatching {
            tmp.writeText(encoded)
            if (!tmp.renameTo(f)) {
                f.writeText(encoded)
                tmp.delete()
            }
        }
    }

    companion object {
        const val LIMIT = 200
        private const val MAX_SECONDS = 1e7

        fun nearEnd(positionSec: Double, durationSec: Double): Boolean =
            durationSec > 0.0 && positionSec >= durationSec * 0.9 && (durationSec - positionSec) <= 180.0

        fun finite(value: Double?): Double? {
            val v = value ?: return null
            return if (!v.isFinite() || v < 0.0 || v > MAX_SECONDS) null else v
        }

        fun clock(seconds: Double): String {
            val total = if (seconds > 0.0) seconds.roundToLong() else 0L
            val hours = total / 3600L
            val minutes = (total / 60L) % 60L
            val secs = total % 60L
            return if (hours == 0L) {
                "%02d:%02d".format(minutes, secs)
            } else {
                "%d:%02d:%02d".format(hours, minutes, secs)
            }
        }

        /** Tolerant decoder: skips malformed items while keeping valid entries (throws on non-JSON). */
        internal fun decode(text: String): List<HistoryEntry> {
            val json = Json { ignoreUnknownKeys = true; isLenient = true }
            val root = json.parseToJsonElement(text).jsonObject
            val animeArr = root["anime"] as? JsonArray ?: return emptyList()
            val out = mutableListOf<HistoryEntry>()
            for (el in animeArr) {
                val item = el as? JsonObject ?: continue
                val url = item["url"]?.jsonPrimitive?.content?.takeIf { it.isNotEmpty() } ?: continue
                val resumeObj = item["resume"] as? JsonObject ?: continue
                val resumeTitle = resumeObj["title"]?.jsonPrimitive?.content ?: continue
                val storedTitle = item["title"]?.jsonPrimitive?.content.orEmpty()
                val posterUrl = item["posterUrl"]?.jsonPrimitive?.content?.takeIf { it.isNotEmpty() }
                val updated = item["updated"]?.jsonPrimitive?.longOrNull ?: 0L
                val total = item["total"]?.jsonPrimitive?.longOrNull?.toInt() ?: 0
                val resumeUrl = resumeObj["url"]?.jsonPrimitive?.content.orEmpty()
                val pos = finite(resumeObj["position"]?.jsonPrimitive?.doubleOrNull)
                val dur = finite(resumeObj["duration"]?.jsonPrimitive?.doubleOrNull)
                val group = (item["group"] as? JsonArray)
                    ?.mapNotNull { runCatching { it.jsonPrimitive.content }.getOrNull() }
                    .orEmpty()
                val watched = (item["watched"] as? JsonArray)
                    ?.mapNotNull { runCatching { it.jsonPrimitive.content }.getOrNull() }
                    .orEmpty()
                out.add(
                    HistoryEntry(
                        url = url,
                        title = storedTitle.ifEmpty { url },
                        posterUrl = posterUrl,
                        updated = updated,
                        group = group,
                        total = total,
                        resume = ResumePoint(
                            title = resumeTitle,
                            url = resumeUrl,
                            position = pos,
                            duration = dur,
                        ),
                        watched = watched,
                    ),
                )
            }
            return out.sortedByDescending { it.updated }.take(LIMIT)
        }
    }
}
