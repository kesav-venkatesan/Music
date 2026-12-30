package com.applemusicoffline.app.cast

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.applemusicoffline.app.data.Song
import java.io.BufferedReader
import java.io.FileInputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Lightweight embedded HTTP 1.1 server for streaming offline local audio files
 * and album art over the home Wi-Fi LAN to Smart TVs (DLNA/UPnP) & Google Cast.
 * Supports HTTP Range requests (206 Partial Content) for instant seeking on TVs.
 * Access is gated by a per-session random token.
 */
class LocalMediaServer(
    private val context: Context,
    private val songProvider: (Long) -> Song?
) {
    private val running = AtomicBoolean(false)
    private var serverSocket: ServerSocket? = null
    private val executor = Executors.newCachedThreadPool()
    val sessionToken: String = UUID.randomUUID().toString().replace("-", "").take(16)
    var port: Int = 0
        private set

    fun start(): String? {
        val ip = getLocalWifiIpAddress() ?: return null
        if (!running.get()) {
            val socket = ServerSocket(0)
            serverSocket = socket
            port = socket.localPort
            running.set(true)
            executor.execute {
                while (running.get()) {
                    val client = runCatching { socket.accept() }.getOrNull() ?: break
                    executor.execute { handleClient(client) }
                }
            }
        }
        return "http://$ip:$port"
    }

    fun buildAudioUrl(songId: Long): String? {
        val base = start() ?: return null
        return "$base/audio/$songId?token=$sessionToken"
    }

    fun buildArtUrl(albumId: Long): String? {
        val base = start() ?: return null
        return "$base/art/$albumId?token=$sessionToken"
    }

    fun stop() {
        running.set(false)
        runCatching { serverSocket?.close() }
        serverSocket = null
        port = 0
    }

    private fun handleClient(socket: Socket) {
        socket.use { s ->
            runCatching {
                s.soTimeout = 15_000
                val reader = BufferedReader(InputStreamReader(s.getInputStream()))
                val requestLine = reader.readLine() ?: return
                val parts = requestLine.split(" ")
                if (parts.size < 2) return
                val method = parts[0].uppercase()
                val fullPath = parts[1]

                var rangeHeader: String? = null
                while (true) {
                    val line = reader.readLine() ?: break
                    if (line.isEmpty()) break
                    if (line.startsWith("Range:", ignoreCase = true)) {
                        rangeHeader = line.substringAfter(':').trim()
                    }
                }

                val pathOnly = fullPath.substringBefore('?')
                val query = fullPath.substringAfter('?', "")
                val token = query.split('&')
                    .firstOrNull { it.startsWith("token=") }
                    ?.substringAfter('=')

                val out = s.getOutputStream()
                if (token != sessionToken) {
                    writeSimpleResponse(out, "403 Forbidden", "text/plain", "Forbidden")
                    return
                }

                when {
                    pathOnly.startsWith("/audio/") -> {
                        val songId = pathOnly.removePrefix("/audio/").toLongOrNull()
                        val song = songId?.let { songProvider(it) }
                        if (song == null) {
                            writeSimpleResponse(out, "404 Not Found", "text/plain", "Not found")
                            return
                        }
                        serveAudio(out, song, method == "HEAD", rangeHeader)
                    }
                    pathOnly.startsWith("/art/") -> {
                        val albumId = pathOnly.removePrefix("/art/").toLongOrNull() ?: return
                        val artUri = Uri.parse("content://media/external/audio/albumart/$albumId")
                        serveArtwork(out, artUri, method == "HEAD")
                    }
                    else -> writeSimpleResponse(out, "404 Not Found", "text/plain", "Not found")
                }
            }
        }
    }

    private fun serveAudio(out: OutputStream, song: Song, headOnly: Boolean, rangeHeader: String?) {
        val pfd: ParcelFileDescriptor = context.contentResolver.openFileDescriptor(song.uri, "r") ?: run {
            writeSimpleResponse(out, "404 Not Found", "text/plain", "Cannot open file")
            return
        }
        pfd.use { fd ->
            val totalSize = fd.statSize.takeIf { it > 0L } ?: song.sizeBytes
            var start = 0L
            var end = (totalSize - 1L).coerceAtLeast(0L)
            var isPartial = false

            if (rangeHeader != null && rangeHeader.startsWith("bytes=") && totalSize > 0L) {
                val spec = rangeHeader.removePrefix("bytes=").substringBefore(',').trim()
                val bounds = spec.split('-')
                val parsedStart = bounds.getOrNull(0)?.toLongOrNull()
                val parsedEnd = bounds.getOrNull(1)?.toLongOrNull()
                if (parsedStart != null) {
                    start = parsedStart.coerceIn(0L, totalSize - 1L)
                    end = (parsedEnd ?: (totalSize - 1L)).coerceIn(start, totalSize - 1L)
                    isPartial = true
                }
            }

            val contentLength = (end - start + 1L).coerceAtLeast(0L)
            val status = if (isPartial) "206 Partial Content" else "200 OK"
            val mime = song.mimeType.ifBlank { "audio/mpeg" }

            val headers = buildString {
                append("HTTP/1.1 $status\r\n")
                append("Content-Type: $mime\r\n")
                append("Content-Length: $contentLength\r\n")
                append("Accept-Ranges: bytes\r\n")
                if (isPartial) {
                    append("Content-Range: bytes $start-$end/$totalSize\r\n")
                }
                append("transferMode.dlna.org: Streaming\r\n")
                append("contentFeatures.dlna.org: DLNA.ORG_OP=01;DLNA.ORG_CI=0;DLNA.ORG_FLAGS=01700000000000000000000000000000\r\n")
                append("Connection: close\r\n\r\n")
            }
            out.write(headers.toByteArray(Charsets.ISO_8859_1))
            if (headOnly) {
                out.flush()
                return
            }

            FileInputStream(fd.fileDescriptor).use { fis ->
                if (start > 0L) fis.channel.position(start)
                val buffer = ByteArray(64 * 1024)
                var remaining = contentLength
                while (remaining > 0L) {
                    val toRead = minOf(buffer.size.toLong(), remaining).toInt()
                    val read = fis.read(buffer, 0, toRead)
                    if (read <= 0) break
                    out.write(buffer, 0, read)
                    remaining -= read
                }
                out.flush()
            }
        }
    }

    private fun serveArtwork(out: OutputStream, uri: Uri, headOnly: Boolean) {
        val bytes = runCatching {
            context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        }.getOrNull()
        if (bytes == null || bytes.isEmpty()) {
            writeSimpleResponse(out, "404 Not Found", "text/plain", "No art")
            return
        }
        val headers = buildString {
            append("HTTP/1.1 200 OK\r\n")
            append("Content-Type: image/jpeg\r\n")
            append("Content-Length: ${bytes.size}\r\n")
            append("Connection: close\r\n\r\n")
        }
        out.write(headers.toByteArray(Charsets.ISO_8859_1))
        if (!headOnly) out.write(bytes)
        out.flush()
    }

    private fun writeSimpleResponse(out: OutputStream, status: String, type: String, body: String) {
        val data = body.toByteArray(Charsets.UTF_8)
        val headers = "HTTP/1.1 $status\r\nContent-Type: $type\r\nContent-Length: ${data.size}\r\nConnection: close\r\n\r\n"
        out.write(headers.toByteArray(Charsets.ISO_8859_1))
        out.write(data)
        out.flush()
    }

    fun getLocalWifiIpAddress(): String? {
        return runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces().toList()
            val candidates = mutableListOf<Pair<String, String>>()
            for (ni in interfaces) {
                if (!ni.isUp || ni.isLoopback) continue
                for (addr in ni.inetAddresses.toList()) {
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val ip = addr.hostAddress ?: continue
                        candidates.add(ni.name.lowercase() to ip)
                    }
                }
            }
            candidates.firstOrNull { it.first.startsWith("wlan") || it.first.startsWith("ap") }?.second
                ?: candidates.firstOrNull { it.second.startsWith("192.168.") || it.second.startsWith("10.") }?.second
                ?: candidates.firstOrNull()?.second
        }.getOrNull()
    }
}
