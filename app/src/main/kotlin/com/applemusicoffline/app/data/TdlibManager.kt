package com.applemusicoffline.app.data

import android.content.Context
import android.os.Build
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.drinkless.tdlib.Client
import org.drinkless.tdlib.TdApi
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume

sealed interface TdlibAuthState {
    data object Idle : TdlibAuthState
    data object NeedsCredentials : TdlibAuthState
    data object Connecting : TdlibAuthState
    data object WaitPhoneNumber : TdlibAuthState
    data class WaitCode(val phoneHint: String = "") : TdlibAuthState
    data class WaitPassword(val hint: String = "") : TdlibAuthState
    data class Ready(val userDisplayName: String, val username: String) : TdlibAuthState
    data class Error(val message: String) : TdlibAuthState
}

enum class RealAudioQualityMode(val label: String) {
    STANDARD("Standard"),
    HI_RES("Hi-Res")
}

data class TdlibCredentials(
    val apiId: Int = 0,
    val apiHash: String = ""
) {
    val isValid: Boolean get() = apiId > 0 && apiHash.trim().length >= 16
}

data class TelegramBotSearchResult(
    val ok: Boolean,
    val candidates: List<TelegramBotCandidate>,
    val statusMessage: String,
    val botChatId: Long = 0L
)

/**
 * Telegram TDLib (MTProto) authenticated user-client manager.
 *
 * IMPORTANT:
 *  - Uses TDLib's `DownloadFile` (NOT Bot API `getFile`), so files exceeding 20 MB
 *    (50 MB, 100 MB, 200 MB+ FLAC/WAV/AIFF/DSD) download cleanly within Telegram's real limits.
 *  - NEVER hardcodes `api_id`, `api_hash`, phone numbers, or tokens.
 *  - Reuses the app's existing configured bot username (`TelegramChannelConfig.downloadBotUsername` / `streamBotUsername`).
 *  - Handles connection failures, rate limits (FLOOD_WAIT), authorization failures, and bot restrictions honestly.
 */
object TdlibManager {

    private const val PREFS_NAME = "smart_scan_prefs"
    private const val KEY_API_ID = "tdlib_api_id"
    private const val KEY_API_HASH = "tdlib_api_hash"
    private const val KEY_REAL_AUDIO_MODE = "tg_real_audio_mode"
    private const val KEY_QUALITY_MODE = "tg_real_audio_quality_mode"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile private var nativeLoaded: Boolean? = null
    @Volatile private var nativeLoadError: String? = null
    @Volatile private var client: Client? = null
    @Volatile private var appContext: Context? = null
    @Volatile private var cachedCreds: TdlibCredentials = TdlibCredentials()

    private val _authState = MutableStateFlow<TdlibAuthState>(TdlibAuthState.Idle)
    val authState: StateFlow<TdlibAuthState> = _authState.asStateFlow()

    private val _fileUpdates = MutableSharedFlow<TdApi.File>(extraBufferCapacity = 128)
    val fileUpdates: SharedFlow<TdApi.File> = _fileUpdates.asSharedFlow()

    private val _incomingMessages = MutableSharedFlow<TdApi.Message>(extraBufferCapacity = 64)
    val incomingMessages: SharedFlow<TdApi.Message> = _incomingMessages.asSharedFlow()

    private val botChatCache = ConcurrentHashMap<String, Long>()
    private data class RecentBotClick(val tokens: Set<String>, val clickedAtMs: Long)
    private val recentClicksByChat = ConcurrentHashMap<Long, RecentBotClick>()

    private val titleStopWords = setOf(
        "the", "and", "for", "from", "with", "feat", "ft", "by", "of", "in", "on", "to",
        "mp3", "flac", "wav", "m4a", "aac", "ogg", "opus", "alac", "dsd", "dsf", "audio",
        "song", "songs", "track", "music", "hires", "lossless", "standard", "cd", "kbps",
        "khz", "bit", "mb", "official", "full", "version", "mix", "original", "ost", "bgm"
    )

    private fun extractMatchTokens(raw: String): Set<String> =
        raw.lowercase()
            .replace(Regex("""[^a-z0-9]+"""), " ")
            .split(' ')
            .filter { it.length >= 2 && it !in titleStopWords }
            .toSet()

    // ---- Persisted Settings ----

    fun isRealAudioModeEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_REAL_AUDIO_MODE, false)

    fun setRealAudioModeEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_REAL_AUDIO_MODE, enabled).apply()
    }

    fun getQualityMode(context: Context): RealAudioQualityMode {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_QUALITY_MODE, RealAudioQualityMode.HI_RES.name)
        return runCatching { RealAudioQualityMode.valueOf(raw.orEmpty()) }
            .getOrDefault(RealAudioQualityMode.HI_RES)
    }

    fun setQualityMode(context: Context, mode: RealAudioQualityMode) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_QUALITY_MODE, mode.name).apply()
    }

    /**
     * Two-mode quality filter:
     *  - HI_RES:   keeps lossless/Hi-Res tracks (FLAC, WAV, AIFF, ALAC, DSD, WV) AND untagged inline bot buttons
     *              (bots like @HiFiAudiobot often don't label format on the button until you click it!).
     *  - STANDARD: keeps lossy/standard tracks (MP3, AAC, M4A, OGG, OPUS) AND untagged inline bot buttons.
     */
    private const val LOSSLESS_SIZE_THRESHOLD_BYTES = 20L * 1024L * 1024L

    fun matchesQualityMode(cand: TelegramBotCandidate, mode: RealAudioQualityMode): Boolean {
        val raw = "${cand.botButtonText.orEmpty()} ${cand.fileName} ${cand.mimeType} ${cand.audioSpec.codec}"
        val isHiRes = cand.fileSizeBytes > LOSSLESS_SIZE_THRESHOLD_BYTES ||
            cand.audioSpec.isLosslessContainer ||
            cand.audioSpec.tier.isLossless ||
            cand.audioSpec.extension in AudioQualityAnalyzer.LOSSLESS_EXTENSIONS ||
            AudioMatchEngine.hasHiResQualityMarker(raw)
        return when (mode) {
            RealAudioQualityMode.HI_RES -> isHiRes
            RealAudioQualityMode.STANDARD -> !isHiRes
        }
    }

    fun loadCredentials(context: Context): TdlibCredentials {
        val p = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return TdlibCredentials(
            apiId = p.getInt(KEY_API_ID, 0),
            apiHash = p.getString(KEY_API_HASH, "").orEmpty().trim()
        )
    }

    fun saveCredentials(context: Context, apiId: Int, apiHash: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putInt(KEY_API_ID, apiId)
            .putString(KEY_API_HASH, apiHash.trim())
            .apply()
        cachedCreds = TdlibCredentials(apiId, apiHash.trim())
    }

    private fun ensureNativeLoaded(): Boolean {
        nativeLoaded?.let { return it }
        return synchronized(this) {
            nativeLoaded?.let { return it }
            try {
                System.loadLibrary("tdjni")
                nativeLoaded = true
                true
            } catch (e: UnsatisfiedLinkError) {
                nativeLoadError = "TDLib native library (libtdjni.so) could not load: ${e.message}"
                nativeLoaded = false
                false
            }
        }
    }

    fun initialize(context: Context, forceReconnect: Boolean = false) {
        appContext = context.applicationContext
        val creds = loadCredentials(context)
        cachedCreds = creds
        if (!creds.isValid) {
            _authState.value = TdlibAuthState.NeedsCredentials
            return
        }
        if (!ensureNativeLoaded()) {
            _authState.value = TdlibAuthState.Error(nativeLoadError ?: "TDLib native library unavailable")
            return
        }
        val existing = client
        if (existing != null) {
            if (!forceReconnect) return
            // Never open a SECOND TDLib Client on the same `tdlib_db` directory (causes SQLite lock!).
            // Reuse the live client and re-sync its exact authorization state!
            existing.send(TdApi.GetAuthorizationState()) { res ->
                if (res is TdApi.AuthorizationState) {
                    handleAuthUpdate(res)
                }
            }
            return
        }

        _authState.value = TdlibAuthState.Connecting
        runCatching {
            val c = Client.create(
                { obj -> handleUpdate(obj) },
                { err -> _authState.value = TdlibAuthState.Error(err?.message ?: "TDLib error") },
                { err -> _authState.value = TdlibAuthState.Error(err?.message ?: "TDLib option error") }
            )
            // Keep logs quiet so tokens/data never spam logcat
            c.send(TdApi.SetLogVerbosityLevel(1)) {}
            client = c
        }.onFailure { ex ->
            _authState.value = TdlibAuthState.Error("Could not start TDLib client: ${ex.message}")
        }
    }

    private fun handleUpdate(obj: TdApi.Object?) {
        when (obj) {
            is TdApi.UpdateAuthorizationState -> handleAuthUpdate(obj.authorizationState)
            is TdApi.UpdateFile -> _fileUpdates.tryEmit(obj.file)
            is TdApi.UpdateNewMessage -> _incomingMessages.tryEmit(obj.message)
            is TdApi.UpdateMessageContent -> {
                // Re-fetch edited message when a bot updates inline keyboard or status text in place
                val c = client ?: return
                c.send(TdApi.GetMessage(obj.chatId, obj.messageId)) { res ->
                    if (res is TdApi.Message) _incomingMessages.tryEmit(res)
                }
            }
            is TdApi.UpdateMessageEdited -> {
                val c = client ?: return
                c.send(TdApi.GetMessage(obj.chatId, obj.messageId)) { res ->
                    if (res is TdApi.Message) _incomingMessages.tryEmit(res)
                }
            }
        }
    }

    private fun handleAuthUpdate(state: TdApi.AuthorizationState?) {
        val ctx = appContext ?: return
        val creds = cachedCreds.takeIf { it.isValid } ?: loadCredentials(ctx)
        when (state) {
            is TdApi.AuthorizationStateWaitTdlibParameters -> {
                if (!creds.isValid) {
                    _authState.value = TdlibAuthState.NeedsCredentials
                    return
                }
                val dbDir = File(ctx.filesDir, "tdlib_db").apply { mkdirs() }
                val filesDir = File(ctx.filesDir, "tdlib_files").apply { mkdirs() }
                val params = TdApi.SetTdlibParameters().apply {
                    useTestDc = false
                    databaseDirectory = dbDir.absolutePath
                    filesDirectory = filesDir.absolutePath
                    databaseEncryptionKey = ByteArray(0) // App-private Android sandbox
                    useFileDatabase = true
                    useChatInfoDatabase = true
                    useMessageDatabase = true
                    useSecretChats = false
                    apiId = creds.apiId
                    apiHash = creds.apiHash
                    systemLanguageCode = "en"
                    deviceModel = "${Build.MANUFACTURER} ${Build.MODEL}".take(48)
                    systemVersion = "Android ${Build.VERSION.RELEASE}"
                    applicationVersion = "1.1.0"
                }
                client?.send(params) { res ->
                    if (res is TdApi.Error) {
                        _authState.value = TdlibAuthState.Error(formatTdError(res))
                    }
                }
            }
            is TdApi.AuthorizationStateWaitPhoneNumber -> {
                _authState.value = TdlibAuthState.WaitPhoneNumber
            }
            is TdApi.AuthorizationStateWaitCode -> {
                _authState.value = TdlibAuthState.WaitCode(state.codeInfo?.phoneNumber.orEmpty())
            }
            is TdApi.AuthorizationStateWaitPassword -> {
                _authState.value = TdlibAuthState.WaitPassword(state.passwordHint.orEmpty())
            }
            is TdApi.AuthorizationStateReady -> {
                scope.launch {
                    val me = send(TdApi.GetMe())
                    if (me is TdApi.User) {
                        val name = "${me.firstName} ${me.lastName}".trim().ifBlank { "Telegram User" }
                        val uname = me.usernames?.activeUsernames?.firstOrNull().orEmpty()
                        _authState.value = TdlibAuthState.Ready(name, uname)
                    } else {
                        _authState.value = TdlibAuthState.Ready("Telegram User", "")
                    }
                }
            }
            is TdApi.AuthorizationStateClosing -> {
                _authState.value = TdlibAuthState.Connecting
            }
            is TdApi.AuthorizationStateClosed -> {
                client = null
                _authState.value = TdlibAuthState.NeedsCredentials
            }
            is TdApi.AuthorizationStateLoggingOut -> {
                _authState.value = TdlibAuthState.Connecting
            }
            else -> Unit
        }
    }

    // ---- Auth Actions ----

    suspend fun submitPhoneNumber(phone: String): Pair<Boolean, String> {
        val cleaned = phone.trim().replace(" ", "")
        if (!cleaned.startsWith("+") || cleaned.length < 8) {
            return false to "Enter phone number with country code (e.g. +919876543210)"
        }
        val res = send(TdApi.SetAuthenticationPhoneNumber(cleaned, null))
        return if (res is TdApi.Error) false to formatTdError(res)
        else true to "OTP sent to $cleaned"
    }

    suspend fun submitAuthCode(code: String): Pair<Boolean, String> {
        val cleaned = code.trim()
        if (cleaned.length < 4) return false to "Enter the Telegram verification code"
        val res = send(TdApi.CheckAuthenticationCode(cleaned))
        return if (res is TdApi.Error) false to formatTdError(res)
        else true to "Code verified"
    }

    suspend fun submitTwoFactorPassword(password: String): Pair<Boolean, String> {
        val res = send(TdApi.CheckAuthenticationPassword(password))
        return if (res is TdApi.Error) false to formatTdError(res)
        else true to "Signed in to Telegram"
    }

    suspend fun logout() {
        runCatching { send(TdApi.LogOut()) }
        botChatCache.clear()
        _authState.value = TdlibAuthState.WaitPhoneNumber
    }

    suspend fun send(fn: TdApi.Function<*>): TdApi.Object {
        val c = client ?: return TdApi.Error(500, "Telegram MTProto client is not started")
        return suspendCancellableCoroutine { cont ->
            c.send(fn) { result ->
                if (cont.isActive) cont.resume(result)
            }
        }
    }

    // ---- Bot Chat & Real Audio Search ----

    private suspend fun resolveBotChatId(rawBotUsername: String): Pair<Long?, String?> {
        val clean = rawBotUsername.trim().removePrefix("@").removePrefix("https://t.me/").trimEnd('/')
        if (clean.isBlank()) return null to "No Telegram bot configured. Set your bot username in Settings → Download Bot."
        botChatCache[clean.lowercase()]?.let { return it to null }

        val chatObj = send(TdApi.SearchPublicChat(clean))
        if (chatObj is TdApi.Error) {
            return null to "Bot @$clean unavailable: ${formatTdError(chatObj)}"
        }
        val chat = chatObj as? TdApi.Chat ?: return null to "Could not open bot @$clean"
        val userType = chat.type as? TdApi.ChatTypePrivate
            ?: return null to "@$clean is not a Telegram bot chat"
        val created = send(TdApi.CreatePrivateChat(userType.userId, false))
        val finalChatId = (created as? TdApi.Chat)?.id ?: chat.id
        botChatCache[clean.lowercase()] = finalChatId
        return finalChatId to null
    }

    /**
     * Sends [query] to the user's configured Telegram audio bot via MTProto TDLib,
     * parses BOTH direct audio/document replies AND inline keyboard button results
     * (like Lossless Music Download Bot), and ranks candidates using AudioMatchEngine.
     */
    suspend fun searchBotForAudio(
        context: Context,
        botUsername: String,
        query: String,
        expectedDurationSec: Int? = null,
        timeoutMs: Long = 16_000L
    ): TelegramBotSearchResult = withContext(Dispatchers.IO) {
        if (_authState.value !is TdlibAuthState.Ready) {
            return@withContext TelegramBotSearchResult(
                ok = false,
                candidates = emptyList(),
                statusMessage = "Sign in to Telegram MTProto in Settings → Telegram Real Audio Mode first."
            )
        }
        val cleanQuery = query.trim()
        if (cleanQuery.isBlank()) {
            return@withContext TelegramBotSearchResult(false, emptyList(), "Enter a song or artist to search.")
        }
        val (chatId, botErr) = resolveBotChatId(botUsername)
        if (chatId == null) {
            return@withContext TelegramBotSearchResult(false, emptyList(), botErr ?: "Bot unavailable")
        }

        val collected = mutableListOf<TelegramBotCandidate>()
        val seenIds = mutableSetOf<String>()
        val done = CompletableDeferred<Unit>()
        // Generous clock-skew slack; we also compare against sentMsg.id once SendMessage returns!
        val sentAtSec = (System.currentTimeMillis() / 1000L) - 60L
        val sentMsgId = java.util.concurrent.atomic.AtomicLong(0L)
        val nonSongReplyAtMs = java.util.concurrent.atomic.AtomicLong(0L)
        val nonSongReplyText = java.util.concurrent.atomic.AtomicReference("")
        val firstDirectAudioAtMs = java.util.concurrent.atomic.AtomicLong(0L)
        val lastDirectAudioAtMs = java.util.concurrent.atomic.AtomicLong(0L)
        val requestStartMs = System.currentTimeMillis()

        fun extractPlainText(msg: TdApi.Message): String = when (val c = msg.content) {
            is TdApi.MessageText -> c.text?.text.orEmpty()
            is TdApi.MessagePhoto -> c.caption?.text.orEmpty()
            else -> ""
        }.trim()

        fun looksLikeNotFoundText(txt: String): Boolean {
            val l = txt.lowercase()
            return l.contains("not found") || l.contains("no result") || l.contains("nothing found") ||
                l.contains("no match") || l.contains("couldn't find") || l.contains("could not find") ||
                l.contains("try again") || l.contains("no tracks") || l.contains("no songs") ||
                l.contains("invalid") || l.contains("no audio") || l.contains("unavailable")
        }

        fun looksLikeSearchingPlaceholder(txt: String): Boolean {
            val l = txt.lowercase()
            return l.contains("searching") || l.contains("looking for") || l.contains("please wait") ||
                l.contains("loading") || l.contains("fetching") || l.contains("processing") ||
                l.contains("finding") || l.contains("just a moment") || l.contains("working") ||
                l.contains("added to queue") || l.contains("queued") || l.contains("in queue") ||
                l.contains("preparing") || l.contains("encoding") || l.contains("converting") ||
                l.contains("downloading") || l.contains("uploading") ||
                l.contains("⏳") || l.contains("🔎") || l.contains("🔍")
        }

        fun ingestMessage(msg: TdApi.Message) {
            if (msg.chatId != chatId || msg.isOutgoing) return
            val sId = sentMsgId.get()
            if (sId > 0L && msg.id <= sId) return
            if (sId == 0L && msg.date < sentAtSec) return
            val parsed = parseBotMessage(msg, cleanQuery, expectedDurationSec)
            if (parsed.isNotEmpty()) {
                synchronized(collected) {
                    for (c in parsed) {
                        if (seenIds.add(c.id)) {
                            collected.add(c)
                            if (!c.isInlineButton) {
                                val now = System.currentTimeMillis()
                                firstDirectAudioAtMs.compareAndSet(0L, now)
                                lastDirectAudioAtMs.set(now)
                            }
                        }
                    }
                }
                if (parsed.any { it.isInlineButton } || collected.size >= 5) {
                    done.complete(Unit)
                }
            } else {
                val txt = extractPlainText(msg)
                if (txt.isNotBlank() && collected.isEmpty()) {
                    nonSongReplyText.set(txt.take(120))
                    if (looksLikeSearchingPlaceholder(txt)) {
                        // Bot is actively searching (e.g. "🔍 Searching...") — DO NOT fast-fail!
                        // Wait cleanly for it to edit this message or send the real song results.
                        nonSongReplyAtMs.set(0L)
                    } else {
                        nonSongReplyAtMs.compareAndSet(0L, System.currentTimeMillis())
                        // Immediate fast fail if bot explicitly said "not found" / "no results"
                        if (looksLikeNotFoundText(txt) && (System.currentTimeMillis() - requestStartMs) >= 1_000L) {
                            done.complete(Unit)
                        }
                    }
                }
            }
        }

        val listenerJob = scope.launch {
            incomingMessages.collect { msg -> ingestMessage(msg) }
        }
        val pollJob = scope.launch {
            // Fast adaptive polling: catches bot replies & edited "Searching..." messages in ~250ms!
            kotlinx.coroutines.delay(250L)
            while (!done.isCompleted) {
                val hist = send(TdApi.GetChatHistory(chatId, 0L, 0, 10, false)) as? TdApi.Messages
                hist?.messages?.forEach { m -> ingestMessage(m) }
                if (done.isCompleted) break
                val now = System.currentTimeMillis()
                val firstDirect = firstDirectAudioAtMs.get()
                if (firstDirect > 0L && collected.none { it.isInlineButton }) {
                    // Direct audio bot (1–4 songs): settle quickly instead of waiting the full 16s timeout!
                    val sinceLast = now - lastDirectAudioAtMs.get()
                    val sinceFirst = now - firstDirect
                    if (sinceLast >= 1_100L || sinceFirst >= 3_500L) {
                        done.complete(Unit)
                        break
                    }
                }
                val nonSongAt = nonSongReplyAtMs.get()
                if (collected.isEmpty() && nonSongAt > 0L) {
                    val sinceNonSong = now - nonSongAt
                    val totalElapsed = now - requestStartMs
                    // If bot sent a real non-song reply (NOT "Searching...") and no songs arrived within ~2.2s, mark Not Found!
                    if (sinceNonSong >= 2_200L && totalElapsed >= 2_600L) {
                        done.complete(Unit)
                        break
                    }
                }
                val elapsed = now - requestStartMs
                kotlinx.coroutines.delay(if (elapsed < 3_500L) 250L else 600L)
            }
        }

        try {
            val sendRes = send(
                TdApi.SendMessage().apply {
                    this.chatId = chatId
                    this.inputMessageContent = TdApi.InputMessageText(
                        TdApi.FormattedText(cleanQuery, emptyArray()),
                        null,
                        false
                    )
                }
            )
            if (sendRes is TdApi.Error) {
                return@withContext TelegramBotSearchResult(false, emptyList(), formatTdError(sendRes), chatId)
            }
            if (sendRes is TdApi.Message) {
                sentMsgId.set(sendRes.id)
            }

            withTimeoutOrNull(timeoutMs) { done.await() }
            if (collected.isNotEmpty() && collected.none { it.isInlineButton }) {
                kotlinx.coroutines.delay(200L)
            }
        } finally {
            listenerJob.cancel()
            pollJob.cancel()
        }

        val ranked = synchronized(collected) {
            collected.sortedWith(
                compareByDescending<TelegramBotCandidate> { it.scores.identityConfidence.ordinal == IdentityConfidence.HIGH.ordinal }
                    .thenByDescending { it.scores.searchRelevanceScore }
                    .thenByDescending { it.scores.audioQualityScore }
            )
        }

        if (ranked.isEmpty()) {
            val botTxt = nonSongReplyText.get()
            val cleanBot = botUsername.removePrefix("@")
            val msg = if (botTxt.isNotBlank()) {
                "Not found in @$cleanBot (bot replied: \"${botTxt.take(65)}\")"
            } else {
                "Not found in @$cleanBot — try switching to another bot above."
            }
            TelegramBotSearchResult(
                ok = false,
                candidates = emptyList(),
                statusMessage = msg,
                botChatId = chatId
            )
        } else {
            TelegramBotSearchResult(
                ok = true,
                candidates = ranked,
                statusMessage = "${ranked.size} ${if (ranked.size == 1) "result" else "results"} from @${botUsername.removePrefix("@")}",
                botChatId = chatId
            )
        }
    }

    /**
     * Re-reads the latest messages from [botUsername] WITHOUT sending a new query —
     * catches song results that the bot posted or edited after its initial "🔍 Searching..." reply!
     */
    suspend fun refreshLatestBotResults(
        context: Context,
        botUsername: String,
        query: String,
        expectedDurationSec: Int? = null
    ): TelegramBotSearchResult = withContext(Dispatchers.IO) {
        if (_authState.value !is TdlibAuthState.Ready) {
            return@withContext TelegramBotSearchResult(
                ok = false,
                candidates = emptyList(),
                statusMessage = "Sign in to Telegram MTProto first."
            )
        }
        val cleanQuery = query.trim()
        val (chatId, botErr) = resolveBotChatId(botUsername)
        if (chatId == null) {
            return@withContext TelegramBotSearchResult(false, emptyList(), botErr ?: "Bot unavailable")
        }
        val hist = send(TdApi.GetChatHistory(chatId, 0L, 0, 18, false)) as? TdApi.Messages
            ?: return@withContext TelegramBotSearchResult(false, emptyList(), "Could not read messages from @${botUsername.removePrefix("@")}", chatId)

        val msgs = hist.messages.orEmpty()
        // Anchor on the latest outgoing query message matching this search (or the latest outgoing message)
        val normQ = cleanQuery.lowercase()
        val anchor = msgs.firstOrNull { m ->
            m.isOutgoing && (m.content as? TdApi.MessageText)?.text?.text?.trim()?.lowercase() == normQ
        } ?: msgs.firstOrNull { it.isOutgoing }
        val anchorId = anchor?.id ?: 0L

        val collected = mutableListOf<TelegramBotCandidate>()
        val seenIds = mutableSetOf<String>()
        var latestReplyText = ""

        for (m in msgs) {
            if (m.isOutgoing) continue
            if (anchorId > 0L && m.id <= anchorId) continue
            val parsed = parseBotMessage(m, cleanQuery, expectedDurationSec)
            if (parsed.isNotEmpty()) {
                for (c in parsed) {
                    if (seenIds.add(c.id)) collected.add(c)
                }
            } else if (latestReplyText.isBlank()) {
                latestReplyText = when (val c = m.content) {
                    is TdApi.MessageText -> c.text?.text.orEmpty()
                    is TdApi.MessagePhoto -> c.caption?.text.orEmpty()
                    else -> ""
                }.trim()
            }
        }

        val cleanBot = botUsername.removePrefix("@")
        if (collected.isEmpty()) {
            val msg = if (latestReplyText.isNotBlank()) {
                "Still no song results in @$cleanBot (latest: \"${latestReplyText.take(65)}\")"
            } else {
                "No new results yet from @$cleanBot — tap Refresh again in a moment."
            }
            TelegramBotSearchResult(false, emptyList(), msg, chatId)
        } else {
            val ranked = collected.sortedWith(
                compareByDescending<TelegramBotCandidate> { it.scores.identityConfidence.ordinal == IdentityConfidence.HIGH.ordinal }
                    .thenByDescending { it.scores.searchRelevanceScore }
                    .thenByDescending { it.scores.audioQualityScore }
            )
            TelegramBotSearchResult(
                ok = true,
                candidates = ranked,
                statusMessage = "${ranked.size} ${if (ranked.size == 1) "result" else "results"} from @$cleanBot",
                botChatId = chatId
            )
        }
    }

    /**
     * Clicks an inline result button on a Telegram bot message (e.g. `1. Olli Belli Jelli Belli · CD lossless`)
     * via TDLib `GetCallbackQueryAnswer`, then awaits the real audio/document message containing `file.id`.
     */
    suspend fun clickInlineCandidateAndAwaitAudio(
        candidate: TelegramBotCandidate,
        originalQuery: String,
        timeoutMs: Long = 75_000L
    ): Pair<TelegramBotCandidate?, String> = withContext(Dispatchers.IO) {
        if (candidate.tdlibFileId != null) return@withContext candidate to "Ready to download"
        val cb = candidate.callbackData ?: return@withContext null to "Missing bot button data"
        if (_authState.value !is TdlibAuthState.Ready) {
            return@withContext null to "Sign in to Telegram MTProto first."
        }

        // Snapshot existing message IDs ONLY (NOT file IDs!).
        // Bots like @HiFiAudiobot resend the SAME cached Telegram file.id when you replay or
        // re-search the same song — filtering by file.id threw away the bot's real audio reply!
        val preHist = send(TdApi.GetChatHistory(candidate.chatId, 0L, 0, 12, false)) as? TdApi.Messages
        val preMessages = preHist?.messages.orEmpty()
        val baseMsgId = preMessages.maxOfOrNull { it.id } ?: candidate.messageId
        val preExistingMsgIds = preMessages.map { it.id }.toSet()
        val found = CompletableDeferred<TelegramBotCandidate>()

        val currentTokens = extractMatchTokens("${candidate.title} ${candidate.botButtonText.orEmpty()}")
        val nowStart = System.currentTimeMillis()
        val prevClick = recentClicksByChat[candidate.chatId]?.takeIf {
            (nowStart - it.clickedAtMs) < 90_000L && it.tokens.isNotEmpty() && it.tokens != currentTokens
        }
        recentClicksByChat[candidate.chatId] = RecentBotClick(currentTokens, nowStart)
        val fallbackUnmatched = java.util.concurrent.atomic.AtomicReference<TelegramBotCandidate?>(null)
        val fallbackSeenAtMs = java.util.concurrent.atomic.AtomicLong(0L)

        fun isLikelyStalePriorReply(audio: TelegramBotCandidate): Boolean {
            if (prevClick == null || currentTokens.isEmpty()) return false
            val audioTokens = extractMatchTokens("${audio.title} ${audio.fileName} ${audio.artist}")
            if (audioTokens.isEmpty()) return false
            val currHits = audioTokens.count { it in currentTokens }
            val prevHits = audioTokens.count { it in prevClick.tokens }
            // Late delivery from the previously cancelled song! Ignore it so Song 2 never steals Song 1.
            return prevHits > 0 && currHits == 0
        }

        fun checkMsg(msg: TdApi.Message) {
            if (msg.chatId != candidate.chatId || msg.isOutgoing) return
            if (msg.id <= baseMsgId || msg.id in preExistingMsgIds) return
            val items = parseBotMessage(msg, originalQuery, null)
            val realAudio = items.firstOrNull { it.tdlibFileId != null } ?: return
            if (isLikelyStalePriorReply(realAudio)) {
                return
            }
            val audioTokens = extractMatchTokens("${realAudio.title} ${realAudio.fileName} ${realAudio.artist}")
            val currHits = if (currentTokens.isEmpty()) 1 else audioTokens.count { it in currentTokens }
            if (currHits > 0 || prevClick == null) {
                found.complete(realAudio)
            } else {
                // Opaque filename while a prior click is still active: hold briefly for a stronger match.
                if (fallbackUnmatched.compareAndSet(null, realAudio)) {
                    fallbackSeenAtMs.set(System.currentTimeMillis())
                }
            }
        }

        val listener = scope.launch {
            incomingMessages.collect { msg -> checkMsg(msg) }
        }
        val pollJob = scope.launch {
            kotlinx.coroutines.delay(250L)
            while (!found.isCompleted) {
                val hist = send(TdApi.GetChatHistory(candidate.chatId, 0L, 0, 12, false)) as? TdApi.Messages
                hist?.messages?.forEach { checkMsg(it) }
                if (found.isCompleted) break
                val fb = fallbackUnmatched.get()
                if (fb != null && (System.currentTimeMillis() - fallbackSeenAtMs.get()) >= 1_500L) {
                    found.complete(fb)
                    break
                }
                val elapsed = System.currentTimeMillis() - nowStart
                kotlinx.coroutines.delay(if (elapsed < 5_000L) 350L else 750L)
            }
        }

        var botAnswerText = ""
        try {
            val res = send(
                TdApi.GetCallbackQueryAnswer(
                    candidate.chatId,
                    candidate.messageId,
                    TdApi.CallbackQueryPayloadData(cb)
                )
            )
            if (res is TdApi.Error) {
                return@withContext null to "Bot rejected selection: ${formatTdError(res)}"
            }
            if (res is TdApi.CallbackQueryAnswer) {
                botAnswerText = res.text.orEmpty().trim()
            }
            val lowerAns = botAnswerText.lowercase()
            val isQueuedReply = lowerAns.contains("queue") || lowerAns.contains("wait") ||
                lowerAns.contains("process") || lowerAns.contains("download") ||
                lowerAns.contains("prepar") || lowerAns.contains("upload") ||
                lowerAns.contains("fetch")
            val effectiveTimeoutMs = if (isQueuedReply) maxOf(timeoutMs, 95_000L) else timeoutMs
            var audio = withTimeoutOrNull(effectiveTimeoutMs) { found.await() }
            if (audio == null) {
                // One final history sweep before declaring timeout (catches late bot deliveries!)
                val finalHist = send(TdApi.GetChatHistory(candidate.chatId, 0L, 0, 14, false)) as? TdApi.Messages
                val candidatesFromFinal = finalHist?.messages.orEmpty()
                    .filter { it.chatId == candidate.chatId && !it.isOutgoing && it.id > baseMsgId && it.id !in preExistingMsgIds }
                    .flatMap { parseBotMessage(it, originalQuery, null) }
                    .filter { it.tdlibFileId != null && !isLikelyStalePriorReply(it) }
                audio = candidatesFromFinal.firstOrNull { cand ->
                    val t = extractMatchTokens("${cand.title} ${cand.fileName} ${cand.artist}")
                    currentTokens.isEmpty() || t.any { it in currentTokens }
                } ?: fallbackUnmatched.get() ?: candidatesFromFinal.firstOrNull()
            }
            if (audio != null) audio to "Audio ready (${audio.audioSpec.shortBadge()})"
            else if (botAnswerText.isNotBlank()) {
                null to "Bot replied: \"$botAnswerText\" (no audio file received within ${effectiveTimeoutMs / 1000L}s)"
            } else {
                null to "Bot did not send the audio file within ${effectiveTimeoutMs / 1000L}s (it may still be preparing/queued in Telegram)."
            }
        } finally {
            listener.cancel()
            pollJob.cancel()
        }
    }

    private fun parseBotMessage(
        msg: TdApi.Message,
        query: String,
        expectedDurationSec: Int?
    ): List<TelegramBotCandidate> {
        val out = mutableListOf<TelegramBotCandidate>()
        when (val content = msg.content) {
            is TdApi.MessageAudio -> {
                val a = content.audio
                val f = a.audio
                val size = if (f.expectedSize > 0L) f.expectedSize else f.size
                val fileName = a.fileName.ifBlank { "${a.title.ifBlank { "audio" }}.mp3" }
                val title = a.title.ifBlank { fileName.substringBeforeLast('.') }
                val artist = a.performer
                val spec = AudioQualityAnalyzer.estimateFromTelegramMetadata(
                    fileName = fileName,
                    mimeType = a.mimeType,
                    fileSizeBytes = size,
                    durationSec = a.duration
                )
                val scores = AudioMatchEngine.scoreCandidate(query, title, artist, fileName, spec, expectedDurationSec)
                out.add(
                    TelegramBotCandidate(
                        id = "aud_${msg.chatId}_${msg.id}_${f.id}",
                        title = title,
                        artist = artist,
                        fileName = fileName,
                        mimeType = a.mimeType.ifBlank { "audio/mpeg" },
                        fileSizeBytes = size,
                        durationSec = a.duration,
                        chatId = msg.chatId,
                        messageId = msg.id,
                        tdlibFileId = f.id,
                        callbackData = null,
                        botButtonText = null,
                        audioSpec = spec,
                        scores = scores
                    )
                )
            }
            is TdApi.MessageDocument -> {
                val d = content.document
                val ext = d.fileName.substringAfterLast('.', "").lowercase()
                val isAudio = d.mimeType.startsWith("audio/", true) || ext in AudioQualityAnalyzer.ALL_SUPPORTED_EXTENSIONS
                if (isAudio) {
                    val f = d.document
                    val size = if (f.expectedSize > 0L) f.expectedSize else f.size
                    val title = d.fileName.substringBeforeLast('.').ifBlank { "Audio" }
                    val spec = AudioQualityAnalyzer.estimateFromTelegramMetadata(
                        fileName = d.fileName,
                        mimeType = d.mimeType,
                        fileSizeBytes = size,
                        durationSec = 0
                    )
                    val scores = AudioMatchEngine.scoreCandidate(query, title, "", d.fileName, spec, expectedDurationSec)
                    out.add(
                        TelegramBotCandidate(
                            id = "doc_${msg.chatId}_${msg.id}_${f.id}",
                            title = title,
                            artist = "",
                            fileName = d.fileName,
                            mimeType = d.mimeType.ifBlank { "application/octet-stream" },
                            fileSizeBytes = size,
                            durationSec = 0,
                            chatId = msg.chatId,
                            messageId = msg.id,
                            tdlibFileId = f.id,
                            callbackData = null,
                            botButtonText = null,
                            audioSpec = spec,
                            scores = scores
                        )
                    )
                }
            }
            else -> Unit
        }

        // Parse inline keyboard result buttons (matches bots like Lossless Music Download bot!)
        val markup = msg.replyMarkup
        if (markup is TdApi.ReplyMarkupInlineKeyboard) {
            for (rowIdx in markup.rows.indices) {
                val row = markup.rows[rowIdx]
                for (btnIdx in row.indices) {
                    val btn = row[btnIdx]
                    val type = btn.type as? TdApi.InlineKeyboardButtonTypeCallback ?: continue
                    val rawText = btn.text.trim()
                    if (rawText.isBlank()) continue
                    val lower = rawText.lowercase()
                    // Skip navigation/menu buttons (next page, back, donate, support, cancel)
                    if (lower in setOf("next", "prev", "previous", "back", "cancel", "close", "menu") ||
                        lower.contains("support the bot") || lower.contains("donate") ||
                        lower.contains("page ") || rawText.matches(Regex("""^[◀▶⬅➡«»\s\d/]+$"""))
                    ) continue
                    val (parsedTitle, parsedArtist, qualityHint) = AudioMatchEngine.parseInlineButtonLabel(rawText)
                    val parsedDurSec = AudioMatchEngine.parseDurationFromButtonLabel(rawText)
                    val isHiResHint = qualityHint.equals("Hi-Res", true) ||
                        qualityHint.contains("lossless", true) ||
                        qualityHint.contains("flac", true)
                    val guessedExt = when {
                        isHiResHint -> "flac"
                        qualityHint.contains("mp3", true) || qualityHint.equals("Standard", true) -> "mp3"
                        else -> ""
                    }
                    val estSpec = RealAudioSpec(
                        codec = qualityHint.ifBlank { guessedExt.uppercase() },
                        extension = guessedExt,
                        bitrateKbps = 0,
                        sampleRateHz = 0,
                        bitDepth = 0,
                        channels = 0,
                        durationMs = parsedDurSec.toLong() * 1000L,
                        fileSizeBytes = 0L,
                        tier = RealAudioTier.UNKNOWN, // NEVER claim verified Hi-Res from button label!
                        isLosslessContainer = isHiResHint,
                        metadataVerified = false,
                        nativeDecoderSupported = true,
                        note = if (isHiResHint) "Bot marked Hi-Res/Lossless — real header verified on download"
                        else "Bot button — real metadata will be verified on download"
                    )
                    val scores = AudioMatchEngine.scoreCandidate(query, parsedTitle, parsedArtist, rawText, estSpec, expectedDurationSec)
                    out.add(
                        TelegramBotCandidate(
                            id = "btn_${msg.chatId}_${msg.id}_${rowIdx}_$btnIdx",
                            title = parsedTitle,
                            artist = parsedArtist,
                            fileName = "$parsedTitle.${guessedExt.ifBlank { "audio" }}",
                            mimeType = if (isHiResHint) "audio/flac" else "audio/mpeg",
                            fileSizeBytes = 0L,
                            durationSec = parsedDurSec,
                            chatId = msg.chatId,
                            messageId = msg.id,
                            tdlibFileId = null,
                            callbackData = type.data,
                            botButtonText = rawText,
                            audioSpec = estSpec,
                            scores = scores
                        )
                    )
                }
            }
        }
        return out
    }

    // ---- Large-File Download (TDLib MTProto, NO 20 MB Bot API limit!) ----

    suspend fun getFileInfo(fileId: Int): TdApi.File? =
        (send(TdApi.GetFile(fileId)) as? TdApi.File)

    fun startTdlibDownload(fileId: Int, offset: Long = 0L, limit: Long = 0L) {
        client?.send(TdApi.DownloadFile(fileId, 32, offset, limit, false)) {}
    }

    private val activeTransferPaths = java.util.Collections.synchronizedSet(mutableSetOf<String>())

    fun markTransferPathActive(path: String, active: Boolean) {
        if (path.isBlank()) return
        if (active) activeTransferPaths.add(path) else activeTransferPaths.remove(path)
    }

    /**
     * Downloads a complete TDLib MTProto audio file (NO 20 MB limit!) into TDLib's cache
     * and returns the verified local File so it can be uploaded to the user's Telegram channel
     * (auto-splitting if >18 MB) and automatically indexed in Firebase!
     */
    suspend fun downloadFullFileForTransfer(
        fileId: Int,
        expectedSize: Long,
        onProgress: (Int) -> Unit = {}
    ): Pair<File?, String?> = withContext(Dispatchers.IO) {
        if (_authState.value !is TdlibAuthState.Ready) {
            return@withContext null to "Sign in to Telegram MTProto first."
        }
        val initial = getFileInfo(fileId)
        if (initial != null && initial.local?.isDownloadingCompleted == true && !initial.local?.path.isNullOrBlank()) {
            val f = File(initial.local.path)
            if (f.exists() && f.length() > 1024L) {
                activeTransferPaths.add(f.absolutePath)
                onProgress(100)
                return@withContext f to null
            }
        }

        val done = CompletableDeferred<File?>()
        var lastBytes = initial?.local?.downloadedSize ?: 0L
        var lastProgressAtMs = System.currentTimeMillis()
        var stallTimedOut = false
        val collectJob = scope.launch {
            fileUpdates.collect { f ->
                if (f.id != fileId) return@collect
                val total = maxOf(f.expectedSize, f.size, expectedSize).coerceAtLeast(1L)
                val got = f.local?.downloadedSize ?: 0L
                if (got > lastBytes) {
                    lastBytes = got
                    lastProgressAtMs = System.currentTimeMillis()
                }
                onProgress(((got * 100L) / total).toInt().coerceIn(0, 99))
                if (f.local?.isDownloadingCompleted == true && !f.local?.path.isNullOrBlank()) {
                    val file = File(f.local.path)
                    if (file.exists() && file.length() > 1024L) {
                        activeTransferPaths.add(file.absolutePath)
                        done.complete(file)
                    } else {
                        done.complete(null)
                    }
                }
            }
        }
        // Polling watchdog closes the race between initial getFileInfo() and fileUpdates subscription,
        // auto-restarts dropped TDLib downloads, and fails cleanly instead of hanging for 30 minutes!
        val pollJob = scope.launch {
            while (!done.isCompleted) {
                kotlinx.coroutines.delay(4_500L)
                val info = getFileInfo(fileId) ?: continue
                val total = maxOf(info.expectedSize, info.size, expectedSize).coerceAtLeast(1L)
                val got = info.local?.downloadedSize ?: 0L
                if (got > lastBytes) {
                    lastBytes = got
                    lastProgressAtMs = System.currentTimeMillis()
                }
                onProgress(((got * 100L) / total).toInt().coerceIn(0, 99))
                if (info.local?.isDownloadingCompleted == true && !info.local?.path.isNullOrBlank()) {
                    val file = File(info.local.path)
                    if (file.exists() && file.length() > 1024L) {
                        activeTransferPaths.add(file.absolutePath)
                        done.complete(file)
                    } else {
                        done.complete(null)
                    }
                    break
                }
                val stalledFor = System.currentTimeMillis() - lastProgressAtMs
                if (info.local?.isDownloadingActive != true) {
                    // Re-kick TDLib after transient network switch/drop
                    startTdlibDownload(fileId, offset = 0L, limit = 0L)
                }
                if (stalledFor > 120_000L) {
                    stallTimedOut = true
                    done.complete(null)
                    break
                }
            }
        }
        try {
            startTdlibDownload(fileId, offset = 0L, limit = 0L)
            val result = withTimeoutOrNull(30 * 60 * 1000L) { done.await() }
            if (result != null) {
                onProgress(100)
                result to null
            } else if (stallTimedOut) {
                null to "Bot download stalled (no data for 2 min). Check network & retry."
            } else {
                null to "Could not finish downloading full audio from bot."
            }
        } finally {
            collectJob.cancel()
            pollJob.cancel()
        }
    }

    /**
     * Requests a specific byte range inside TDLib's sparse local cache file so our loopback
     * Range proxy can play AND seek full-length 50–100 MB+ songs BEFORE full download!
     */
    suspend fun downloadFileRangeSync(fileId: Int, offset: Long, limit: Long): TdApi.File? =
        send(TdApi.DownloadFile(fileId, 32, offset.coerceAtLeast(0L), limit.coerceAtLeast(0L), false)) as? TdApi.File

    /**
     * Transfers (forwards) a Telegram bot audio message straight to the user's configured
     * private channel via MTProto `ForwardMessages` (server-side, zero mobile data, NO 20 MB limit!).
     */
    suspend fun forwardMessageToChannel(
        fromChatId: Long,
        messageId: Long,
        rawChannelId: String
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        if (_authState.value !is TdlibAuthState.Ready) {
            return@withContext false to "Sign in to Telegram MTProto in Settings → Telegram Real Audio Mode first."
        }
        val targetChannelId = rawChannelId.trim().replace(" ", "").toLongOrNull()
            ?: return@withContext false to "Set your Private Channel ID (-100…) in Settings → Telegram first."
        // Ensure TDLib knows about the target channel/chat before forwarding
        send(TdApi.GetChat(targetChannelId))
        val res = send(
            TdApi.ForwardMessages().apply {
                this.chatId = targetChannelId
                this.fromChatId = fromChatId
                this.messageIds = longArrayOf(messageId)
                this.sendCopy = false
                this.removeCaption = false
            }
        )
        if (res is TdApi.Error) {
            val formatted = formatTdError(res)
            val msg = if (res.message.orEmpty().contains("PROTECTED", true) || res.message.orEmpty().contains("FORWARD", true)) {
                "Bot protects this file from forwarding — choose Download to Local instead."
            } else {
                "Could not transfer to channel: $formatted"
            }
            false to msg
        } else {
            true to "Transferred to your Telegram channel ✓"
        }
    }

    // ---- Private Channel Direct MTProto Streaming Index ----

    data class ChannelTdlibEntry(
        val parts: List<Pair<Int, Long>>, // (tdlibFileId, exactByteSize) in playback order 1..N
        val totalBytes: Long,
        val title: String,
        val fileName: String,
        val groupId: String? = null
    )

    private val channelIndexLock = kotlinx.coroutines.sync.Mutex()
    @Volatile private var indexedChannelId: Long = 0L
    @Volatile private var channelIndexUpdatedAtMs: Long = 0L
    @Volatile private var channelIndexEntries: List<ChannelTdlibEntry> = emptyList()
    private const val CHANNEL_INDEX_TTL_MS = 3L * 60L * 1000L

    private fun normKey(raw: String): String =
        raw.lowercase().substringBeforeLast('.').replace(Regex("""[^a-z0-9]"""), "")

    /**
     * Resolves a song stored in the user's private Telegram channel directly to native TDLib
     * `fileId`s via MTProto (`GetChatHistory`), bypassing Bot API `getFile` and TLS handshakes!
     * Handles BOTH single-file uploads (Audio/Document) and multi-part `AMOCHUNK:` uploads.
     */
    suspend fun resolveChannelSongForTdlibStream(
        song: Song,
        rawChannelId: String
    ): ChannelTdlibEntry? = withContext(Dispatchers.IO) {
        if (_authState.value !is TdlibAuthState.Ready) return@withContext null
        val channelId = rawChannelId.trim().replace(" ", "").toLongOrNull() ?: return@withContext null

        val now = System.currentTimeMillis()
        val cacheFresh = indexedChannelId == channelId &&
            channelIndexEntries.isNotEmpty() &&
            (now - channelIndexUpdatedAtMs) < CHANNEL_INDEX_TTL_MS

        var entries = if (cacheFresh) channelIndexEntries else refreshChannelIndex(channelId)
        matchChannelEntry(song, entries)?.let { return@withContext it }

        // If newly uploaded since last cache fill (>15s ago), refresh once cleanly
        if (cacheFresh && (now - channelIndexUpdatedAtMs) > 15_000L) {
            entries = refreshChannelIndex(channelId)
            matchChannelEntry(song, entries)?.let { return@withContext it }
        }
        null
    }

    /** Pre-warms the private channel MTProto index in the background so taps play instantaneously! */
    fun warmChannelIndexInBackground(rawChannelId: String) {
        if (_authState.value !is TdlibAuthState.Ready) return
        val channelId = rawChannelId.trim().replace(" ", "").toLongOrNull() ?: return
        val now = System.currentTimeMillis()
        if (indexedChannelId == channelId && channelIndexEntries.isNotEmpty() && (now - channelIndexUpdatedAtMs) < CHANNEL_INDEX_TTL_MS) {
            return
        }
        scope.launch {
            runCatching { refreshChannelIndex(channelId) }
        }
    }

    private suspend fun refreshChannelIndex(channelId: Long): List<ChannelTdlibEntry> {
        channelIndexLock.lock()
        try {
            val now = System.currentTimeMillis()
            if (indexedChannelId == channelId && channelIndexEntries.isNotEmpty() && (now - channelIndexUpdatedAtMs) < 12_000L) {
                return channelIndexEntries
            }
            // Ensure TDLib knows about the channel chat
            var chatObj = send(TdApi.GetChat(channelId))
            if (chatObj is TdApi.Error) {
                send(TdApi.LoadChats(TdApi.ChatListMain(), 100))
                chatObj = send(TdApi.GetChat(channelId))
                if (chatObj is TdApi.Error) return emptyList()
            }

            val singles = mutableListOf<ChannelTdlibEntry>()
            data class ChunkPiece(val partNum: Int, val totalParts: Int, val fileId: Int, val size: Long, val title: String, val fileName: String)
            val grouped = linkedMapOf<String, MutableList<ChunkPiece>>()

            var fromMsgId = 0L
            for (page in 0 until 6) { // Scan up to ~600 recent channel messages fast over MTProto
                val hist = send(TdApi.GetChatHistory(channelId, fromMsgId, 0, 100, false)) as? TdApi.Messages ?: break
                val msgs = hist.messages
                if (msgs.isNullOrEmpty()) break
                for (msg in msgs) {
                    when (val c = msg.content) {
                        is TdApi.MessageAudio -> {
                            val a = c.audio
                            val f = a.audio
                            val sz = if (f.expectedSize > 0L) f.expectedSize else f.size
                            if (sz > 1024L) {
                                val fn = a.fileName.ifBlank { "${a.title.ifBlank { "audio" }}.mp3" }
                                val tt = a.title.ifBlank { fn.substringBeforeLast('.') }
                                singles.add(ChannelTdlibEntry(listOf(f.id to sz), sz, tt, fn))
                            }
                        }
                        is TdApi.MessageDocument -> {
                            val d = c.document
                            val f = d.document
                            val sz = if (f.expectedSize > 0L) f.expectedSize else f.size
                            val caption = c.caption?.text.orEmpty()
                            if (sz > 1024L && caption.startsWith("AMOCHUNK:")) {
                                val meta = runCatching {
                                    org.json.JSONObject(caption.removePrefix("AMOCHUNK:").trim())
                                }.getOrNull()
                                val g = meta?.optString("g")?.takeIf { it.isNotBlank() }
                                val p = meta?.optInt("p", 0) ?: 0
                                val n = meta?.optInt("n", 0) ?: 0
                                if (meta != null && g != null && p >= 1 && n >= 1) {
                                    val fn = meta.optString("f").ifBlank { d.fileName }
                                    val tt = meta.optString("t").ifBlank { fn.substringBeforeLast('.') }
                                    grouped.getOrPut(g) { mutableListOf() }
                                        .add(ChunkPiece(p, n, f.id, sz, tt, fn))
                                }
                            } else if (sz > 1024L) {
                                val ext = d.fileName.substringAfterLast('.', "").lowercase()
                                if (d.mimeType.startsWith("audio/", true) || ext in AudioQualityAnalyzer.ALL_SUPPORTED_EXTENSIONS) {
                                    val fn = d.fileName
                                    val tt = fn.substringBeforeLast('.').ifBlank { "Audio" }
                                    singles.add(ChannelTdlibEntry(listOf(f.id to sz), sz, tt, fn))
                                }
                            }
                        }
                        else -> Unit
                    }
                }
                val lastId = msgs.last().id
                if (lastId == fromMsgId || msgs.size < 20) break
                fromMsgId = lastId
            }

            val allEntries = mutableListOf<ChannelTdlibEntry>()
            for ((gid, pieces) in grouped) {
                val expectedN = pieces.first().totalParts
                val dedupByPart = pieces.associateBy { it.partNum }
                if (dedupByPart.size == expectedN && (1..expectedN).all { dedupByPart.containsKey(it) }) {
                    val ordered = (1..expectedN).map { dedupByPart.getValue(it) }
                    val partPairs = ordered.map { it.fileId to it.size }
                    val total = partPairs.sumOf { it.second }
                    val first = ordered.first()
                    allEntries.add(ChannelTdlibEntry(partPairs, total, first.title, first.fileName, gid))
                }
            }
            allEntries.addAll(singles)

            indexedChannelId = channelId
            channelIndexUpdatedAtMs = System.currentTimeMillis()
            channelIndexEntries = allEntries
            return allEntries
        } finally {
            channelIndexLock.unlock()
        }
    }

    private fun matchChannelEntry(song: Song, entries: List<ChannelTdlibEntry>): ChannelTdlibEntry? {
        if (entries.isEmpty()) return null
        val wantParts = song.telegramChunkFileIds.size.coerceAtLeast(1)
        val targetFileKey = normKey(song.telegramFileName ?: song.displayName)
        val targetTitleKey = normKey(SmartMetadataScanner.cleanSongTitleOnly(song.title).ifBlank { song.title })
        val wantSize = song.sizeBytes

        // 1) Exact filename + part count match (safest & fastest)
        if (targetFileKey.length >= 3) {
            entries.firstOrNull { e ->
                e.parts.size == wantParts && normKey(e.fileName) == targetFileKey
            }?.let { return it }
        }
        // 2) Exact title + part count (+ close size when available)
        if (targetTitleKey.length >= 3) {
            val titleHits = entries.filter { e ->
                e.parts.size == wantParts &&
                    normKey(SmartMetadataScanner.cleanSongTitleOnly(e.title).ifBlank { e.title }) == targetTitleKey
            }
            if (titleHits.size == 1) return titleHits.first()
            if (titleHits.size > 1 && wantSize > 0L) {
                titleHits.minByOrNull { kotlin.math.abs(it.totalBytes - wantSize) }?.let { best ->
                    if (kotlin.math.abs(best.totalBytes - wantSize) <= maxOf(wantSize / 20L, 512L * 1024L)) {
                        return best
                    }
                }
            }
        }
        // 3) Single-part exact size + partial filename match
        if (wantParts == 1 && wantSize > 10_000L) {
            entries.firstOrNull { e ->
                e.parts.size == 1 &&
                    kotlin.math.abs(e.totalBytes - wantSize) <= 64L * 1024L &&
                    (targetTitleKey.isBlank() ||
                        normKey(e.title).contains(targetTitleKey.take(6)) ||
                        normKey(e.fileName).contains(targetTitleKey.take(6)))
            }?.let { return it }
        }
        // 4) Exact filename regardless of part count (e.g. direct >20MB single file upload in channel!)
        if (targetFileKey.length >= 4) {
            entries.firstOrNull { e -> normKey(e.fileName) == targetFileKey }?.let { return it }
        }
        return null
    }

    fun pauseTdlibDownload(fileId: Int) {
        // onlyIfPending = false stops transfer while keeping already downloaded prefix for resume!
        client?.send(TdApi.CancelDownloadFile(fileId, false)) {}
    }

    fun deleteTdlibCachedFile(fileId: Int) {
        client?.send(TdApi.DeleteFile(fileId)) {}
    }

    /**
     * Prevents TDLib's private `filesDir/tdlib_files` directory from ballooning to 1+ GB of App Data!
     * Safely deletes oldest cached/temp media files while keeping Settings, DB, and Telegram login intact.
     */
    fun trimTdlibTempFiles(context: Context, maxBytes: Long = 80L * 1024L * 1024L): Long {
        var freed = 0L
        runCatching {
            val root = File(context.filesDir, "tdlib_files")
            if (!root.exists()) return 0L
            val allFiles = root.walkTopDown()
                .filter { it.isFile && it.length() > 0L }
                .sortedBy { it.lastModified() }
                .toMutableList()
            var total = allFiles.sumOf { it.length() }
            if (total <= maxBytes) return 0L
            val recentCutoff = System.currentTimeMillis() - 10 * 60 * 1000L
            for (f in allFiles) {
                if (total <= maxBytes / 2L) break
                // Never delete an in-flight transfer file or a file just written in the last 10 minutes!
                if (f.absolutePath in activeTransferPaths || f.lastModified() >= recentCutoff) continue
                val len = f.length()
                if (runCatching { f.delete() }.getOrDefault(false)) {
                    total -= len
                    freed += len
                }
            }
        }
        // Also sweep orphaned AudioTagEmbedder scratch files older than 10 minutes
        runCatching {
            val cutoff = System.currentTimeMillis() - 10 * 60 * 1000L
            listOf(File(context.cacheDir, "tag_work"), File(context.filesDir, "tag_work")).forEach { d ->
                if (d.exists()) {
                    d.listFiles()?.forEach { f ->
                        if (f.isFile && f.lastModified() < cutoff) {
                            freed += f.length()
                            runCatching { f.delete() }
                        }
                    }
                }
            }
        }
        return freed
    }

    fun formatTdError(err: TdApi.Error): String {
        val msg = err.message.orEmpty()
        return when {
            err.code == 429 || msg.contains("FLOOD_WAIT", true) ->
                "Telegram rate limit hit — wait a moment and try again ($msg)"
            err.code == 401 -> "Telegram authorization expired — sign in again in Settings."
            msg.contains("USER_IS_BLOCKED", true) || msg.contains("BOT_BLOCKED", true) ->
                "Bot access is blocked. Unblock or send /start to the bot in Telegram."
            msg.contains("NETWORK", true) || msg.contains("CONNECTION", true) ->
                "Network error communicating with Telegram."
            else -> msg.ifBlank { "Telegram error (${err.code})" }
        }
    }
}
