package io.github.pylypenko99.anitube.data.hosts

import io.github.pylypenko99.anitube.data.SiteConstants
import io.github.pylypenko99.anitube.data.SiteException
import io.github.pylypenko99.anitube.data.Stream
import java.io.IOException
import java.net.SocketTimeoutException
import okhttp3.OkHttpClient
import okhttp3.Request

object GdriveHost {
    fun fileId(embed: String): String? {
        val marker = "/file/d/"
        val idx = embed.indexOf(marker)
        if (idx < 0) return null
        val tail = embed.substring(idx + marker.length)
        val id = tail.split('/', '?', '#').firstOrNull().orEmpty()
        return id.ifEmpty { null }
    }

    fun downloadUrl(id: String): String =
        "https://drive.usercontent.google.com/download?id=$id&export=download&confirm=t"

    fun resolve(client: OkHttpClient, embed: String): Stream {
        val id = fileId(embed) ?: throw SiteException("незрозуміла адреса файлу")
        val url = downloadUrl(id)
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", SiteConstants.USER_AGENT)
            .header("Range", "bytes=0-1")
            .build()
        try {
            client.newCall(req).execute().use { response ->
                when (response.code) {
                    200, 206 -> {}
                    404 -> throw SiteException("файл видалено з Google Drive")
                    else -> Hosts.unexpectedStatus(response.code)
                }
                val contentType = response.header("Content-Type").orEmpty()
                if (contentType.contains("text/html", ignoreCase = true)) {
                    throw SiteException("Google обмежив завантаження цього файла, спробуйте пізніше")
                }
            }
        } catch (e: SiteException) {
            throw e
        } catch (e: SocketTimeoutException) {
            throw SiteException("сайт не відповів вчасно (тайм-аут)", e)
        } catch (e: IOException) {
            throw SiteException("немає з'єднання з сайтом: ${e.message ?: "помилка мережі"}", e)
        }
        return Stream(url = url)
    }
}
