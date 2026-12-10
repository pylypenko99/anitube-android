package io.github.pylypenko99.anitube.data.hosts

import io.github.pylypenko99.anitube.data.SiteConstants
import io.github.pylypenko99.anitube.data.SiteException
import io.github.pylypenko99.anitube.data.Stream
import io.github.pylypenko99.anitube.data.UrlUtils
import java.math.BigInteger
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

object MegaHost {
    private const val API_URL = "https://g.api.mega.co.nz/cs?id=0"
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    class FileKey(
        val aes: ByteArray,
        val iv: ByteArray,
    ) {
        fun cipher(offset: Long): AesCtrCipher = AesCtrCipher(aes, iv, offset)

        companion object {
            fun unpack(key32: ByteArray): FileKey {
                require(key32.size == 32)
                val aes = ByteArray(16)
                for (i in 0 until 16) {
                    aes[i] = ((key32[i].toInt() and 0xFF) xor (key32[i + 16].toInt() and 0xFF)).toByte()
                }
                val iv = ByteArray(16)
                System.arraycopy(key32, 16, iv, 0, 8)
                return FileKey(aes, iv)
            }
        }
    }

    class AesCtrCipher(
        aesKey: ByteArray,
        ivBytes: ByteArray,
        private var pos: Long,
    ) {
        private val ecb: Cipher = Cipher.getInstance("AES/ECB/NoPadding").apply {
            init(Cipher.ENCRYPT_MODE, SecretKeySpec(aesKey, "AES"))
        }
        private val baseCounter = BigInteger(1, ivBytes)
        private val twoPow128 = BigInteger.ONE.shiftLeft(128)

        fun apply(data: ByteArray, length: Int = data.size) {
            val counterBlock = ByteArray(16)
            val keystream = ByteArray(16)
            var i = 0
            while (i < length) {
                val blockIndex = pos / 16L
                val counter = baseCounter.add(BigInteger.valueOf(blockIndex)).mod(twoPow128)
                writeCounter16(counter, counterBlock)
                ecb.doFinal(counterBlock, 0, 16, keystream, 0)

                val offset = (pos % 16L).toInt()
                val take = minOf(length - i, 16 - offset)
                for (t in 0 until take) {
                    data[i + t] = ((data[i + t].toInt() and 0xFF) xor (keystream[offset + t].toInt() and 0xFF)).toByte()
                }
                pos += take
                i += take
            }
        }

        private fun writeCounter16(value: BigInteger, out: ByteArray) {
            out.fill(0)
            val bytes = value.toByteArray()
            val srcStart = if (bytes.size > 16) bytes.size - 16 else 0
            val copyLen = minOf(bytes.size, 16)
            System.arraycopy(bytes, srcStart, out, 16 - copyLen, copyLen)
        }
    }

    data class ParsedLink(val handle: String, val key: FileKey)
    data class Downloaded(val url: String, val size: Long)
    data class ByteRange(val start: Long, val end: Long)

    fun link(url: String): ParsedLink? {
        val hashIdx = url.indexOf('#')
        if (hashIdx < 0) return null
        val head = url.substring(0, hashIdx)
        val tail = url.substring(hashIdx + 1)

        val handle: String
        val keyText: String
        if (tail.startsWith("!")) {
            val bang = tail.indexOf('!', startIndex = 1)
            if (bang < 0) return null
            handle = tail.substring(1, bang)
            keyText = tail.substring(bang + 1)
        } else {
            val path = head.trimEnd('/')
            val slash = path.lastIndexOf('/')
            handle = if (slash >= 0) path.substring(slash + 1) else path
            keyText = tail
        }

        val trimmedKey = keyText.trimEnd('=')
        val decoded = runCatching { Base64.getUrlDecoder().decode(trimmedKey) }.getOrNull() ?: return null
        if (decoded.size != 32) return null
        if (handle.isEmpty() || !handle.all { it.isLetterOrDigit() || it == '-' || it == '_' }) return null
        return ParsedLink(handle = handle, key = FileKey.unpack(decoded))
    }

    fun resolve(client: OkHttpClient, embed: String, proxy: MegaProxy): Stream {
        val parsed = link(embed) ?: throw SiteException("у посиланні немає ключа файлу")
        val body = """[{"a":"g","g":1,"ssl":2,"p":"${parsed.handle}"}]"""
        val req = Request.Builder()
            .url(API_URL)
            .post(body.toRequestBody("application/json".toMediaType()))
            .header("User-Agent", SiteConstants.USER_AGENT)
            .build()
        val responseBody = Hosts.executeText(client, req)
        val downloaded = download(responseBody)
        val localUrl = proxy.add(downloaded.url, downloaded.size, parsed.key)
        return Stream(url = localUrl)
    }

    fun download(body: String): Downloaded {
        val parsed = try {
            json.parseToJsonElement(body)
        } catch (e: Exception) {
            throw SiteException("незрозуміла відповідь MEGA: ${e.javaClass.simpleName}", e)
        }
        val item: JsonElement = if (parsed is JsonArray && parsed.isNotEmpty()) parsed[0] else parsed
        val errCode = (item as? JsonPrimitive)?.longOrNull
            ?: ((item as? JsonObject)?.get("e") as? JsonPrimitive)?.longOrNull
        if (errCode != null) apiError(errCode)

        val obj = item as? JsonObject
        val url = obj?.get("g")?.jsonPrimitive?.content
            ?.takeIf { UrlUtils.isHttp(it) }
            ?: throw SiteException("MEGA не віддав адресу завантаження")
        val size = obj["s"]?.jsonPrimitive?.longOrNull
            ?: throw SiteException("MEGA не повідомив розмір файлу")
        return Downloaded(url = url, size = size)
    }

    fun apiError(code: Long): Nothing {
        when (code) {
            -9L -> throw SiteException("файл видалено або посилання недійсне")
            -11L, -16L -> throw SiteException("файл заблоковано")
            -17L -> throw SiteException("вичерпано ліміт завантаження MEGA, спробуйте пізніше")
            -3L, -4L, -6L -> throw SiteException("MEGA перевантажено, спробуйте пізніше")
            else -> throw SiteException("MEGA відповів помилкою $code")
        }
    }

    fun byteRange(value: String, size: Long): ByteRange? {
        if (!value.startsWith("bytes=")) return null
        val first = value.removePrefix("bytes=").split(',').firstOrNull()?.trim() ?: return null
        val dash = first.indexOf('-')
        if (dash < 0 || size <= 0L) return null
        val head = first.substring(0, dash)
        val tail = first.substring(dash + 1)
        val last = size - 1L
        val start: Long
        val end: Long
        if (head.isEmpty()) {
            val suffix = tail.toLongOrNull() ?: return null
            start = size - minOf(suffix, size)
            end = last
        } else {
            start = head.toLongOrNull() ?: return null
            end = if (tail.isEmpty()) last else minOf(tail.toLongOrNull() ?: return null, last)
        }
        if (start > end) return null
        return ByteRange(start = start, end = end)
    }
}
