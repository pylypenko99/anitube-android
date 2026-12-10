package io.github.pylypenko99.anitube.data.hosts

import io.github.pylypenko99.anitube.data.SiteConstants
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.util.concurrent.CopyOnWriteArrayList
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Local loopback HTTP server that decrypts MEGA AES-128-CTR byte ranges on the fly for ExoPlayer.
 */
class MegaProxy(private val httpClient: OkHttpClient) {
    private data class TargetFile(
        val url: String,
        val size: Long,
        val key: MegaHost.FileKey,
    )

    private val lock = Any()
    private var serverSocket: ServerSocket? = null
    private var port: Int = 0
    private val files = CopyOnWriteArrayList<TargetFile>()

    fun add(url: String, size: Long, key: MegaHost.FileKey): String {
        val activePort = ensureStarted()
        val index = files.size
        files.add(TargetFile(url = url, size = size, key = key))
        return "http://127.0.0.1:$activePort/$index"
    }

    private fun ensureStarted(): Int {
        synchronized(lock) {
            if (serverSocket != null) return port
            val socket = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
            serverSocket = socket
            port = socket.localPort
            Thread({ acceptLoop(socket) }, "mega-proxy-accept").apply {
                isDaemon = true
                start()
            }
            return port
        }
    }

    private fun acceptLoop(server: ServerSocket) {
        while (!server.isClosed) {
            try {
                val conn = server.accept()
                Thread({ serveConnection(conn) }, "mega-proxy-conn").apply {
                    isDaemon = true
                    start()
                }
            } catch (_: IOException) {
                if (server.isClosed) break
                try {
                    Thread.sleep(100)
                } catch (_: InterruptedException) {
                    break
                }
            }
        }
    }

    private fun serveConnection(conn: Socket) {
        conn.use { socket ->
            try {
                val input = BufferedInputStream(socket.getInputStream())
                val output = BufferedOutputStream(socket.getOutputStream())
                val requestHead = readHeaderLines(input) ?: return
                if (requestHead.isEmpty()) return

                val tokens = requestHead[0].split(' ').filter { it.isNotEmpty() }
                val method = tokens.getOrNull(0).orEmpty()
                val path = tokens.getOrNull(1).orEmpty()

                var rangeHeader: String? = null
                for (i in 1 until requestHead.size) {
                    val line = requestHead[i]
                    val colon = line.indexOf(':')
                    if (colon > 0 && line.substring(0, colon).trim().equals("range", ignoreCase = true)) {
                        rangeHeader = line.substring(colon + 1).trim()
                    }
                }

                val index = path.trimStart('/').toIntOrNull()
                val target = if (index != null && index in files.indices) files[index] else null
                if (target == null) {
                    writeSimple(output, "HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n")
                    return
                }

                val start: Long
                val end: Long
                val ranged: Boolean
                if (rangeHeader != null) {
                    val found = MegaHost.byteRange(rangeHeader, target.size)
                    if (found == null) {
                        writeSimple(
                            output,
                            "HTTP/1.1 416 Range Not Satisfiable\r\nContent-Range: bytes */${target.size}\r\nContent-Length: 0\r\nConnection: close\r\n\r\n",
                        )
                        return
                    }
                    start = found.start
                    end = found.end
                    ranged = true
                } else if (target.size == 0L) {
                    writeSimple(output, "HTTP/1.1 200 OK\r\nContent-Length: 0\r\nConnection: close\r\n\r\n")
                    return
                } else {
                    start = 0L
                    end = target.size - 1L
                    ranged = false
                }

                val len = end - start + 1L
                val headBytes = buildString {
                    append(if (ranged) "HTTP/1.1 206 Partial Content\r\n" else "HTTP/1.1 200 OK\r\n")
                    append("Content-Type: application/octet-stream\r\n")
                    append("Accept-Ranges: bytes\r\n")
                    append("Content-Length: $len\r\n")
                    if (ranged) append("Content-Range: bytes $start-$end/${target.size}\r\n")
                    append("Connection: close\r\n\r\n")
                }.toByteArray(StandardCharsets.US_ASCII)

                if (method.equals("HEAD", ignoreCase = true)) {
                    output.write(headBytes)
                    output.flush()
                    return
                }

                val upstreamReq = Request.Builder()
                    .url(target.url)
                    .header("User-Agent", SiteConstants.USER_AGENT)
                    .header("Range", "bytes=$start-$end")
                    .build()

                var headSent = false
                try {
                    httpClient.newCall(upstreamReq).execute().use { resp ->
                        if (resp.code !in 200..299) {
                            writeSimple(output, "HTTP/1.1 502 Bad Gateway\r\nContent-Length: 0\r\nConnection: close\r\n\r\n")
                            return
                        }
                        val cipher = target.key.cipher(start)
                        val bodyStream = resp.body.byteStream()
                        val buffer = ByteArray(16 * 1024)
                        var left = len
                        while (left > 0L) {
                            val toRead = minOf(buffer.size.toLong(), left).toInt()
                            val n = bodyStream.read(buffer, 0, toRead)
                            if (n <= 0) break
                            if (!headSent) {
                                output.write(headBytes)
                                headSent = true
                            }
                            cipher.apply(buffer, n)
                            output.write(buffer, 0, n)
                            output.flush()
                            left -= n
                        }
                        if (!headSent) {
                            output.write(headBytes)
                            output.flush()
                        }
                    }
                } catch (_: IOException) {
                    if (!headSent) {
                        runCatching {
                            writeSimple(output, "HTTP/1.1 502 Bad Gateway\r\nContent-Length: 0\r\nConnection: close\r\n\r\n")
                        }
                    }
                }
            } catch (_: IOException) {
                // Client disconnected
            }
        }
    }

    private fun readHeaderLines(input: BufferedInputStream): List<String>? {
        val raw = ByteArray(8192)
        var used = 0
        while (used < raw.size) {
            val b = input.read()
            if (b < 0) return null
            raw[used++] = b.toByte()
            if (used >= 4 &&
                raw[used - 4] == '\r'.code.toByte() &&
                raw[used - 3] == '\n'.code.toByte() &&
                raw[used - 2] == '\r'.code.toByte() &&
                raw[used - 1] == '\n'.code.toByte()
            ) {
                val head = String(raw, 0, used - 4, StandardCharsets.ISO_8859_1)
                return head.split("\r\n")
            }
        }
        return null
    }

    private fun writeSimple(output: BufferedOutputStream, text: String) {
        output.write(text.toByteArray(StandardCharsets.US_ASCII))
        output.flush()
    }
}
