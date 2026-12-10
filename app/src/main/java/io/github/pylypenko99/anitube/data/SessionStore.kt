package io.github.pylypenko99.anitube.data

import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

@Serializable
data class Session(
    val name: String = "",
    val profile: String? = null,
    val userAgent: String = "",
    val cookies: List<Cookie> = emptyList(),
) {
    fun label(): String = name.ifEmpty { "увійдено" }

    fun cookieHeader(): String = formatCookieHeader(cookies)

    companion object {
        fun formatCookieHeader(cookies: List<Cookie>): String =
            cookies.joinToString("; ") { "${it.name}=${it.value}" }

        /** Analytics and Cloudflare cookies that should not be copied across clients. */
        fun isIrrelevantCookie(name: String): Boolean =
            name.startsWith("_ga") ||
                name == "_gid" ||
                name.startsWith("__cf") ||
                name.startsWith("cf_")

        fun parseCookieString(raw: String?): List<Cookie> {
            if (raw.isNullOrBlank()) return emptyList()
            val out = mutableListOf<Cookie>()
            for (part in raw.split(';')) {
                val eq = part.indexOf('=')
                if (eq <= 0) continue
                val name = part.substring(0, eq).trim()
                val value = part.substring(eq + 1).trim()
                if (name.isEmpty() || value.isEmpty() || isIrrelevantCookie(name)) continue
                out.add(Cookie(name = name, value = value))
            }
            return out
        }

        internal fun decode(text: String): Session? {
            val json = Json { ignoreUnknownKeys = true; isLenient = true }
            val root = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull() ?: return null
            val userAgent = root["user_agent"]?.jsonPrimitive?.content
                ?: root["userAgent"]?.jsonPrimitive?.content
                ?: return null
            if (userAgent.isEmpty()) return null
            val cookiesEl = root["cookies"] ?: return null
            val cookiesArr = cookiesEl as? JsonArray ?: return null
            val cookies = mutableListOf<Cookie>()
            for (el in cookiesArr) {
                when (el) {
                    is JsonArray -> {
                        if (el.size != 2) continue
                        val n = el[0].jsonPrimitive.content
                        val v = el[1].jsonPrimitive.content
                        if (n.isNotEmpty() && v.isNotEmpty()) cookies.add(Cookie(n, v))
                    }
                    is JsonObject -> {
                        val n = el["name"]?.jsonPrimitive?.content.orEmpty()
                        val v = el["value"]?.jsonPrimitive?.content.orEmpty()
                        if (n.isNotEmpty() && v.isNotEmpty()) cookies.add(Cookie(n, v))
                    }
                    else -> Unit
                }
            }
            if (cookies.isEmpty()) return null
            val name = root["name"]?.jsonPrimitive?.content.orEmpty()
            val profile = root["profile"]?.jsonPrimitive?.content?.takeIf { it.isNotEmpty() }
            return Session(
                name = name,
                profile = profile,
                userAgent = userAgent,
                cookies = cookies,
            )
        }
    }
}

class SessionStore(private val file: File?) {
    private val lock = Any()
    private val json = Json { ignoreUnknownKeys = true }
    private val _session = MutableStateFlow(loadInitial())
    val session: StateFlow<Session?> = _session.asStateFlow()

    private fun loadInitial(): Session? {
        val f = file ?: return null
        if (!f.exists()) return null
        val text = runCatching { f.readText() }.getOrNull() ?: return null
        return Session.decode(text)
    }

    fun save(session: Session) {
        synchronized(lock) {
            _session.value = session
            val f = file ?: return
            val parent = f.parentFile
            if (parent != null && !parent.exists()) parent.mkdirs()
            val encoded = json.encodeToString(Session.serializer(), session)
            val tmp = File(f.parentFile, "${f.name}.tmp")
            runCatching {
                tmp.writeText(encoded)
                if (!tmp.renameTo(f)) {
                    f.writeText(encoded)
                    tmp.delete()
                }
            }
        }
    }

    fun forget() {
        synchronized(lock) {
            _session.value = null
            file?.let { runCatching { it.delete() } }
        }
    }
}
