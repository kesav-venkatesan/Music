package com.applemusicoffline.app.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URL
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong

/**
 * 100% Free, 100% Local & Safe Loopback HTTP Range Proxy (`127.0.0.1` only!).
 *
 * Turbocharged Bot API fallback (when user isn't signed into TDLib MTProto):
 *  - Pre-caches the first 512 KB of Part 0 in RAM during preparation so ExoPlayer's
 *    2–4 FLAC/MP3 header & SEEKTABLE Range probes return in < 1 ms (zero repeated TLS handshakes!).
 *  - Caches resolved `TelegramFileInfo` directly on the session so chunk transitions avoid extra lock overhead.
 *  - Uses HTTP `Connection: keep-alive` & 64 KB buffers for higher throughput.
 *  - Supports BOTH single-part AND multi-part Telegram channel songs.
 *
 * Security:
 *  - Binds strictly to `127.0.0.1` (unreachable from Wi-Fi / LAN / internet).
 *  - Protects every URL with a random per-process secret path token.
 *  - Bot Token never leaves direct `https://api.telegram.org` calls.
 */
object TelegramStreamProxy {

    private const val HEAD_CACHE_BYTES = 512 * 1024 // 512 KB RAM cache for instant header probes!

    private class ProxySession(
        val songId: Long,
        val chunkIds: List<String>,
        val chunkSizes: LongArray,
        val partStarts: LongArray,
        val resolvedInfos: Array<TelegramChannelStore.TelegramFileInfo?>,
        val totalBytes: Long,
        val mimeType: String,
        val appContext: Context
    ) {
        val activeConns = CopyOnWriteArraySet<HttpURLConnection>()
        val epoch = AtomicLong(0L)
        @Volatile var headBytes: ByteArray? = null
        @Volatile var headLength: Int = 0

        fun locate(globalOffset: Long): Pair<Int, Long> {
            val clamped = globalOffset.coerceIn(0L, (totalBytes - 1L).coerceAtLeast(0L))
            var idx = 0
            for (i in partStarts.indices) {
                if (clamped >= partStarts[i]) idx = i else break
            }
            return idx to (clamped - partStarts[idx])
        }

        fun getFileInfo(partIdx: Int, forceRefresh: Boolean): TelegramChannelStore.TelegramFileInfo? {
            if (!forceRefresh) {
                resolvedInfos[partIdx]?.let { return it }
            }
            val fresh = kotlinx.coroutines.runBlocking {
                TelegramChannelStore.resolveFreshFileInfo(appContext, chunkIds[partIdx], forceRefresh = forceRefresh)
            }
            if (fresh != null) resolvedInfos[partIdx] = fresh
            return fresh
        }

        fun abortActiveStreams() {
            epoch.incrementAndGet()
            val snapshot = activeConns.toList()
            activeConns.clear()
            snapshot.forEach { conn -> runCatching { conn.disconnect() } }
        }
    }

    private val secretToken: String = UUID.randomUUID().toString().replace("-", "").take(16)
    private val sessions = ConcurrentHashMap<Long, ProxySession>()
    private val clientPool = Executors.newCachedThreadPool { r ->
        Thread(r, "tg-range-proxy").apply { isDaemon = true }
    }

    @Volatile private var serverSocket: ServerSocket? = null
    @Volatile private var serverPort: Int = -1
    private val serverLock = Any()

    private fun ensureServerStarted(): Int {
        if (serverPort > 0 && serverSocket?.isClosed == false) return serverPort
        synchronized(serverLock) {
            if (serverPort > 0 && serverSocket?.isClosed == false) return serverPort
            val ss = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
            serverSocket = ss
            serverPort = ss.localPort
            Thread({
                while (!ss.isClosed) {
                    val client = runCatching { ss.accept() }.getOrNull() ?: break
                    clientPool.execute { handleClient(client) }
                }
            }, "tg-range-accept").apply {
                isDaemon = true
                start()
            }
            return serverPort
        }
    }

    /**
     * Resolves all chunk URLs + exact byte sizes in parallel, warms the first 512 KB into RAM
     * in the background (so ExoPlayer probes take < 1 ms!), and returns a local loopback URL!
     */
    suspend fun prepareVirtualStreamUrl(
        context: Context,
        song: Song,
        mimeType: String
    ): String? = withContext(Dispatchers.IO) {
        val chunkIds = song.telegramChunkFileIds.takeIf { it.isNotEmpty() }
            ?: song.telegramFileId?.let { listOf(it) }
            ?: return@withContext null

        val infos = TelegramChannelStore.resolveAllChunkFileInfos(context, chunkIds)
            ?: return@withContext null

        val sizes = LongArray(infos.size)
        for (i in infos.indices) {
            val s = infos[i].sizeBytes
            if (s > 0L) {
                sizes[i] = s
            } else {
                val probed = probeContentLength(infos[i].url)
                if (probed <= 0L) return@withContext null
                sizes[i] = probed
            }
        }

        val starts = LongArray(sizes.size)
        var acc = 0L
        for (i in sizes.indices) {
            starts[i] = acc
            acc += sizes[i]
        }
        if (acc <= 1024L) return@withContext null

        val port = runCatching { ensureServerStarted() }.getOrElse { return@withContext null }
        sessions[song.id]?.abortActiveStreams()
        val session = ProxySession(
            songId = song.id,
            chunkIds = chunkIds,
            chunkSizes = sizes,
            partStarts = starts,
            resolvedInfos = Array(infos.size) { infos[it] },
            totalBytes = acc,
            mimeType = mimeType.ifBlank { "audio/mpeg" },
            appContext = context.applicationContext
        )
        sessions[song.id] = session

        // Pre-warm first 512 KB asynchronously so the very first header probe is instant!
        clientPool.execute { prefetchHeadBytes(session) }
        "http://127.0.0.1:$port/tg/$secretToken/${song.id}"
    }

    private fun prefetchHeadBytes(session: ProxySession) {
        val myEpoch = session.epoch.get()
        val targetLen = minOf(HEAD_CACHE_BYTES.toLong(), session.chunkSizes[0]).toInt()
        if (targetLen <= 0) return
        val info = session.resolvedInfos[0] ?: return
        runCatching {
            val conn = (URL(info.url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 6000
                readTimeout = 10_000
                instanceFollowRedirects = true
                setRequestProperty("Range", "bytes=0-${targetLen - 1}")
                setRequestProperty("Connection", "keep-alive")
            }
            session.activeConns.add(conn)
            try {
                if (conn.responseCode !in 200..299) return
                val buf = ByteArray(targetLen)
                var got = 0
                conn.inputStream.use { inp ->
                    while (got < targetLen && session.epoch.get() == myEpoch) {
                        val n = inp.read(buf, got, targetLen - got)
                        if (n <= 0) break
                        got += n
                    }
                }
                if (got > 1024 && session.epoch.get() == myEpoch) {
                    session.headBytes = buf
                    session.headLength = got
                }
            } finally {
                session.activeConns.remove(conn)
                runCatching { conn.disconnect() }
            }
        }
    }

    fun abortSession(songId: Long) {
        sessions.remove(songId)?.abortActiveStreams()
    }

    fun isProxyUrl(uri: android.net.Uri?): Boolean =
        uri != null && uri.host == "127.0.0.1" && uri.path?.startsWith("/tg/$secretToken/") == true

    private fun probeContentLength(urlStr: String): Long = runCatching {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 6000
            readTimeout = 8000
            setRequestProperty("Range", "bytes=0-0")
            setRequestProperty("Connection", "keep-alive")
        }
        val code = conn.responseCode
        val contentRange = conn.getHeaderField("Content-Range")
        val contentLen = conn.contentLengthLong
        conn.disconnect()
        if (code == 206 && !contentRange.isNullOrBlank()) {
            contentRange.substringAfterLast('/', "").trim().toLongOrNull() ?: 0L
        } else if (code in 200..299 && contentLen > 0L) {
            contentLen
        } else 0L
    }.getOrDefault(0L)

    private fun handleClient(socket: Socket) {
        try {
            socket.tcpNoDelay = true
            socket.soTimeout = 30_000
            val reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.US_ASCII))
            val requestLine = reader.readLine() ?: return
            val parts = requestLine.split(' ')
            if (parts.size < 2) return
            val method = parts[0].uppercase()
            val path = parts[1].substringBefore('?')

            var rangeHeader: String? = null
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isEmpty()) break
                if (line.startsWith("Range:", ignoreCase = true)) {
                    rangeHeader = line.substringAfter(':').trim()
                }
            }

            val expectedPrefix = "/tg/$secretToken/"
            val out = BufferedOutputStream(socket.getOutputStream(), 64 * 1024)
            if (!path.startsWith(expectedPrefix)) {
                writeSimpleStatus(out, "403 Forbidden")
                return
            }
            val songId = path.removePrefix(expectedPrefix).toLongOrNull()
            val session = songId?.let { sessions[it] }
            if (session == null) {
                writeSimpleStatus(out, "404 Not Found")
                return
            }

            val total = session.totalBytes
            var start = 0L
            var end = total - 1L
            var isPartial = false

            if (!rangeHeader.isNullOrBlank() && rangeHeader.startsWith("bytes=", ignoreCase = true)) {
                val spec = rangeHeader.substring(6).substringBefore(',').trim()
                val dash = spec.indexOf('-')
                if (dash >= 0) {
                    val sStr = spec.substring(0, dash).trim()
                    val eStr = spec.substring(dash + 1).trim()
                    val parsedStart = sStr.toLongOrNull()
                    val parsedEnd = eStr.toLongOrNull()
                    when {
                        parsedStart != null -> {
                            start = parsedStart.coerceIn(0L, total - 1L)
                            end = (parsedEnd ?: (total - 1L)).coerceIn(start, total - 1L)
                            isPartial = true
                        }
                        parsedEnd != null -> {
                            val count = parsedEnd.coerceIn(1L, total)
                            start = total - count
                            end = total - 1L
                            isPartial = true
                        }
                    }
                }
            }

            val contentLength = (end - start + 1L).coerceAtLeast(0L)
            val headers = buildString {
                if (isPartial) {
                    append("HTTP/1.1 206 Partial Content\r\n")
                    append("Content-Range: bytes $start-$end/$total\r\n")
                } else {
                    append("HTTP/1.1 200 OK\r\n")
                }
                append("Content-Type: ${session.mimeType}\r\n")
                append("Accept-Ranges: bytes\r\n")
                append("Content-Length: $contentLength\r\n")
                append("Connection: close\r\n\r\n")
            }
            out.write(headers.toByteArray(Charsets.US_ASCII))
            out.flush()

            if (method == "HEAD" || contentLength <= 0L) return

            streamVirtualRange(session, start, end, out)
        } catch (_: Exception) {
            // Client closed / sought away — completely normal for ExoPlayer Range streaming!
        } finally {
            runCatching { socket.close() }
        }
    }

    private fun streamVirtualRange(
        session: ProxySession,
        globalStart: Long,
        globalEnd: Long,
        out: BufferedOutputStream
    ) {
        val myEpoch = session.epoch.get()
        var cursor = globalStart
        val buf = ByteArray(64 * 1024)

        // Serve any overlapping prefix straight from RAM head cache (< 1 ms, zero TLS handshake!)
        val hb = session.headBytes
        val hLen = session.headLength
        if (hb != null && cursor < hLen) {
            val from = cursor.toInt()
            val take = minOf((hLen - from).toLong(), globalEnd - cursor + 1L).toInt()
            if (take > 0) {
                out.write(hb, from, take)
                out.flush()
                cursor += take
            }
        }

        while (cursor <= globalEnd && session.epoch.get() == myEpoch) {
            val (partIdx, localOffset) = session.locate(cursor)
            val partSize = session.chunkSizes[partIdx]
            val partRemaining = partSize - localOffset
            val requestRemaining = globalEnd - cursor + 1L
            val toStreamFromPart = minOf(partRemaining, requestRemaining)
            val localEnd = localOffset + toStreamFromPart - 1L

            var ok = false
            for (attempt in 0..1) {
                if (session.epoch.get() != myEpoch) return
                val fileInfo = session.getFileInfo(partIdx, forceRefresh = attempt == 1) ?: continue

                val conn = runCatching {
                    (URL(fileInfo.url).openConnection() as HttpURLConnection).apply {
                        connectTimeout = 8000
                        readTimeout = 25_000
                        instanceFollowRedirects = true
                        setRequestProperty("Range", "bytes=$localOffset-$localEnd")
                        setRequestProperty("Connection", "keep-alive")
                    }
                }.getOrNull() ?: continue

                session.activeConns.add(conn)
                try {
                    val code = conn.responseCode
                    if (code !in 200..299) {
                        continue
                    }
                    BufferedInputStream(conn.inputStream, 64 * 1024).use { inp ->
                        if (code == 200 && localOffset > 0L) {
                            var skipLeft = localOffset
                            while (skipLeft > 0L) {
                                if (session.epoch.get() != myEpoch) return
                                val skipped = inp.skip(skipLeft)
                                if (skipped > 0L) {
                                    skipLeft -= skipped
                                } else {
                                    val r = inp.read(buf, 0, minOf(buf.size.toLong(), skipLeft).toInt())
                                    if (r <= 0) break
                                    skipLeft -= r
                                }
                            }
                        }

                        var left = toStreamFromPart
                        val captureHead = partIdx == 0 && localOffset == 0L && session.headBytes == null
                        var headBuf: ByteArray? = if (captureHead) ByteArray(minOf(HEAD_CACHE_BYTES.toLong(), partSize).toInt()) else null
                        var headFilled = 0
                        while (left > 0L && session.epoch.get() == myEpoch) {
                            val toRead = minOf(buf.size.toLong(), left).toInt()
                            val n = inp.read(buf, 0, toRead)
                            if (n <= 0) break
                            if (headBuf != null && headFilled < headBuf.size) {
                                val copyLen = minOf(n, headBuf.size - headFilled)
                                System.arraycopy(buf, 0, headBuf, headFilled, copyLen)
                                headFilled += copyLen
                                if (headFilled >= headBuf.size) {
                                    session.headBytes = headBuf
                                    session.headLength = headFilled
                                    headBuf = null
                                }
                            }
                            out.write(buf, 0, n)
                            out.flush()
                            left -= n
                            cursor += n
                        }
                        if (headBuf != null && headFilled > 1024 && session.headBytes == null) {
                            session.headBytes = headBuf
                            session.headLength = headFilled
                        }
                        ok = left == 0L
                    }
                } finally {
                    session.activeConns.remove(conn)
                    runCatching { conn.disconnect() }
                }
                if (ok || session.epoch.get() != myEpoch) break
            }
            if (!ok) break
        }
    }

    private fun writeSimpleStatus(out: BufferedOutputStream, status: String) {
        val resp = "HTTP/1.1 $status\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
        out.write(resp.toByteArray(Charsets.US_ASCII))
        out.flush()
    }
}
