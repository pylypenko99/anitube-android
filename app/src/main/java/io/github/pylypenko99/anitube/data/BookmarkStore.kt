package io.github.pylypenko99.anitube.data

import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
enum class BookmarkStatus(val label: String) {
    WATCHING("Дивлюся"),
    PLANNED("Заплановано"),
    COMPLETED("Переглянуто"),
    FAVORITE("Улюблені"),
    DROPPED("Кинуто"),
}

@Serializable
data class BookmarkEntry(
    val url: String,
    val title: String,
    val posterUrl: String? = null,
    val status: BookmarkStatus,
    val updatedAt: Long = 0L,
    val lastKnownEpisodes: Int = 0,
    val lastEpisodeTitle: String? = null,
)

@Serializable
private data class BookmarkDocument(
    val bookmarks: List<BookmarkEntry> = emptyList(),
)

class BookmarkStore(private val file: File?) {
    private val lock = Any()
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val _entries = MutableStateFlow(loadInitial())
    val entries: StateFlow<List<BookmarkEntry>> = _entries.asStateFlow()

    private fun loadInitial(): List<BookmarkEntry> {
        val f = file ?: return emptyList()
        if (!f.exists()) return emptyList()
        val text = runCatching { f.readText() }.getOrNull() ?: return emptyList()
        return runCatching {
            json.decodeFromString(BookmarkDocument.serializer(), text).bookmarks
                .sortedByDescending { it.updatedAt }
        }.getOrDefault(emptyList())
    }

    fun get(url: String): BookmarkEntry? =
        synchronized(lock) { _entries.value.firstOrNull { it.url == url } }

    fun setStatus(
        url: String,
        title: String,
        posterUrl: String?,
        status: BookmarkStatus,
        episodeCount: Int? = null,
        lastEpisodeTitle: String? = null,
        nowSeconds: Long = System.currentTimeMillis() / 1000L,
    ) {
        synchronized(lock) {
            val current = _entries.value.toMutableList()
            val idx = current.indexOfFirst { it.url == url }
            val existing = if (idx >= 0) current.removeAt(idx) else null
            val entry = BookmarkEntry(
                url = url,
                title = title.ifEmpty { existing?.title ?: url },
                posterUrl = posterUrl ?: existing?.posterUrl,
                status = status,
                updatedAt = nowSeconds,
                lastKnownEpisodes = episodeCount ?: existing?.lastKnownEpisodes ?: 0,
                lastEpisodeTitle = lastEpisodeTitle ?: existing?.lastEpisodeTitle,
            )
            current.add(0, entry)
            _entries.value = current
            saveLocked(current)
        }
    }

    fun updateEpisodeSnapshot(url: String, episodeCount: Int, lastEpisodeTitle: String?) {
        synchronized(lock) {
            val current = _entries.value.toMutableList()
            val idx = current.indexOfFirst { it.url == url }
            if (idx < 0) return
            val existing = current[idx]
            if (existing.lastKnownEpisodes == episodeCount && existing.lastEpisodeTitle == lastEpisodeTitle) return
            current[idx] = existing.copy(
                lastKnownEpisodes = episodeCount,
                lastEpisodeTitle = lastEpisodeTitle ?: existing.lastEpisodeTitle,
            )
            _entries.value = current
            saveLocked(current)
        }
    }

    fun remove(url: String): BookmarkEntry? {
        synchronized(lock) {
            val current = _entries.value.toMutableList()
            val idx = current.indexOfFirst { it.url == url }
            if (idx < 0) return null
            val removed = current.removeAt(idx)
            _entries.value = current
            saveLocked(current)
            return removed
        }
    }

    fun restore(entry: BookmarkEntry) {
        synchronized(lock) {
            val current = _entries.value.toMutableList()
            current.removeAll { it.url == entry.url }
            current.add(entry)
            current.sortByDescending { it.updatedAt }
            _entries.value = current
            saveLocked(current)
        }
    }

    private fun saveLocked(list: List<BookmarkEntry>) {
        val f = file ?: return
        val parent = f.parentFile
        if (parent != null && !parent.exists()) parent.mkdirs()
        val encoded = json.encodeToString(BookmarkDocument.serializer(), BookmarkDocument(bookmarks = list))
        val tmp = File(f.parentFile, "${f.name}.${System.nanoTime()}.tmp")
        runCatching {
            tmp.writeText(encoded)
            if (!tmp.renameTo(f)) {
                f.writeText(encoded)
                tmp.delete()
            }
        }
    }
}
