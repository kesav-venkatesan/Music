package com.applemusicoffline.app.data

import kotlinx.coroutines.runBlocking
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.io.RandomAccessFile
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong

/**
 * High-speed, 100% Free, 100% Local Loopback HTTP Range Proxy for TDLib MTProto files.
 *
 * Supports BOTH:
 *  - Single-file TDLib MTProto streams (Global Search bots & single channel uploads, even >20 MB!)
 *  - Multi-part `AMOCHUNK:` private channel streams (seamless virtual HTTP Range concatenation!)
 *
 * Speed optimizations:
 *  - Uses `limit = 0L` (continuous uninterrupted multi-connection MTProto download).
 *  - Starts ExoPlayer playback the instant the first 16 KB lands on disk.
 *  - Prefetches the next chunk (`partIdx + 1`) automatically before the current chunk finishes
 *    so multi-part playback transitions are completely gapless!
 *  - Tight 25 ms wakeup poll and 64 KB socket buffers.
 *  - Binds strictly to `127.0.0.1` with a random secret path token.
 */
object TdlibStreamProxy {

    private data class PartSpec(
        val fileId: Int,
        val start: Long,
        val size: Long
    )

    private class StreamSession(
        val sessionKey: String,
        val parts: List<PartSpec>,
        val totalBytes: Long,
        val mimeType: String
    ) {
        val epoch = AtomicLong(0L)
        @Volatile var prefetchedPartIdx: Int = 0

        fun locate(globalOffset: Long): Pair<Int, Long> {
            val clamped = globalOffset.coerceIn(0L, (totalBytes - 1L).coerceAtLeast(0L))
            var idx = 0
            for (i in parts.indices) {
                if (clamped >= parts[i].start) idx = i else break
            }
            return idx to (clamped - parts[idx].start)
        }

        fun abort() {
            epoch.incrementAndGet()
            parts.forEach { TdlibManager.pauseTdlibDownload(it.fileId) }
        }
    }

    private val secretToken: String = UUID.randomUUID().toString().replace("-", "").take(16)
    private val sessions = ConcurrentHashMap<String, StreamSession>()
    private val activeKeyByFileId = ConcurrentHashMap<Int, String>()
    private val sessionSeq = AtomicLong(0L)
    private val pool = Executors.newCachedThreadPool { r ->
        Thread(r, "tdlib-range-proxy").apply { isDaemon = true }
    }

    @Volatile private var serverSocket: ServerSocket? = null
    @Volatile private var serverPort: Int = -1
    @Volatile private var lastSingleFileId: Int? = null
    private val serverLock = Any()

    private const val FAST_START_BYTES = 16L * 1024L // Instant playback start at 16 KB!
    private const val NEXT_PART_PREFETCH_THRESHOLD = 3L * 1024L * 1024L // Pre-warm next chunk 3 MB early!

    private fun ensureStarted(): Int {
        if (serverPort > 0 && serverSocket?.isClosed == false) return serverPort
        synchronized(serverLock) {
            if (serverPort > 0 && serverSocket?.isClosed == false) return serverPort
            val ss = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
            serverSocket = ss
            serverPort = ss.localPort
            Thread({
                while (!ss.isClosed) {
                    val client = runCatching { ss.accept() }.getOrNull() ?: break
                    pool.execute { handleClient(client) }
                }
            }, "tdlib-range-accept").apply {
                isDaemon = true
                start()
            }
            return serverPort
        }
    }

    suspend fun prepareStreamUrl(fileId: Int, expectedSize: Long, mimeType: String): String? {
        val info = TdlibManager.getFileInfo(fileId)
        val total = maxOf(
            info?.expectedSize ?: 0L,
            info?.size ?: 0L,
            expectedSize
        )
        if (total <= 1024L) return null
        val key = "f_${fileId}_${sessionSeq.incrementAndGet()}"
        val port = runCatching { ensureStarted() }.getOrElse { return null }
        // Abort any DIFFERENT prior single-file download immediately so Song 1 never steals MTProto
        // bandwidth from Song 2! Keep same-fileId replay fast without cancelling its cache prefix.
        val prevSingle = lastSingleFileId
        if (prevSingle != null && prevSingle != fileId) {
            activeKeyByFileId.remove(prevSingle)?.let { prevKey ->
                sessions.remove(prevKey)?.abort()
            } ?: TdlibManager.pauseTdlibDownload(prevSingle)
        }
        lastSingleFileId = fileId
        // Advance epoch of any prior session for the SAME fileId WITHOUT issuing CancelDownloadFile
        // (an async CancelDownloadFile racing against DownloadFile stalls replaying the same song!)
        activeKeyByFileId.put(fileId, key)?.let { oldKey ->
            sessions.remove(oldKey)?.epoch?.incrementAndGet()
        }
        sessions[key] = StreamSession(
            sessionKey = key,
            parts = listOf(PartSpec(fileId = fileId, start = 0L, size = total)),
            totalBytes = total,
            mimeType = mimeType.ifBlank { "audio/mpeg" }
        )
        TdlibManager.startTdlibDownload(fileId, offset = 0L, limit = 0L)
        return "http://127.0.0.1:$port/td/$secretToken/$key"
    }

    /**
     * Prepares a virtual single-stream URL for a multi-part (or single-part) private channel song
     * using native TDLib MTProto `fileId`s — zero Bot API calls, zero TLS handshakes!
     */
    suspend fun prepareMultiPartStreamUrl(
        songId: Long,
        parts: List<Pair<Int, Long>>,
        mimeType: String
    ): String? {
        if (parts.isEmpty()) return null
        val specs = mutableListOf<PartSpec>()
        var acc = 0L
        for ((fid, szRaw) in parts) {
            val sz = if (szRaw > 0L) szRaw else {
                val info = TdlibManager.getFileInfo(fid)
                maxOf(info?.expectedSize ?: 0L, info?.size ?: 0L)
            }
            if (sz <= 0L) return null
            specs.add(PartSpec(fileId = fid, start = acc, size = sz))
            acc += sz
        }
        if (acc <= 1024L) return null
        val key = "s_$songId"
        val port = runCatching { ensureStarted() }.getOrElse { return null }
        sessions[key]?.abort()
        sessions[key] = StreamSession(
            sessionKey = key,
            parts = specs,
            totalBytes = acc,
            mimeType = mimeType.ifBlank { "audio/mpeg" }
        )
        // Start continuous full-speed MTProto download on part 0 immediately!
        TdlibManager.startTdlibDownload(specs[0].fileId, offset = 0L, limit = 0L)
        return "http://127.0.0.1:$port/td/$secretToken/$key"
    }

    fun abortSession(fileId: Int) {
        if (lastSingleFileId == fileId) lastSingleFileId = null
        val oldKey = activeKeyByFileId.remove(fileId)
        if (oldKey != null) {
            sessions.remove(oldKey)?.abort()
        } else {
            TdlibManager.pauseTdlibDownload(fileId)
        }
    }

    fun abortSongSession(songId: Long) {
        sessions.remove("s_$songId")?.abort()
    }

    private fun handleClient(socket: Socket) {
        try {
            socket.tcpNoDelay = true
            socket.soTimeout = 45_000
            val reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.US_ASCII))
            val reqLine = reader.readLine() ?: return
            val parts = reqLine.split(' ')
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

            val prefix = "/td/$secretToken/"
            val out = BufferedOutputStream(socket.getOutputStream(), 64 * 1024)
            if (!path.startsWith(prefix)) {
                writeStatus(out, "403 Forbidden")
                return
            }
            val key = path.removePrefix(prefix)
            val session = sessions[key]
            if (session == null) {
                writeStatus(out, "404 Not Found")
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
                    val s = spec.substring(0, dash).trim().toLongOrNull()
                    val e = spec.substring(dash + 1).trim().toLongOrNull()
                    when {
                        s != null -> {
                            start = s.coerceIn(0L, total - 1L)
                            end = (e ?: (total - 1L)).coerceIn(start, total - 1L)
                            isPartial = true
                        }
                        e != null -> {
                            val cnt = e.coerceIn(1L, total)
                            start = total - cnt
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

            streamContinuousFromTdlib(session, start, end, out)
        } catch (_: Exception) {
            // Normal when ExoPlayer closes socket on seek/pause/switch!
        } finally {
            runCatching { socket.close() }
        }
    }

    private fun streamContinuousFromTdlib(
        session: StreamSession,
        globalStart: Long,
        globalEnd: Long,
        out: BufferedOutputStream
    ) {
        val myEpoch = session.epoch.get()
        var cursor = globalStart
        val buf = ByteArray(64 * 1024)

        while (cursor <= globalEnd && session.epoch.get() == myEpoch) {
            val (partIdx, localOffset) = session.locate(cursor)
            val part = session.parts[partIdx]
            val partRemaining = part.size - localOffset
            val requestRemaining = globalEnd - cursor + 1L
            val toStreamFromPart = minOf(partRemaining, requestRemaining)
            val localEnd = localOffset + toStreamFromPart - 1L

            // Pre-warm next chunk when approaching end of current chunk for gapless transition!
            if (partIdx + 1 < session.parts.size &&
                partRemaining <= NEXT_PART_PREFETCH_THRESHOLD &&
                session.prefetchedPartIdx < partIdx + 1
            ) {
                session.prefetchedPartIdx = partIdx + 1
                TdlibManager.startTdlibDownload(session.parts[partIdx + 1].fileId, offset = 0L, limit = 0L)
            }

            var localCursor = localOffset
            while (localCursor <= localEnd && session.epoch.get() == myEpoch) {
                val needMin = minOf(FAST_START_BYTES, localEnd - localCursor + 1L)
                val fInfo = waitForBytesAvailable(part.fileId, localCursor, needMin, session, myEpoch) ?: return
                val localPath = fInfo.local?.path?.takeIf { it.isNotBlank() } ?: return
                val file = File(localPath)
                if (!file.exists()) return

                val availableBytes = if (fInfo.local.isDownloadingCompleted) {
                    localEnd - localCursor + 1L
                } else {
                    val dlStart = fInfo.local.downloadOffset
                    val dlEnd = dlStart + fInfo.local.downloadedPrefixSize
                    if (localCursor < dlStart || localCursor >= dlEnd) 0L
                    else minOf(dlEnd - localCursor, localEnd - localCursor + 1L)
                }
                if (availableBytes <= 0L) continue

                RandomAccessFile(file, "r").use { raf ->
                    raf.seek(localCursor)
                    var left = availableBytes
                    while (left > 0L && session.epoch.get() == myEpoch) {
                        val toRead = minOf(buf.size.toLong(), left).toInt()
                        val n = raf.read(buf, 0, toRead)
                        if (n <= 0) break
                        out.write(buf, 0, n)
                        out.flush()
                        localCursor += n
                        cursor += n
                        left -= n
                    }
                }
            }
        }
    }

    private fun waitForBytesAvailable(
        fileId: Int,
        offset: Long,
        minReady: Long,
        session: StreamSession,
        myEpoch: Long
    ): org.drinkless.tdlib.TdApi.File? {
        var lastKickMs = 0L
        var kickCount = 0
        val deadline = System.currentTimeMillis() + 35_000L
        while (System.currentTimeMillis() < deadline && session.epoch.get() == myEpoch) {
            val info = runBlocking { TdlibManager.getFileInfo(fileId) } ?: return null
            val local = info.local ?: return null
            if (local.isDownloadingCompleted && local.path.isNotBlank()) return info
            val dlStart = local.downloadOffset
            val dlEnd = dlStart + local.downloadedPrefixSize
            val covered = offset in dlStart until dlEnd && (dlEnd - offset) >= minReady
            if (covered && local.path.isNotBlank()) return info
            val now = System.currentTimeMillis()
            val needsKick = !local.isDownloadingActive || offset < dlStart || offset > dlEnd + 256L * 1024L
            if (needsKick && kickCount < 5 && (now - lastKickMs) >= 1_200L) {
                TdlibManager.startTdlibDownload(fileId, offset = offset, limit = 0L)
                lastKickMs = now
                kickCount++
            }
            Thread.sleep(25L) // Fast 25ms wakeup for instant start!
        }
        return null
    }

    private fun writeStatus(out: BufferedOutputStream, status: String) {
        val resp = "HTTP/1.1 $status\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
        out.write(resp.toByteArray(Charsets.US_ASCII))
        out.flush()
    }
}
