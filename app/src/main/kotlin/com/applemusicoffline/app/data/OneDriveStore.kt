package com.applemusicoffline.app.data

import android.content.ContentValues
import android.content.Context
import android.graphics.BitmapFactory
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLEncoder
import java.net.UnknownHostException

data class OneDriveAccount(
    val accountId: String,
    val label: String = "OneDrive",
    val clientId: String = "",
    val tenantId: String = "",
    val folderPath: String = "",
    val accessToken: String = "",
    val refreshToken: String = "",
    val expiresAtMs: Long = 0L,
    val userEmail: String = "",
    val userDisplayName: String = "",
    val lastSyncCount: Int = 0
) {
    val hasAppIds: Boolean get() = clientId.isNotBlank() && tenantId.isNotBlank()
    val isSignedIn: Boolean get() = refreshToken.isNotBlank() || accessToken.isNotBlank()
}

data class OneDriveConfig(
    val clientId: String = "",
    val tenantId: String = "",
    val folderPath: String = "",
    val userEmail: String = "",
    val userDisplayName: String = "",
    val isSignedIn: Boolean = false
) {
    val hasAppIds: Boolean get() = clientId.isNotBlank() && tenantId.isNotBlank()
}

data class OneDriveDeviceCodePrompt(
    val accountId: String,
    val userCode: String,
    val verificationUri: String,
    val deviceCode: String,
    val intervalSec: Int,
    val expiresInSec: Int,
    val message: String
)

data class OneDriveSyncResult(
    val totalCached: Int,
    val newlyAdded: Int,
    val message: String
)

/**
 * Multi-Account Microsoft OneDrive Cloud Streaming Store (supports 3+ accounts pooled into ONE library!):
 * - Automatically migrates any existing single-account login into "acc_1" with zero data loss.
 * - Each account has its own label, Client ID, Tenant ID, Music Folder Path & read/write OAuth tokens.
 * - ALL synced songs from ALL accounts merge into ONE unified "OneDrive Stream" library!
 * - Each track keeps its `accountId` so streaming/downloading/refreshing hits the exact right account.
 * - Scored iTunes + Wikipedia metadata enrichment fixes wrong Artist, Album, Album Artist, Genre & HD 1200x1200 covers.
 */
object OneDriveStore {

    private const val PREFS_NAME = "onedrive_cloud_store"
    private const val KEY_ACCOUNTS_JSON = "accounts_json"
    private const val KEY_TRACKS_JSON = "tracks_json"
    // Legacy single-account keys (auto-migrated into accounts_json on first read!)
    private const val KEY_CLIENT_ID = "client_id"
    private const val KEY_TENANT_ID = "tenant_id"
    private const val KEY_FOLDER_PATH = "folder_path"
    private const val KEY_ACCESS_TOKEN = "access_token"
    private const val KEY_REFRESH_TOKEN = "refresh_token"
    private const val KEY_EXPIRES_AT = "expires_at_ms"
    private const val KEY_USER_EMAIL = "user_email"
    private const val KEY_USER_NAME = "user_name"

    private const val SCOPE = "Files.ReadWrite offline_access User.Read"
    private const val MAX_WALK_FOLDERS = 120
    private const val MAX_AUDIO_TRACKS_PER_ACCOUNT = 2500
    private const val CHUNK_SIZE_BYTES = 5 * 1024 * 1024

    private val freshUrlCache = mutableMapOf<String, Pair<String, Long>>()

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun thumbDir(context: Context): File =
        File(context.filesDir, "od_art").apply { mkdirs() }

    private fun normalizeFolderPath(raw: String): String {
        var p = raw.trim().replace('\\', '/').trim('/')
        val lower = p.lowercase()
        val docsIdx = lower.indexOf("/documents/")
        if (docsIdx >= 0) {
            p = p.substring(docsIdx + "/documents/".length)
        } else if (lower.startsWith("documents/")) {
            p = p.substring("documents/".length)
        }
        return p.trim('/')
    }

    fun loadAccounts(context: Context): List<OneDriveAccount> {
        val p = prefs(context)
        val raw = p.getString(KEY_ACCOUNTS_JSON, "").orEmpty()
        if (raw.isNotBlank()) {
            val list = parseAccounts(raw)
            if (list.isNotEmpty()) return list
        }
        // Seamless one-time migration from legacy single-account prefs!
        val legacyClient = p.getString(KEY_CLIENT_ID, "").orEmpty()
        val legacyTenant = p.getString(KEY_TENANT_ID, "").orEmpty()
        val legacyRefresh = p.getString(KEY_REFRESH_TOKEN, "").orEmpty()
        val legacyAccess = p.getString(KEY_ACCESS_TOKEN, "").orEmpty()
        if (legacyClient.isNotBlank() || legacyTenant.isNotBlank() || legacyRefresh.isNotBlank() || legacyAccess.isNotBlank()) {
            val migrated = listOf(
                OneDriveAccount(
                    accountId = "acc_1",
                    label = "OneDrive 1",
                    clientId = legacyClient,
                    tenantId = legacyTenant,
                    folderPath = p.getString(KEY_FOLDER_PATH, "").orEmpty(),
                    accessToken = legacyAccess,
                    refreshToken = legacyRefresh,
                    expiresAtMs = p.getLong(KEY_EXPIRES_AT, 0L),
                    userEmail = p.getString(KEY_USER_EMAIL, "").orEmpty(),
                    userDisplayName = p.getString(KEY_USER_NAME, "").orEmpty(),
                    lastSyncCount = loadCachedSongs(context).size
                )
            )
            saveAccounts(context, migrated)
            return migrated
        }
        return emptyList()
    }

    private fun parseAccounts(raw: String): List<OneDriveAccount> = runCatching {
        val arr = JSONArray(raw)
        buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("accountId").ifBlank { "acc_${i + 1}" }
                add(
                    OneDriveAccount(
                        accountId = id,
                        label = o.optString("label", "OneDrive ${i + 1}").ifBlank { "OneDrive ${i + 1}" },
                        clientId = o.optString("clientId"),
                        tenantId = o.optString("tenantId"),
                        folderPath = o.optString("folderPath"),
                        accessToken = o.optString("accessToken"),
                        refreshToken = o.optString("refreshToken"),
                        expiresAtMs = o.optLong("expiresAtMs", 0L),
                        userEmail = o.optString("userEmail"),
                        userDisplayName = o.optString("userDisplayName"),
                        lastSyncCount = o.optInt("lastSyncCount", 0)
                    )
                )
            }
        }
    }.getOrDefault(emptyList())

    fun saveAccounts(context: Context, list: List<OneDriveAccount>) {
        val arr = JSONArray()
        list.forEach { a ->
            arr.put(JSONObject().apply {
                put("accountId", a.accountId)
                put("label", a.label)
                put("clientId", a.clientId)
                put("tenantId", a.tenantId)
                put("folderPath", a.folderPath)
                put("accessToken", a.accessToken)
                put("refreshToken", a.refreshToken)
                put("expiresAtMs", a.expiresAtMs)
                put("userEmail", a.userEmail)
                put("userDisplayName", a.userDisplayName)
                put("lastSyncCount", a.lastSyncCount)
            })
        }
        prefs(context).edit().putString(KEY_ACCOUNTS_JSON, arr.toString()).apply()
    }

    fun getAccount(context: Context, accountId: String?): OneDriveAccount? {
        val all = loadAccounts(context)
        if (all.isEmpty()) return null
        if (accountId.isNullOrBlank()) return all.firstOrNull { it.isSignedIn } ?: all.first()
        return all.firstOrNull { it.accountId == accountId } ?: all.firstOrNull { it.isSignedIn } ?: all.first()
    }

    fun upsertAccountSettings(
        context: Context,
        accountId: String?,
        label: String,
        clientId: String,
        tenantId: String,
        folderPath: String
    ): OneDriveAccount {
        val all = loadAccounts(context).toMutableList()
        val id = accountId?.takeIf { it.isNotBlank() } ?: "acc_${System.currentTimeMillis()}"
        val cleanClient = clientId.replace(Regex("""\s+"""), "")
        val cleanTenant = tenantId.replace(Regex("""\s+"""), "")
        val cleanFolder = normalizeFolderPath(folderPath)
        val idx = all.indexOfFirst { it.accountId == id }
        val updated = if (idx >= 0) {
            all[idx].copy(
                label = label.trim().ifBlank { all[idx].label },
                clientId = cleanClient,
                tenantId = cleanTenant,
                folderPath = cleanFolder
            ).also { all[idx] = it }
        } else {
            OneDriveAccount(
                accountId = id,
                label = label.trim().ifBlank { "OneDrive ${all.size + 1}" },
                clientId = cleanClient,
                tenantId = cleanTenant,
                folderPath = cleanFolder
            ).also { all.add(it) }
        }
        saveAccounts(context, all)
        return updated
    }

    private fun updateAccountInternal(context: Context, accountId: String, transform: (OneDriveAccount) -> OneDriveAccount) {
        val all = loadAccounts(context).toMutableList()
        val idx = all.indexOfFirst { it.accountId == accountId }
        if (idx >= 0) {
            all[idx] = transform(all[idx])
            saveAccounts(context, all)
        }
    }

    fun signOutAccount(context: Context, accountId: String) {
        updateAccountInternal(context, accountId) {
            it.copy(accessToken = "", refreshToken = "", expiresAtMs = 0L, userEmail = "", userDisplayName = "", lastSyncCount = 0)
        }
        removeTracksForAccount(context, accountId)
        synchronized(freshUrlCache) { freshUrlCache.keys.removeAll { it.startsWith("$accountId|") } }
    }

    fun removeAccount(context: Context, accountId: String) {
        val remaining = loadAccounts(context).filterNot { it.accountId == accountId }
        saveAccounts(context, remaining)
        removeTracksForAccount(context, accountId)
        synchronized(freshUrlCache) { freshUrlCache.keys.removeAll { it.startsWith("$accountId|") } }
    }

    private fun removeTracksForAccount(context: Context, accountId: String) {
        val p = prefs(context)
        val raw = p.getString(KEY_TRACKS_JSON, "[]").orEmpty()
        runCatching {
            val arr = JSONArray(raw)
            val kept = JSONArray()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val acc = o.optString("accountId").ifBlank { "acc_1" }
                if (acc != accountId) kept.put(o)
            }
            p.edit().putString(KEY_TRACKS_JSON, kept.toString()).apply()
        }
    }

    // Legacy compatibility helpers
    fun loadConfig(context: Context): OneDriveConfig {
        val all = loadAccounts(context)
        val primary = all.firstOrNull { it.isSignedIn } ?: all.firstOrNull() ?: return OneDriveConfig()
        return OneDriveConfig(
            clientId = primary.clientId,
            tenantId = primary.tenantId,
            folderPath = primary.folderPath,
            userEmail = primary.userEmail,
            userDisplayName = primary.userDisplayName,
            isSignedIn = all.any { it.isSignedIn }
        )
    }

    fun saveAppSettings(context: Context, clientId: String, tenantId: String, folderPath: String) {
        val first = loadAccounts(context).firstOrNull()
        upsertAccountSettings(context, first?.accountId, first?.label ?: "OneDrive 1", clientId, tenantId, folderPath)
    }

    fun signOut(context: Context) {
        loadAccounts(context).forEach { signOutAccount(context, it.accountId) }
    }

    fun clearCachedSongs(context: Context) {
        prefs(context).edit().putString(KEY_TRACKS_JSON, "[]").apply()
        val all = loadAccounts(context).map { it.copy(lastSyncCount = 0) }
        saveAccounts(context, all)
        runCatching { thumbDir(context).listFiles()?.forEach { it.delete() } }
        synchronized(freshUrlCache) { freshUrlCache.clear() }
    }

    fun wipeAllConfigAndCache(context: Context) {
        prefs(context).edit().clear().apply()
        runCatching { thumbDir(context).listFiles()?.forEach { it.delete() } }
        synchronized(freshUrlCache) { freshUrlCache.clear() }
    }

    fun removeCachedSong(context: Context, songId: Long): Boolean {
        val p = prefs(context)
        val raw = p.getString(KEY_TRACKS_JSON, "[]").orEmpty()
        return runCatching {
            val arr = JSONArray(raw)
            val kept = JSONArray()
            var removed = false
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                if (o.optLong("id", 0L) == songId) {
                    o.optString("artPath").takeIf { it.isNotBlank() }?.let { runCatching { File(it).delete() } }
                    removed = true
                } else {
                    kept.put(o)
                }
            }
            if (removed) p.edit().putString(KEY_TRACKS_JSON, kept.toString()).apply()
            removed
        }.getOrDefault(false)
    }

    fun loadCachedSongs(context: Context): List<Song> {
        val raw = prefs(context).getString(KEY_TRACKS_JSON, "[]").orEmpty()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optLong("id", 0L)
                    val itemId = o.optString("itemId").takeIf { it.isNotBlank() } ?: continue
                    val accountId = o.optString("accountId").ifBlank { "acc_1" }
                    val title = o.optString("title", "Unknown Track")
                    val artist = o.optString("artist", "").ifBlank { "Unknown Artist" }
                    val album = o.optString("album", "").ifBlank { "Unknown Album" }
                    val fileName = o.optString("fileName", "$title.flac")
                    val mime = o.optString("mime", guessMime(fileName))
                    val size = o.optLong("size", 0L)
                    val durMs = o.optLong("durationMs", 0L)
                    val addedSec = o.optLong("addedSec", 0L)
                    val artPath = o.optString("artPath").takeIf { it.isNotBlank() }
                    val artUri = artPath?.let { p ->
                        val f = File(p)
                        if (f.exists() && f.length() > 0L) Uri.fromFile(f) else null
                    } ?: Uri.EMPTY
                    val bitrate = o.optInt("bitrateKbps", 0).takeIf { it > 0 }
                        ?: if (durMs > 0L && size > 0L) ((size * 8L) / durMs).toInt() else 320
                    add(
                        Song(
                            id = id,
                            title = title,
                            artist = artist,
                            albumArtist = o.optString("albumArtist", artist).ifBlank { artist },
                            album = album,
                            albumId = -((album.lowercase().hashCode().toLong() and 0x7FFFFFFFL) + 2_100_000_000L),
                            genre = o.optString("genre", "").ifBlank { "Music" },
                            year = o.optInt("year", 0),
                            trackNumber = o.optInt("trackNumber", 0),
                            durationMs = durMs,
                            sizeBytes = size,
                            dateAddedSec = addedSec,
                            dateModifiedSec = addedSec,
                            mimeType = mime,
                            displayName = fileName,
                            relativePath = o.optString("folderPath", "OneDrive/"),
                            dataPath = "",
                            bitrateKbps = bitrate,
                            uri = Uri.parse("onedrive://$accountId/$itemId"),
                            albumArtUri = artUri,
                            isCloudStream = true,
                            cloudProvider = "onedrive",
                            oneDriveItemId = itemId,
                            oneDriveAccountId = accountId,
                            oneDriveFileName = fileName,
                            oneDriveMime = mime
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun diagnoseNetworkError(context: Context, host: String, ex: Throwable): String {
        val msg = ex.message.orEmpty()
        val isDnsOrOffline = ex is UnknownHostException ||
            ex.cause is UnknownHostException ||
            msg.contains("Unable to resolve host", ignoreCase = true) ||
            msg.contains("No address associated with hostname", ignoreCase = true)
        if (!isDnsOrOffline) {
            return if (ex is SocketTimeoutException || ex.cause is SocketTimeoutException) {
                "Connection to $host timed out. Check your internet speed and tap Retry."
            } else {
                msg.ifBlank { "Network error contacting $host" }
            }
        }
        val netDetail = runCatching {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val active = cm.activeNetwork ?: return@runCatching "No active Wi-Fi or mobile data connection."
            val caps = cm.getNetworkCapabilities(active)
            val lp = cm.getLinkProperties(active)
            val parts = mutableListOf<String>()
            if (caps != null) {
                val hasInternet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                val validated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                if (!hasInternet) parts.add("network has no internet")
                else if (!validated) parts.add("no internet (check Wi-Fi/captive portal)")
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) parts.add("VPN active")
                when {
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> parts.add("Wi-Fi")
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> parts.add("Mobile data")
                }
            }
            val privateDns = lp?.privateDnsServerName
            if (!privateDns.isNullOrBlank()) parts.add("Private DNS: $privateDns")
            if (parts.isEmpty()) "DNS lookup failed." else parts.joinToString(" · ")
        }.getOrDefault("DNS lookup failed.")
        return "Cannot reach $host ($netDetail). Switch Wi-Fi ↔ Mobile Data or set Private DNS to Off/Automatic."
    }

    suspend fun startDeviceSignIn(context: Context, accountId: String): Pair<OneDriveDeviceCodePrompt?, String?> =
        withContext(Dispatchers.IO) {
            val acc = getAccount(context, accountId)
                ?: return@withContext null to "Add Client ID and Tenant ID first."
            if (!acc.hasAppIds) {
                return@withContext null to "Enter both Client ID and Tenant ID first."
            }
            val url = "https://login.microsoftonline.com/${URLEncoder.encode(acc.tenantId, "UTF-8")}/oauth2/v2.0/devicecode"
            val form = "client_id=${URLEncoder.encode(acc.clientId, "UTF-8")}" +
                "&scope=${URLEncoder.encode(SCOPE, "UTF-8")}"
            var lastErr: Throwable? = null
            for (attempt in 0..2) {
                val res = runCatching {
                    val (code, body) = postForm(url, form)
                    val json = JSONObject(body)
                    if (code !in 200..299) {
                        val desc = json.optString("error_description").ifBlank { json.optString("error") }.ifBlank { body.take(180) }
                        return@withContext null to desc
                    }
                    OneDriveDeviceCodePrompt(
                        accountId = acc.accountId,
                        userCode = json.getString("user_code"),
                        verificationUri = json.optString("verification_uri", "https://microsoft.com/devicelogin"),
                        deviceCode = json.getString("device_code"),
                        intervalSec = json.optInt("interval", 5).coerceIn(3, 15),
                        expiresInSec = json.optInt("expires_in", 900),
                        message = json.optString("message")
                    )
                }
                if (res.isSuccess) return@withContext res.getOrNull() to null
                lastErr = res.exceptionOrNull()
                if (attempt < 2) delay(700L * (attempt + 1))
            }
            null to diagnoseNetworkError(context, "login.microsoftonline.com", lastErr ?: IllegalStateException("Sign-in failed"))
        }

    /**
     * Checks Microsoft's token endpoint ONCE immediately (used on app resume and manual "Check Now").
     * Returns:
     *  - `Pair(true, msg)` when signed in successfully!
     *  - `Pair(false, msg)` when fatally declined/expired/errored.
     *  - `null` when still waiting (`authorization_pending`, `slow_down`, or transient network drop).
     */
    suspend fun checkDeviceTokenOnce(
        context: Context,
        prompt: OneDriveDeviceCodePrompt
    ): Pair<Boolean, String>? = withContext(Dispatchers.IO) {
        val acc = getAccount(context, prompt.accountId)
            ?: return@withContext false to "OneDrive account not found."
        val url = "https://login.microsoftonline.com/${URLEncoder.encode(acc.tenantId, "UTF-8")}/oauth2/v2.0/token"
        val form = "grant_type=${URLEncoder.encode("urn:ietf:params:oauth:grant-type:device_code", "UTF-8")}" +
            "&client_id=${URLEncoder.encode(acc.clientId, "UTF-8")}" +
            "&device_code=${URLEncoder.encode(prompt.deviceCode, "UTF-8")}"
        val (code, body) = runCatching { postForm(url, form) }.getOrElse {
            return@withContext null
        }
        val json = runCatching { JSONObject(body) }.getOrElse { JSONObject() }
        if (code in 200..299 && json.has("access_token")) {
            saveTokenResponse(context, prompt.accountId, json)
            fetchAndSaveProfile(context, prompt.accountId)
            return@withContext true to "Connected ${acc.label}!"
        }
        when (json.optString("error")) {
            "authorization_pending", "slow_down" -> null
            "authorization_declined" -> false to "Sign-in was declined."
            "expired_token" -> false to "Login code expired. Please try again."
            else -> {
                if (code in 500..599) return@withContext null
                val desc = json.optString("error_description").ifBlank { json.optString("error") }.ifBlank { "Sign-in failed ($code)" }
                false to desc
            }
        }
    }

    suspend fun pollDeviceToken(
        context: Context,
        prompt: OneDriveDeviceCodePrompt,
        onTransientStatus: ((String) -> Unit)? = null
    ): Pair<Boolean, String> =
        withContext(Dispatchers.IO) {
            val acc = getAccount(context, prompt.accountId)
                ?: return@withContext false to "OneDrive account not found."
            val url = "https://login.microsoftonline.com/${URLEncoder.encode(acc.tenantId, "UTF-8")}/oauth2/v2.0/token"
            val deadline = System.currentTimeMillis() + prompt.expiresInSec * 1000L
            var intervalMs = prompt.intervalSec * 1000L
            var consecutiveNetFailures = 0
            while (System.currentTimeMillis() < deadline) {
                delay(intervalMs)
                val form = "grant_type=${URLEncoder.encode("urn:ietf:params:oauth:grant-type:device_code", "UTF-8")}" +
                    "&client_id=${URLEncoder.encode(acc.clientId, "UTF-8")}" +
                    "&device_code=${URLEncoder.encode(prompt.deviceCode, "UTF-8")}"
                val netResult = runCatching { postForm(url, form) }
                if (netResult.isFailure) {
                    // NEVER abort the device-code flow on a single DNS/socket hiccup while switching apps!
                    consecutiveNetFailures++
                    val errHint = if (consecutiveNetFailures >= 2) {
                        "Waiting for network to finish sign-in… return here and tap \"Check Now\" after verifying."
                    } else {
                        "Reconnecting to Microsoft…"
                    }
                    onTransientStatus?.invoke(errHint)
                    intervalMs = (prompt.intervalSec * 1000L + 2_000L).coerceAtMost(10_000L)
                    continue
                }
                consecutiveNetFailures = 0
                intervalMs = prompt.intervalSec * 1000L
                val (code, body) = netResult.getOrThrow()
                val json = runCatching { JSONObject(body) }.getOrElse { JSONObject() }
                if (code in 200..299 && json.has("access_token")) {
                    saveTokenResponse(context, prompt.accountId, json)
                    fetchAndSaveProfile(context, prompt.accountId)
                    return@withContext true to "Connected ${acc.label}!"
                }
                when (json.optString("error")) {
                    "authorization_pending" -> continue
                    "slow_down" -> { intervalMs = (intervalMs + 5000L).coerceAtMost(20_000L); continue }
                    "authorization_declined" -> return@withContext false to "Sign-in was declined."
                    "expired_token" -> return@withContext false to "Login code expired. Please try again."
                    else -> {
                        if (code in 500..599) continue
                        val desc = json.optString("error_description").ifBlank { json.optString("error") }.ifBlank { "Sign-in failed ($code)" }
                        return@withContext false to desc
                    }
                }
            }
            false to "Login code expired. Please try again."
        }

    private fun saveTokenResponse(context: Context, accountId: String, json: JSONObject) {
        val access = json.optString("access_token")
        val refresh = json.optString("refresh_token")
        val expiresIn = json.optLong("expires_in", 3600L)
        val expiresAt = System.currentTimeMillis() + (expiresIn - 120L).coerceAtLeast(60L) * 1000L
        updateAccountInternal(context, accountId) {
            it.copy(
                accessToken = access.ifBlank { it.accessToken },
                refreshToken = refresh.ifBlank { it.refreshToken },
                expiresAtMs = expiresAt
            )
        }
    }

    private fun fetchAndSaveProfile(context: Context, accountId: String) {
        val token = getAccount(context, accountId)?.accessToken.orEmpty()
        if (token.isBlank()) return
        runCatching {
            val (code, body) = getJson("https://graph.microsoft.com/v1.0/me?\$select=displayName,mail,userPrincipalName", token)
            if (code in 200..299) {
                val o = JSONObject(body)
                val email = o.optString("mail").ifBlank { o.optString("userPrincipalName") }
                val name = o.optString("displayName").ifBlank { email.substringBefore("@") }
                updateAccountInternal(context, accountId) {
                    it.copy(userEmail = email, userDisplayName = name)
                }
            }
        }
    }

    suspend fun ensureValidAccessToken(context: Context, accountId: String? = null): String? =
        withContext(Dispatchers.IO) {
            val acc = getAccount(context, accountId) ?: return@withContext null
            if (acc.accessToken.isNotBlank() && System.currentTimeMillis() < acc.expiresAtMs) {
                return@withContext acc.accessToken
            }
            if (acc.refreshToken.isBlank() || !acc.hasAppIds) return@withContext null
            runCatching {
                val url = "https://login.microsoftonline.com/${URLEncoder.encode(acc.tenantId, "UTF-8")}/oauth2/v2.0/token"
                val form = "client_id=${URLEncoder.encode(acc.clientId, "UTF-8")}" +
                    "&grant_type=refresh_token" +
                    "&refresh_token=${URLEncoder.encode(acc.refreshToken, "UTF-8")}" +
                    "&scope=${URLEncoder.encode(SCOPE, "UTF-8")}"
                val (code, body) = postForm(url, form)
                if (code in 200..299) {
                    val json = JSONObject(body)
                    if (json.has("access_token")) {
                        saveTokenResponse(context, acc.accountId, json)
                        return@runCatching json.getString("access_token")
                    }
                }
                null
            }.getOrNull()
        }

    /**
     * Syncs ALL connected OneDrive accounts (1, 2, 3+) and merges every song into ONE unified list!
     */
    suspend fun syncAllAccounts(context: Context): OneDriveSyncResult = withContext(Dispatchers.IO) {
        val signedIn = loadAccounts(context).filter { it.isSignedIn }
        if (signedIn.isEmpty()) {
            return@withContext OneDriveSyncResult(0, 0, "Sign in to at least one OneDrive account first.")
        }
        var total = 0
        var errors = 0
        var lastErr = ""
        for (acc in signedIn) {
            val res = syncSingleAccount(context, acc.accountId)
            total += res.newlyAdded
            if (res.message.contains("HTTP", true) || res.message.contains("Cannot reach", true) || res.message.contains("expired", true) || res.message.contains("not found", true)) {
                errors++
                lastErr = "${acc.label}: ${res.message}"
            }
        }
        val finalCount = loadCachedSongs(context).size
        val msg = when {
            errors == 0 -> "Synced $finalCount songs across ${signedIn.size} OneDrive ${if (signedIn.size == 1) "account" else "accounts"}!"
            finalCount > 0 -> "Synced $finalCount songs ($errors issue: $lastErr)"
            else -> lastErr.ifBlank { "Could not sync OneDrive accounts" }
        }
        OneDriveSyncResult(finalCount, total, msg)
    }

    suspend fun syncAudioLibrary(context: Context): OneDriveSyncResult = syncAllAccounts(context)

    suspend fun syncSingleAccount(context: Context, accountId: String): OneDriveSyncResult =
        withContext(Dispatchers.IO) {
            val acc = getAccount(context, accountId)
                ?: return@withContext OneDriveSyncResult(0, 0, "OneDrive account not found.")
            if (!acc.isSignedIn) {
                return@withContext OneDriveSyncResult(0, 0, "Sign in to ${acc.label} first.")
            }
            val token = ensureValidAccessToken(context, acc.accountId)
                ?: return@withContext OneDriveSyncResult(0, 0, "${acc.label} session expired — sign in again.")

            val select = "id,name,size,file,audio,folder,parentReference,lastModifiedDateTime"
            val startUrl = if (acc.folderPath.isNotBlank()) {
                val encodedPath = acc.folderPath.split("/").filter { it.isNotBlank() }
                    .joinToString("/") { URLEncoder.encode(it, "UTF-8").replace("+", "%20") }
                "https://graph.microsoft.com/v1.0/me/drive/root:/$encodedPath:/children?\$top=200&\$select=$select&\$expand=thumbnails(\$select=medium)"
            } else {
                "https://graph.microsoft.com/v1.0/me/drive/root/children?\$top=200&\$select=$select&\$expand=thumbnails(\$select=medium)"
            }

            // Preserve existing enriched metadata & HD art for this account so re-sync never wipes good metadata!
            val existingByKey = mutableMapOf<String, JSONObject>()
            val keptOtherAccounts = JSONArray()
            runCatching {
                val prevArr = JSONArray(prefs(context).getString(KEY_TRACKS_JSON, "[]").orEmpty())
                for (i in 0 until prevArr.length()) {
                    val o = prevArr.optJSONObject(i) ?: continue
                    val oAcc = o.optString("accountId").ifBlank { "acc_1" }
                    if (oAcc == acc.accountId) {
                        existingByKey[o.optString("itemId")] = o
                    } else {
                        keptOtherAccounts.put(o)
                    }
                }
            }

            val queue = ArrayDeque<String>()
            queue.add(startUrl)
            var foldersVisited = 0
            val newAccArr = JSONArray()
            val seenIds = mutableSetOf<String>()

            while (queue.isNotEmpty() && foldersVisited < MAX_WALK_FOLDERS && newAccArr.length() < MAX_AUDIO_TRACKS_PER_ACCOUNT) {
                val nextStart = queue.removeFirst()
                foldersVisited++
                var pageUrl: String? = nextStart
                while (pageUrl != null && newAccArr.length() < MAX_AUDIO_TRACKS_PER_ACCOUNT) {
                    val (code, body) = runCatching { getJson(pageUrl, token) }.getOrElse { ex ->
                        return@withContext OneDriveSyncResult(0, 0, diagnoseNetworkError(context, "graph.microsoft.com", ex))
                    }
                    if (code == 404 && foldersVisited == 1 && acc.folderPath.isNotBlank()) {
                        return@withContext OneDriveSyncResult(
                            0, 0, "Folder \"${acc.folderPath}\" not found in ${acc.label}."
                        )
                    }
                    if (code !in 200..299) {
                        val err = runCatching { JSONObject(body).optJSONObject("error")?.optString("message") }.getOrNull()
                        return@withContext OneDriveSyncResult(0, 0, "HTTP $code: ${err ?: body.take(100)}")
                    }
                    val root = JSONObject(body)
                    val items = root.optJSONArray("value") ?: JSONArray()
                    for (i in 0 until items.length()) {
                        val it = items.optJSONObject(i) ?: continue
                        val itemId = it.optString("id").takeIf { s -> s.isNotBlank() } ?: continue
                        if (it.has("folder") && !it.isNull("folder")) {
                            if (queue.size + foldersVisited < MAX_WALK_FOLDERS) {
                                queue.add("https://graph.microsoft.com/v1.0/me/drive/items/$itemId/children?\$top=200&\$select=$select&\$expand=thumbnails(\$select=medium)")
                            }
                            continue
                        }
                        val name = it.optString("name").ifBlank { continue }
                        val mimeRaw = it.optJSONObject("file")?.optString("mimeType").orEmpty()
                        if (!isAudioFile(name, mimeRaw)) continue
                        if (!seenIds.add(itemId)) continue

                        val prev = existingByKey[itemId]
                        val isLocked = prev?.optBoolean("metadataLocked", false) == true
                        val size = it.optLong("size", 0L)
                        val audio = it.optJSONObject("audio")
                        val (parsedTitle, parsedArtist, _) = parseTrackInfoFromFilename(name)
                        val title = if (isLocked && prev != null) {
                            prev.optString("title").ifBlank { parsedTitle }
                        } else {
                            val rawTitle = audio?.optString("title").orEmpty().ifBlank { parsedTitle }
                            SmartMetadataScanner.cleanSongTitleOnly(rawTitle).ifBlank { rawTitle }
                        }
                        val artist = if (isLocked && prev != null) {
                            prev.optString("artist")
                        } else {
                            audio?.optString("artist").orEmpty().trim()
                                .ifBlank { prev?.optString("artist").orEmpty().takeIf { !isPlaceholder(it) }.orEmpty() }
                                .ifBlank { parsedArtist }
                        }
                        val albumArtist = if (isLocked && prev != null) {
                            prev.optString("albumArtist").ifBlank { artist }
                        } else {
                            audio?.optString("albumArtist").orEmpty().trim()
                                .ifBlank { prev?.optString("albumArtist").orEmpty().takeIf { !isPlaceholder(it) }.orEmpty() }
                                .ifBlank { artist }
                        }
                        val album = if (isLocked && prev != null) {
                            prev.optString("album")
                        } else {
                            audio?.optString("album").orEmpty().trim()
                                .ifBlank { prev?.optString("album").orEmpty().takeIf { !isPlaceholder(it) }.orEmpty() }
                        }
                        val genre = if (isLocked && prev != null) {
                            prev.optString("genre")
                        } else {
                            audio?.optString("genre").orEmpty().trim()
                                .ifBlank { prev?.optString("genre").orEmpty().takeIf { !isPlaceholder(it) }.orEmpty() }
                        }
                        val year = if (isLocked && prev != null && prev.optInt("year", 0) > 0) {
                            prev.optInt("year", 0)
                        } else {
                            (audio?.optInt("year", 0) ?: 0).takeIf { y -> y > 0 } ?: prev?.optInt("year", 0) ?: 0
                        }
                        val trackNum = audio?.optInt("track", 0) ?: 0
                        val durMs = (audio?.optLong("duration", 0L) ?: 0L).takeIf { d -> d > 0L } ?: prev?.optLong("durationMs", 0L) ?: 0L
                        val bitrateKbps = audio?.optInt("bitrate", 0) ?: 0
                        val mime = mimeRaw.takeIf { m -> m.startsWith("audio/") } ?: guessMime(name)
                        val parentName = it.optJSONObject("parentReference")?.optString("path").orEmpty().substringAfterLast('/', "")
                        val stableNegId = -(((acc.accountId + "|" + itemId).hashCode().toLong() and 0x3FFFFFFFL) + 2_000_000_000L)

                        val existingArt = prev?.optString("artPath").orEmpty()
                        val artPath = if (isLocked && existingArt.isNotBlank() && File(existingArt).exists()) {
                            existingArt
                        } else if (!isLowResArtFile(existingArt)) {
                            existingArt
                        } else {
                            val thumbUrl = it.optJSONArray("thumbnails")?.optJSONObject(0)?.optJSONObject("medium")?.optString("url")?.takeIf { u -> u.isNotBlank() }
                            thumbUrl?.let { u -> downloadThumbLocally(context, u, "${acc.accountId}_$itemId") }.orEmpty()
                        }

                        it.optString("@microsoft.graph.downloadUrl").takeIf { u -> u.isNotBlank() }?.let { preUrl ->
                            synchronized(freshUrlCache) {
                                freshUrlCache["${acc.accountId}|$itemId"] = preUrl to System.currentTimeMillis()
                            }
                        }

                        newAccArr.put(JSONObject().apply {
                            put("id", stableNegId)
                            put("accountId", acc.accountId)
                            put("itemId", itemId)
                            put("title", title)
                            put("artist", artist)
                            put("albumArtist", albumArtist)
                            put("album", album)
                            put("fileName", name)
                            put("mime", mime)
                            put("size", size)
                            put("durationMs", durMs)
                            put("bitrateKbps", bitrateKbps)
                            put("genre", genre)
                            put("year", year)
                            put("trackNumber", trackNum)
                            put("addedSec", prev?.optLong("addedSec", 0L)?.takeIf { it > 0L } ?: (System.currentTimeMillis() / 1000L))
                            put("folderPath", "OneDrive/${acc.label}/$parentName/")
                            if (artPath.isNotBlank()) put("artPath", artPath)
                            if (isLocked) put("metadataLocked", true)
                        })
                    }
                    pageUrl = root.optString("@odata.nextLink").takeIf { it.isNotBlank() }
                }
            }

            // Merge other accounts + this account into ONE unified tracks_json!
            for (i in 0 until newAccArr.length()) keptOtherAccounts.put(newAccArr.getJSONObject(i))
            prefs(context).edit().putString(KEY_TRACKS_JSON, keptOtherAccounts.toString()).apply()
            updateAccountInternal(context, acc.accountId) { it.copy(lastSyncCount = newAccArr.length()) }

            val count = newAccArr.length()
            val msg = if (count > 0) "Synced $count songs from ${acc.label}!" else "No audio files in ${acc.label}${if (acc.folderPath.isNotBlank()) " / ${acc.folderPath}" else ""}."
            OneDriveSyncResult(keptOtherAccounts.length(), count, msg)
        }

    suspend fun resolveFreshDownloadUrlWithError(
        context: Context,
        itemId: String,
        accountId: String? = null,
        forceRefresh: Boolean = false
    ): Pair<String?, String?> = withContext(Dispatchers.IO) {
        val acc = getAccount(context, accountId)
            ?: return@withContext null to "OneDrive account not found."
        val cacheKey = "${acc.accountId}|$itemId"
        val now = System.currentTimeMillis()
        if (!forceRefresh) {
            synchronized(freshUrlCache) {
                freshUrlCache[cacheKey]?.let { (url, ts) ->
                    if (now - ts < 40 * 60 * 1000L) return@withContext url to null
                }
            }
        }
        val token = ensureValidAccessToken(context, acc.accountId)
            ?: return@withContext null to "${acc.label} session expired — sign in again in Settings → OneDrive"

        val safeId = URLEncoder.encode(itemId, "UTF-8").replace("+", "%20")
        var lastError: String? = null

        runCatching {
            val url = "https://graph.microsoft.com/v1.0/me/drive/items/$safeId"
            val (code, body) = getJson(url, token)
            if (code in 200..299) {
                val dlUrl = JSONObject(body).optString("@microsoft.graph.downloadUrl").takeIf { it.isNotBlank() }
                if (dlUrl != null) {
                    synchronized(freshUrlCache) { freshUrlCache[cacheKey] = dlUrl to now }
                    return@withContext dlUrl to null
                }
            } else {
                val gMsg = runCatching { JSONObject(body).optJSONObject("error")?.optString("message") }.getOrNull()
                lastError = if (code == 401) "${acc.label} session expired (HTTP 401)" else "OneDrive HTTP $code${gMsg?.takeIf { it.isNotBlank() }?.let { ": $it" } ?: ""}"
            }
        }.onFailure { ex ->
            lastError = diagnoseNetworkError(context, "graph.microsoft.com", ex)
        }

        runCatching {
            val contentUrl = "https://graph.microsoft.com/v1.0/me/drive/items/$safeId/content"
            val conn = (URL(contentUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"; instanceFollowRedirects = false; connectTimeout = 10_000; readTimeout = 15_000
                setRequestProperty("Authorization", "Bearer $token")
            }
            val cCode = conn.responseCode
            val loc = conn.getHeaderField("Location")?.takeIf { it.isNotBlank() }
            conn.disconnect()
            if (cCode in 300..399 && loc != null) {
                synchronized(freshUrlCache) { freshUrlCache[cacheKey] = loc to now }
                return@withContext loc to null
            } else if (lastError == null) {
                lastError = "OneDrive stream HTTP $cCode"
            }
        }.onFailure { ex ->
            if (lastError == null) lastError = diagnoseNetworkError(context, "graph.microsoft.com", ex)
        }

        null to (lastError ?: "Could not get OneDrive stream URL")
    }

    suspend fun resolveFreshDownloadUrl(
        context: Context,
        itemId: String,
        accountId: String? = null,
        forceRefresh: Boolean = false
    ): String? = resolveFreshDownloadUrlWithError(context, itemId, accountId, forceRefresh).first

    fun updateCachedDuration(context: Context, itemId: String, durationMs: Long) {
        if (durationMs <= 0L) return
        val p = prefs(context)
        val raw = p.getString(KEY_TRACKS_JSON, "[]").orEmpty()
        runCatching {
            val arr = JSONArray(raw)
            var changed = false
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                if (o.optString("itemId") == itemId && o.optLong("durationMs", 0L) <= 0L) {
                    o.put("durationMs", durationMs)
                    changed = true
                    break
                }
            }
            if (changed) p.edit().putString(KEY_TRACKS_JSON, arr.toString()).apply()
        }
    }

    data class OneDriveLivePresence(
        val exists: Boolean,
        val accountLabel: String? = null,
        val prunedStaleCount: Int = 0,
        val checkedLive: Boolean = false
    )

    private fun buildSafeUploadFileName(song: Song): String {
        val rawBase = song.displayName.ifBlank { "${song.title}.mp3" }
            .replace(Regex("""[\\/:*?"<>|]"""), "_")
            .trim()
        val hasLeadingNumber = Regex("""^\d{1,3}\s*[-._\s]""").containsMatchIn(rawBase)
        return if (!hasLeadingNumber && song.trackNumber > 0) {
            "%02d - %s".format(song.trackNumber, rawBase)
        } else {
            rawBase
        }
    }

    private fun encodeDrivePath(path: String): String =
        path.split("/").filter { it.isNotBlank() }
            .joinToString("/") { URLEncoder.encode(it, "UTF-8").replace("+", "%20") }

    private fun isItemDeletedJson(body: String): Boolean = runCatching {
        val obj = JSONObject(body)
        obj.has("deleted") && !obj.isNull("deleted")
    }.getOrDefault(false)

    /**
     * Produces normalized song-name keys for matching across Telegram <-> OneDrive
     * (strips track numbers like "01 - ", file extensions, and "(From \"Movie\")" tags).
     */
    fun normalizedNameKeysForSong(song: Song): Set<String> {
        val out = linkedSetOf<String>()
        fun addCleaned(raw: String) {
            val s = raw.trim()
            if (s.isBlank()) return
            val noFrom = s.replace(Regex("""[\(\[\{]\s*from\s+[^\)\]\}]*[\)\]\}]""", RegexOption.IGNORE_CASE), " ")
            val noTrackNum = noFrom.replace(Regex("""^\d{1,3}\s*[-._)\]]\s*"""), "")
            val k1 = norm(SmartMetadataScanner.cleanSongTitleOnly(s))
            val k2 = norm(noFrom)
            val k3 = norm(noTrackNum)
            if (k1.length >= 2) out.add(k1)
            if (k2.length >= 2) out.add(k2)
            if (k3.length >= 2) out.add(k3)
        }
        addCleaned(song.title)
        addCleaned(song.displayName.substringBeforeLast('.'))
        return out
    }

    fun buildNormalizedNameSet(songs: List<Song>, targetAccountId: String? = null): MutableSet<String> {
        val set = mutableSetOf<String>()
        for (s in songs) {
            if (!targetAccountId.isNullOrBlank() && s.oneDriveAccountId != targetAccountId) continue
            set.addAll(normalizedNameKeysForSong(s))
        }
        return set
    }

    private fun findCachedMatches(context: Context, song: Song, targetAccountId: String? = null): List<Song> {
        val songKeys = normalizedNameKeysForSong(song)
        if (songKeys.isEmpty()) return emptyList()
        return loadCachedSongs(context).filter { existing ->
            if (!targetAccountId.isNullOrBlank() && existing.oneDriveAccountId != targetAccountId) return@filter false
            normalizedNameKeysForSong(existing).any { it in songKeys }
        }
    }

    /**
     * Fast NAME-FIRST live check against OneDrive (BEFORE downloading bytes from Telegram!):
     * checks synced cache + target upload path + Graph search query so existing songs skip downloading completely.
     */
    suspend fun isSongPresentByNameLive(
        context: Context,
        song: Song,
        targetAccountId: String? = null
    ): OneDriveLivePresence = withContext(Dispatchers.IO) {
        val baseCheck = checkSongPresentLive(context, song, targetAccountId)
        if (baseCheck.exists) return@withContext baseCheck

        val accounts = loadAccounts(context).filter { acc ->
            acc.isSignedIn && (targetAccountId.isNullOrBlank() || acc.accountId == targetAccountId)
        }
        val targetKeys = normalizedNameKeysForSong(song)
        val searchTerm = SmartMetadataScanner.cleanSongTitleOnly(song.title)
            .ifBlank { song.title }
            .replace(Regex("""['"]"""), "")
            .trim()
        if (searchTerm.length < 2 || accounts.isEmpty()) return@withContext baseCheck

        for (acc in accounts) {
            val token = ensureValidAccessToken(context, acc.accountId) ?: continue
            val encQ = URLEncoder.encode(searchTerm, "UTF-8").replace("+", "%20")
            val searchUrl = "https://graph.microsoft.com/v1.0/me/drive/root/search(q='$encQ')?\$top=15&\$select=id,name,file,deleted"
            runCatching {
                val (code, body) = getJson(searchUrl, token)
                if (code !in 200..299) return@runCatching
                val arr = JSONObject(body).optJSONArray("value") ?: return@runCatching
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    if (item.has("deleted") && !item.isNull("deleted")) continue
                    val fname = item.optString("name").trim()
                    val mimeRaw = item.optJSONObject("file")?.optString("mimeType").orEmpty()
                    if (!isAudioFile(fname, mimeRaw)) continue
                    val stem = fname.substringBeforeLast('.')
                        .replace(Regex("""^\d{1,3}\s*[-._)\]]\s*"""), "")
                    val itemKey = norm(SmartMetadataScanner.cleanSongTitleOnly(stem))
                    val rawKey = norm(stem)
                    if ((itemKey.length >= 2 && itemKey in targetKeys) || (rawKey.length >= 2 && rawKey in targetKeys)) {
                        return@withContext OneDriveLivePresence(
                            exists = true,
                            accountLabel = acc.label,
                            prunedStaleCount = baseCheck.prunedStaleCount,
                            checkedLive = true
                        )
                    }
                }
            }
        }
        baseCheck
    }

    /**
     * Checks Microsoft Graph API LIVE to verify whether a song truly exists in OneDrive right now.
     * Any cached entry whose remote item returns 404 (or is in the Recycle Bin) is automatically pruned
     * so deleting a file directly in OneDrive immediately allows re-uploading it from the app!
     */
    suspend fun checkSongPresentLive(
        context: Context,
        song: Song,
        targetAccountId: String? = null
    ): OneDriveLivePresence = withContext(Dispatchers.IO) {
        val accounts = loadAccounts(context).filter { acc ->
            acc.isSignedIn && (targetAccountId.isNullOrBlank() || acc.accountId == targetAccountId)
        }
        if (accounts.isEmpty()) return@withContext OneDriveLivePresence(exists = false, checkedLive = false)

        val accountMap = accounts.associateBy { it.accountId }
        val tokenCache = mutableMapOf<String, String?>()
        suspend fun tokenFor(accountId: String): String? {
            if (!tokenCache.containsKey(accountId)) {
                tokenCache[accountId] = ensureValidAccessToken(context, accountId)
            }
            return tokenCache[accountId]
        }

        var pruned = 0
        var checkedLive = false

        // 1. Verify any cached matches directly by Graph itemId; auto-prune deleted ones!
        val cachedMatches = findCachedMatches(context, song, targetAccountId)
        for (existing in cachedMatches) {
            val accId = existing.oneDriveAccountId ?: continue
            val itemId = existing.oneDriveItemId ?: continue
            val acc = accountMap[accId] ?: continue
            val token = tokenFor(accId) ?: continue
            val safeId = URLEncoder.encode(itemId, "UTF-8").replace("+", "%20")
            runCatching {
                val (code, body) = getJson("https://graph.microsoft.com/v1.0/me/drive/items/$safeId", token)
                checkedLive = true
                when {
                    code == 404 || (code in 200..299 && isItemDeletedJson(body)) -> {
                        if (removeCachedSong(context, existing.id)) pruned++
                        synchronized(freshUrlCache) { freshUrlCache.remove("$accId|$itemId") }
                    }
                    code in 200..299 -> {
                        return@withContext OneDriveLivePresence(
                            exists = true,
                            accountLabel = acc.label,
                            prunedStaleCount = pruned,
                            checkedLive = true
                        )
                    }
                }
            }
        }

        // 2. Also verify the exact target upload path live (handles files uploaded outside sync).
        val safeName = buildSafeUploadFileName(song)
        for (acc in accounts) {
            val token = tokenFor(acc.accountId) ?: continue
            val folderPrefix = acc.folderPath.trim('/').let { if (it.isNotBlank()) "$it/" else "" }
            val encodedPath = encodeDrivePath(folderPrefix + safeName)
            runCatching {
                val (code, body) = getJson("https://graph.microsoft.com/v1.0/me/drive/root:/$encodedPath", token)
                checkedLive = true
                if (code in 200..299 && !isItemDeletedJson(body)) {
                    return@withContext OneDriveLivePresence(
                        exists = true,
                        accountLabel = acc.label,
                        prunedStaleCount = pruned,
                        checkedLive = true
                    )
                }
            }
        }

        OneDriveLivePresence(exists = false, prunedStaleCount = pruned, checkedLive = checkedLive)
    }

    fun isSongPresent(context: Context, song: Song): Boolean = findCachedMatches(context, song).isNotEmpty()

    private fun streamCacheDir(context: Context): File =
        File(context.cacheDir, "od_stream_cache").apply { mkdirs() }

    private fun trimStreamCacheIfNeeded(dir: File, maxBytes: Long = 120L * 1024L * 1024L) {
        runCatching {
            val files = dir.listFiles()?.filter { it.isFile && !it.name.endsWith(".part") } ?: return
            var total = files.sumOf { it.length() }
            if (total <= maxBytes) return
            files.sortedBy { it.lastModified() }.forEach { f ->
                if (total <= maxBytes) return@forEach
                val sz = f.length()
                if (f.delete()) total -= sz
            }
        }
    }

    private fun awaitWhilePaused(
        isPaused: () -> Boolean,
        isCancelled: () -> Boolean,
        onPauseStateChanged: (Boolean) -> Unit
    ): Boolean {
        if (isCancelled()) return true
        if (isPaused()) {
            onPauseStateChanged(true)
            while (isPaused() && !isCancelled()) {
                try {
                    Thread.sleep(200L)
                } catch (_: InterruptedException) {
                    return true
                }
            }
            onPauseStateChanged(false)
        }
        return isCancelled()
    }

    /**
     * Fetches a OneDrive track strictly into private app temp cache (`cacheDir/od_stream_cache/`)
     * for direct OneDrive -> Telegram forwarding. NEVER writes to MediaStore / device Music!
     */
    suspend fun fetchStreamToTempCache(
        context: Context,
        song: Song,
        isPaused: () -> Boolean = { false },
        isCancelled: () -> Boolean = { false },
        onPauseStateChanged: (Boolean) -> Unit = {},
        onProgress: (Int) -> Unit = {}
    ): Pair<File?, String?> = withContext(Dispatchers.IO) {
        val itemId = song.oneDriveItemId ?: return@withContext null to "Missing OneDrive item ID"
        val dir = streamCacheDir(context)
        val safeName = (song.oneDriveFileName ?: song.displayName.ifBlank { "${song.title}.mp3" })
            .replace(Regex("""[\\/:*?"<>|]"""), "_")
        val ext = safeName.substringAfterLast('.', "mp3").lowercase()
            .takeIf { it in setOf("mp3", "m4a", "aac", "flac", "wav", "ogg", "opus", "mp4", "alac") }
            ?: "mp3"
        val key = "${song.id}_${itemId.takeLast(12)}".replace(Regex("""[^a-zA-Z0-9_-]"""), "_")
        val finalFile = File(dir, "$key.$ext")
        val tempFile = File(dir, "$key.$ext.part")

        if (finalFile.exists() && finalFile.length() > 1024L &&
            (song.sizeBytes <= 0L || finalFile.length() >= song.sizeBytes - 1024L)
        ) {
            finalFile.setLastModified(System.currentTimeMillis())
            onProgress(100)
            return@withContext finalFile to null
        }

        if (awaitWhilePaused(isPaused, isCancelled, onPauseStateChanged)) {
            return@withContext null to "Cancelled"
        }
        val (dlUrl, err) = resolveFreshDownloadUrlWithError(context, itemId, song.oneDriveAccountId, forceRefresh = true)
        if (dlUrl == null) return@withContext null to (err ?: "Could not get OneDrive stream link")

        var lastErr: String? = null
        var attempt = 1
        while (attempt <= 3) {
            if (awaitWhilePaused(isPaused, isCancelled, onPauseStateChanged)) {
                runCatching { tempFile.delete() }
                return@withContext null to "Cancelled"
            }
            var pausedDuringRead = false
            val ok = runCatching {
                val conn = (URL(dlUrl).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 15_000
                    readTimeout = 90_000
                    instanceFollowRedirects = true
                }
                val code = conn.responseCode
                if (code !in 200..299) {
                    lastErr = "OneDrive stream HTTP $code"
                    conn.disconnect()
                    return@runCatching false
                }
                val totalLen = conn.contentLengthLong.takeIf { it > 0L } ?: song.sizeBytes
                conn.inputStream.use { inp ->
                    tempFile.outputStream().use { out ->
                        val buf = ByteArray(32 * 1024)
                        var got = 0L
                        var lastPct = -1
                        while (true) {
                            if (isCancelled()) {
                                conn.disconnect()
                                return@runCatching false
                            }
                            if (isPaused()) {
                                pausedDuringRead = true
                                conn.disconnect()
                                return@runCatching false
                            }
                            val n = inp.read(buf)
                            if (n <= 0) break
                            out.write(buf, 0, n)
                            got += n
                            if (totalLen > 0L) {
                                val pct = ((got * 100L) / totalLen).toInt().coerceIn(0, 99)
                                if (pct != lastPct) {
                                    lastPct = pct
                                    onProgress(pct)
                                }
                            }
                        }
                    }
                }
                conn.disconnect()
                tempFile.exists() && tempFile.length() > 1024L
            }.getOrElse { ex ->
                if (!pausedDuringRead && !isCancelled()) {
                    lastErr = diagnoseNetworkError(context, "OneDrive", ex)
                }
                false
            }
            if (isCancelled()) {
                runCatching { tempFile.delete() }
                return@withContext null to "Cancelled"
            }
            if (pausedDuringRead) {
                runCatching { tempFile.delete() }
                if (awaitWhilePaused(isPaused, isCancelled, onPauseStateChanged)) {
                    return@withContext null to "Cancelled"
                }
                continue
            }
            if (ok) {
                if (finalFile.exists()) finalFile.delete()
                tempFile.renameTo(finalFile)
                trimStreamCacheIfNeeded(dir)
                onProgress(100)
                return@withContext finalFile to null
            }
            runCatching { tempFile.delete() }
            if (attempt < 3) {
                var slept = 0L
                while (slept < 1200L * attempt) {
                    if (awaitWhilePaused(isPaused, isCancelled, onPauseStateChanged)) {
                        return@withContext null to "Cancelled"
                    }
                    Thread.sleep(200L)
                    slept += 200L
                }
            }
            attempt++
        }
        null to (lastErr ?: "Could not fetch OneDrive audio")
    }

    suspend fun uploadSongToOneDrive(
        context: Context,
        song: Song,
        accountId: String? = null,
        overrideSourceFile: File? = null,
        isPaused: () -> Boolean = { false },
        isCancelled: () -> Boolean = { false },
        onPauseStateChanged: (Boolean) -> Unit = {},
        onProgress: (Int) -> Unit = {}
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val acc = getAccount(context, accountId)
            ?: return@withContext false to "Sign in to OneDrive in Settings first."
        if (!acc.isSignedIn) return@withContext false to "Sign in to ${acc.label} first."
        if (awaitWhilePaused(isPaused, isCancelled, onPauseStateChanged)) {
            return@withContext false to "Cancelled"
        }
        val livePresence = isSongPresentByNameLive(context, song, acc.accountId)
        if (livePresence.exists) {
            return@withContext false to "This song is already present in ${livePresence.accountLabel ?: acc.label}."
        }
        val token = ensureValidAccessToken(context, acc.accountId)
            ?: return@withContext false to "${acc.label} session expired — sign in again."

        val safeName = buildSafeUploadFileName(song)
        val folderPrefix = acc.folderPath.trim('/').let { if (it.isNotBlank()) "$it/" else "" }
        val encodedPath = encodeDrivePath(folderPrefix + safeName)

        // When forwarding directly from Telegram cache, read from overrideSourceFile (never touch MediaStore!).
        val taggedFile = if (overrideSourceFile != null) null else AudioTagEmbedder.createTaggedCopyIfSupported(context, song)
        val activeFile = taggedFile ?: overrideSourceFile
        val localSize = activeFile?.takeIf { it.exists() && it.length() > 0L }?.length()
            ?: if (song.sizeBytes > 0L) song.sizeBytes else {
                runCatching { context.contentResolver.openAssetFileDescriptor(song.uri, "r")?.use { it.length } ?: -1L }.getOrDefault(-1L)
            }
        if (localSize <= 0L) {
            taggedFile?.delete()
            return@withContext false to "Could not read audio file size."
        }

        val sessionUrl = "https://graph.microsoft.com/v1.0/me/drive/root:/$encodedPath:/createUploadSession"
        val bodyJson = JSONObject().put("item", JSONObject().put("@microsoft.graph.conflictBehavior", "fail")).toString()
        val (sCode, sBody) = runCatching {
            val conn = (URL(sessionUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"; doOutput = true; connectTimeout = 12_000; readTimeout = 20_000
                setRequestProperty("Authorization", "Bearer $token")
                setRequestProperty("Content-Type", "application/json")
            }
            conn.outputStream.use { it.write(bodyJson.toByteArray(Charsets.UTF_8)) }
            val c = conn.responseCode
            val b = (if (c in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            conn.disconnect()
            c to b
        }.getOrElse { ex ->
            taggedFile?.delete()
            return@withContext false to diagnoseNetworkError(context, "graph.microsoft.com", ex)
        }

        if (sCode == 409) {
            taggedFile?.delete()
            return@withContext false to "This song is already present in ${acc.label}."
        }
        if (sCode == 403) {
            taggedFile?.delete()
            return@withContext false to "Add Files.ReadWrite in Microsoft Entra → API permissions, then Sign Out & Sign In again."
        }
        if (sCode !in 200..299) {
            taggedFile?.delete()
            val err = runCatching { JSONObject(sBody).optJSONObject("error")?.optString("message") }.getOrNull()
            return@withContext false to "OneDrive upload error (HTTP $sCode): ${err ?: sBody.take(120)}"
        }
        val uploadUrl = runCatching { JSONObject(sBody).optString("uploadUrl") }.getOrNull()?.takeIf { it.isNotBlank() }
            ?: run {
                taggedFile?.delete()
                return@withContext false to "OneDrive did not return an upload URL."
            }

        var finalChunkBody = ""
        try {
            runCatching {
                val inputStream = if (activeFile != null && activeFile.exists()) {
                    activeFile.inputStream()
                } else {
                    AudioTagEmbedder.openStreamForUpload(context, song, taggedFile)
                }
                inputStream?.use { inp ->
                    val buffer = ByteArray(CHUNK_SIZE_BYTES)
                    var offset = 0L
                    while (offset < localSize) {
                        if (awaitWhilePaused(isPaused, isCancelled, onPauseStateChanged)) {
                            return@withContext false to "Cancelled"
                        }
                        val toRead = minOf(CHUNK_SIZE_BYTES.toLong(), localSize - offset).toInt()
                        var filled = 0
                        while (filled < toRead) {
                            val n = inp.read(buffer, filled, toRead - filled)
                            if (n <= 0) break
                            filled += n
                        }
                        if (filled <= 0) break
                        val endByte = offset + filled - 1
                        var chunkSucceeded = false
                        var lastChunkErr = "Chunk upload failed"
                        var chunkAttempt = 1
                        while (chunkAttempt <= 3 && !chunkSucceeded) {
                            if (awaitWhilePaused(isPaused, isCancelled, onPauseStateChanged)) {
                                return@withContext false to "Cancelled"
                            }
                            var pausedDuringWrite = false
                            val (cCode, cResp) = runCatching {
                                val cConn = (URL(uploadUrl).openConnection() as HttpURLConnection).apply {
                                    requestMethod = "PUT"; doOutput = true; connectTimeout = 15_000; readTimeout = 60_000
                                    setRequestProperty("Content-Length", filled.toString())
                                    setRequestProperty("Content-Range", "bytes $offset-$endByte/$localSize")
                                    setRequestProperty("Content-Type", "application/octet-stream")
                                }
                                cConn.outputStream.use { out ->
                                    var w = 0
                                    while (w < filled) {
                                        if (isCancelled()) {
                                            cConn.disconnect()
                                            return@runCatching -2 to "Cancelled"
                                        }
                                        if (isPaused()) {
                                            pausedDuringWrite = true
                                            cConn.disconnect()
                                            return@runCatching -3 to "Paused"
                                        }
                                        val step = minOf(32 * 1024, filled - w)
                                        out.write(buffer, w, step)
                                        w += step
                                        val pct = (((offset + w) * 100L) / localSize).toInt().coerceIn(0, 99)
                                        onProgress(pct)
                                    }
                                }
                                val code = cConn.responseCode
                                val resp = (if (code in 200..299) cConn.inputStream else cConn.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
                                cConn.disconnect()
                                code to resp
                            }.getOrElse { ex ->
                                if (pausedDuringWrite) -3 to "Paused"
                                else if (isCancelled()) -2 to "Cancelled"
                                else -1 to diagnoseNetworkError(context, "OneDrive", ex)
                            }
                            when {
                                cCode == -2 || isCancelled() -> return@withContext false to "Cancelled"
                                cCode == -3 || pausedDuringWrite -> {
                                    if (awaitWhilePaused(isPaused, isCancelled, onPauseStateChanged)) {
                                        return@withContext false to "Cancelled"
                                    }
                                    continue
                                }
                                cCode in 200..299 -> {
                                    chunkSucceeded = true
                                    offset += filled
                                    if (offset >= localSize) finalChunkBody = cResp
                                    onProgress(((offset * 100L) / localSize).toInt().coerceIn(0, 99))
                                }
                                cCode == -1 || cCode == 429 || cCode in 500..599 -> {
                                    lastChunkErr = if (cCode > 0) "Chunk upload failed (HTTP $cCode): ${cResp.take(100)}" else cResp
                                    if (chunkAttempt >= 3) return@withContext false to lastChunkErr
                                    var slept = 0L
                                    while (slept < 1500L * chunkAttempt) {
                                        if (awaitWhilePaused(isPaused, isCancelled, onPauseStateChanged)) {
                                            return@withContext false to "Cancelled"
                                        }
                                        Thread.sleep(200L)
                                        slept += 200L
                                    }
                                    chunkAttempt++
                                }
                                else -> return@withContext false to "Chunk upload failed (HTTP $cCode): ${cResp.take(100)}"
                            }
                        }
                    }
                } ?: return@withContext false to "Could not open local audio file."

                // Immediately persist the user's EXACT local metadata & custom cover as LOCKED so OneDrive never changes it!
                val newItemId = runCatching { JSONObject(finalChunkBody).optString("id") }.getOrNull()?.takeIf { it.isNotBlank() }
                if (newItemId != null) {
                    val p = prefs(context)
                    val arr = runCatching { JSONArray(p.getString(KEY_TRACKS_JSON, "[]").orEmpty()) }.getOrElse { JSONArray() }
                    val stableNegId = -(((acc.accountId + "|" + newItemId).hashCode().toLong() and 0x3FFFFFFFL) + 2_000_000_000L)
                    val copiedArtPath = copyLocalArtUriToOdDir(context, song.albumArtUri, "${acc.accountId}_${newItemId}_locked")
                    arr.put(JSONObject().apply {
                        put("id", stableNegId)
                        put("accountId", acc.accountId)
                        put("itemId", newItemId)
                        put("title", song.title)
                        put("artist", song.artist)
                        put("albumArtist", song.albumArtist.ifBlank { song.artist })
                        put("album", song.album)
                        put("fileName", safeName)
                        put("mime", song.mimeType.ifBlank { guessMime(safeName) })
                        put("size", localSize)
                        put("durationMs", song.durationMs)
                        put("bitrateKbps", song.bitrateKbps)
                        put("genre", song.genre)
                        put("year", song.year)
                        put("trackNumber", song.trackNumber)
                        put("addedSec", System.currentTimeMillis() / 1000L)
                        put("folderPath", "OneDrive/${acc.label}/${acc.folderPath}/")
                        put("metadataLocked", true)
                        if (!copiedArtPath.isNullOrBlank()) put("artPath", copiedArtPath)
                    })
                    p.edit().putString(KEY_TRACKS_JSON, arr.toString()).apply()
                }
                onProgress(100)
                true to "Uploaded \"${song.title}\" to ${acc.label} (tags & cover embedded)!"
            }.getOrElse { ex -> false to diagnoseNetworkError(context, "OneDrive", ex) }
        } finally {
            runCatching { taggedFile?.delete() }
        }
    }

    private fun copyLocalArtUriToOdDir(context: Context, uri: Uri, seed: String): String? = runCatching {
        if (uri == Uri.EMPTY) return@runCatching null
        val key = seed.replace(Regex("""[^a-zA-Z0-9_-]"""), "_").take(64)
        val dest = File(thumbDir(context), "${key}.jpg")
        context.contentResolver.openInputStream(uri)?.use { inp ->
            dest.outputStream().use { out -> inp.copyTo(out) }
        }
        if (dest.exists() && dest.length() > 1024L) dest.absolutePath else null
    }.getOrNull()

    /**
     * Mirrors any user metadata / cover image edit onto matching OneDrive tracks and LOCKS them
     * so streaming & re-syncing never overwrite the user's edited title, artist, album, or image!
     */
    fun applyLockedMetadataForSong(context: Context, song: Song?, override: StoredSongOverride): Boolean {
        val p = prefs(context)
        val raw = p.getString(KEY_TRACKS_JSON, "[]").orEmpty()
        var changed = false
        val targetNormTitle = norm(override.customTitle ?: song?.title.orEmpty())
        val origNormTitle = norm(song?.title.orEmpty())
        val targetNormFile = norm(song?.displayName?.substringBeforeLast('.').orEmpty())
        runCatching {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val idMatch = o.optLong("id", 0L) == override.songId
                val et = norm(o.optString("title"))
                val ef = norm(o.optString("fileName").substringBeforeLast('.'))
                val match = idMatch ||
                    (targetNormFile.isNotBlank() && ef == targetNormFile) ||
                    (origNormTitle.isNotBlank() && et == origNormTitle) ||
                    (targetNormTitle.isNotBlank() && et == targetNormTitle)
                if (!match) continue
                override.customTitle?.let { o.put("title", it) }
                override.customArtist?.let { o.put("artist", it) }
                (override.customAlbumArtist ?: override.customComposer ?: override.customArtist)?.let { o.put("albumArtist", it) }
                override.customAlbum?.let { o.put("album", SmartMetadataScanner.cleanMovieName(it).ifBlank { it }) }
                override.customGenre?.let { o.put("genre", it) }
                override.customYear?.let { if (it > 0) o.put("year", it) }
                override.customArtworkPath?.let { path ->
                    val src = File(path)
                    if (src.exists() && src.length() > 1024L) {
                        val dest = File(thumbDir(context), "${o.optString("accountId", "acc_1")}_${o.optString("itemId").replace(Regex("""[^a-zA-Z0-9_-]"""), "_").take(40)}_locked.jpg")
                        runCatching { src.copyTo(dest, overwrite = true); o.put("artPath", dest.absolutePath) }
                    }
                }
                o.put("metadataLocked", true)
                changed = true
            }
            if (changed) p.edit().putString(KEY_TRACKS_JSON, arr.toString()).apply()
        }
        return changed
    }

    /**
     * Actually deletes a song file from Microsoft OneDrive via Graph API DELETE
     * (moves to OneDrive Recycle Bin) and removes it from the app's local cache.
     */
    suspend fun deleteItemFromOneDrive(context: Context, song: Song): Pair<Boolean, String> =
        withContext(Dispatchers.IO) {
            val itemId = song.oneDriveItemId
                ?: return@withContext false to "Not a OneDrive stream track."
            val acc = getAccount(context, song.oneDriveAccountId)
                ?: return@withContext false to "OneDrive account not found."
            if (!acc.isSignedIn) {
                return@withContext false to "Sign in to ${acc.label} first."
            }
            val token = ensureValidAccessToken(context, acc.accountId)
                ?: return@withContext false to "${acc.label} session expired — sign in again in Settings → OneDrive."
            val safeId = URLEncoder.encode(itemId, "UTF-8").replace("+", "%20")
            val (code, body) = runCatching {
                val conn = (URL("https://graph.microsoft.com/v1.0/me/drive/items/$safeId").openConnection() as HttpURLConnection).apply {
                    requestMethod = "DELETE"
                    connectTimeout = 12_000
                    readTimeout = 20_000
                    setRequestProperty("Authorization", "Bearer $token")
                }
                val c = conn.responseCode
                val b = (if (c in 200..299) conn.inputStream else conn.errorStream)
                    ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                conn.disconnect()
                c to b
            }.getOrElse { ex ->
                return@withContext false to diagnoseNetworkError(context, "graph.microsoft.com", ex)
            }
            when {
                code in 200..299 || code == 404 -> {
                    removeCachedSong(context, song.id)
                    synchronized(freshUrlCache) { freshUrlCache.remove("${acc.accountId}|$itemId") }
                    val newCount = loadCachedSongs(context).count { it.oneDriveAccountId == acc.accountId }
                    updateAccountInternal(context, acc.accountId) { it.copy(lastSyncCount = newCount) }
                    val msg = if (code == 404) {
                        "\"${song.title}\" was already deleted in ${acc.label} — removed from app."
                    } else {
                        "Deleted \"${song.title}\" from ${acc.label}!"
                    }
                    true to msg
                }
                code == 403 -> false to "Add Files.ReadWrite in Microsoft Entra → API permissions, then sign in again."
                code == 401 -> false to "${acc.label} session expired — sign in again in Settings → OneDrive."
                else -> {
                    val err = runCatching { JSONObject(body).optJSONObject("error")?.optString("message") }.getOrNull()
                    false to "OneDrive delete failed (HTTP $code): ${err ?: body.take(120)}"
                }
            }
        }

    suspend fun downloadTrackToDevice(context: Context, song: Song): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val itemId = song.oneDriveItemId ?: return@withContext false to "Not a OneDrive stream track"
        val (dlUrl, err) = resolveFreshDownloadUrlWithError(context, itemId, song.oneDriveAccountId, forceRefresh = true)
        if (dlUrl == null) return@withContext false to (err ?: "Could not get OneDrive download link")
        val safeName = (song.oneDriveFileName ?: song.displayName.ifBlank { "${song.title}.flac" }).replace(Regex("""[\\/:*?"<>|]"""), "_")
        val mime = song.oneDriveMime ?: song.mimeType.ifBlank { guessMime(safeName) }
        runCatching {
            val conn = (URL(dlUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000; readTimeout = 60_000; instanceFollowRedirects = true
            }
            if (conn.responseCode !in 200..299) {
                val c = conn.responseCode; conn.disconnect()
                return@withContext false to "Download HTTP $c"
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val cv = ContentValues().apply {
                    put(MediaStore.Audio.Media.DISPLAY_NAME, safeName)
                    put(MediaStore.Audio.Media.TITLE, song.title)
                    put(MediaStore.Audio.Media.ARTIST, song.artist)
                    put(MediaStore.Audio.Media.ALBUM, song.album)
                    put(MediaStore.Audio.Media.MIME_TYPE, mime)
                    put(MediaStore.Audio.Media.IS_MUSIC, 1)
                    put(MediaStore.Audio.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MUSIC}/OneDrive Downloads/")
                }
                val col = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                val uri = context.contentResolver.insert(col, cv)
                if (uri != null) {
                    context.contentResolver.openOutputStream(uri)?.use { out -> conn.inputStream.use { it.copyTo(out) } }
                    conn.disconnect()
                    return@withContext true to "Downloaded \"${song.title}\" to Music/OneDrive Downloads/"
                }
            } else {
                @Suppress("DEPRECATION")
                val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), "OneDrive Downloads").apply { mkdirs() }
                conn.inputStream.use { inp -> File(dir, safeName).outputStream().use { out -> inp.copyTo(out) } }
                conn.disconnect()
                return@withContext true to "Downloaded \"${song.title}\" to Music/OneDrive Downloads/"
            }
            conn.disconnect()
            false to "Could not save audio file"
        }.getOrElse { ex -> false to (ex.message ?: "Download failed") }
    }

    private fun isLowResArtFile(path: String): Boolean {
        if (path.isBlank()) return true
        val f = File(path)
        if (!f.exists() || f.length() < 1024L) return true
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, opts)
        return opts.outWidth < 400 || opts.outHeight < 400
    }

    private fun isPlaceholder(value: String): Boolean {
        val l = value.trim().lowercase()
        return l.isBlank() || l in setOf(
            "mymusiccloud", "telegram channel", "telegram bot dm", "telegram cloud",
            "onedrive", "onedrive cloud", "songs", "music", "cloud", "unknown album", "unknown artist"
        ) || l.startsWith("best of ") || l.contains("greatest hits") || l.contains("various artists")
    }

    suspend fun fetchAndSaveMissingArtwork(context: Context): Boolean = withContext(Dispatchers.IO) {
        val p = prefs(context)
        val raw = p.getString(KEY_TRACKS_JSON, "[]").orEmpty()
        var changed = false
        runCatching {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                // NEVER overwrite metadata or cover image that the user edited or uploaded!
                if (o.optBoolean("metadataLocked", false)) continue
                val existingPath = o.optString("artPath")
                val needArt = isLowResArtFile(existingPath)
                val needAlbum = isPlaceholder(o.optString("album"))
                val needArtist = isPlaceholder(o.optString("artist"))
                val needGenre = isPlaceholder(o.optString("genre"))
                val needYear = o.optInt("year", 0) <= 0
                if (!needArt && !needAlbum && !needArtist && !needGenre && !needYear) continue

                val fileName = o.optString("fileName")
                val (_, fnArtist, fnMovie) = parseTrackInfoFromFilename(fileName)
                val title = SmartMetadataScanner.cleanSongTitleOnly(o.optString("title")).ifBlank { o.optString("title").trim() }
                val artistHint = o.optString("artist").takeIf { !isPlaceholder(it) }.orEmpty().ifBlank { fnArtist }
                val durMs = o.optLong("durationMs", 0L)
                val itemId = o.optString("itemId").ifBlank { o.optString("id") }
                val accId = o.optString("accountId").ifBlank { "acc_1" }
                if (title.isBlank()) continue

                val meta = findBestItunesMetadata(title, artistHint, fnMovie, durMs)
                if (meta != null) {
                    if (needAlbum && meta.album.isNotBlank()) { o.put("album", meta.album); changed = true }
                    if (needArtist && meta.artist.isNotBlank()) { o.put("artist", meta.artist); changed = true }
                    if (isPlaceholder(o.optString("albumArtist")) && meta.albumArtist.isNotBlank()) { o.put("albumArtist", meta.albumArtist); changed = true }
                    if (needGenre && meta.genre.isNotBlank()) { o.put("genre", meta.genre); changed = true }
                    if (needYear && meta.year > 0) { o.put("year", meta.year); changed = true }
                    if (needArt && meta.hdArtUrl.isNotBlank()) {
                        val saved = downloadThumbLocally(context, meta.hdArtUrl, "${accId}_${itemId}_hd1200")
                        if (saved != null && !isLowResArtFile(saved)) {
                            o.put("artPath", saved); changed = true
                        }
                    }
                }
            }
            if (changed) p.edit().putString(KEY_TRACKS_JSON, arr.toString()).apply()
        }
        changed
    }

    private data class OdItunesMeta(
        val album: String,
        val artist: String,
        val albumArtist: String,
        val genre: String,
        val year: Int,
        val hdArtUrl: String
    )

    private fun norm(s: String): String = s.lowercase().replace(Regex("""[^a-z0-9]"""), "")

    /**
     * SCORED iTunes metadata matcher (never blindly picks results[0]!):
     * - Scores exact title match, artist/composer token match, movie hint match, and duration (±5s)
     * - Heavily penalizes karaoke / cover / remix / tribute / instrumental / compilation albums!
     */
    private fun findBestItunesMetadata(title: String, artistHint: String, movieHint: String, durMs: Long): OdItunesMeta? {
        val queries = listOfNotNull(
            listOf(title, movieHint, artistHint).filter { it.isNotBlank() }.joinToString(" ").takeIf { it.isNotBlank() },
            "$title $artistHint".trim().takeIf { artistHint.isNotBlank() },
            title
        ).distinct()
        val normTitle = norm(title)
        val normMovie = norm(movieHint)
        val artistTokens = artistHint.lowercase().split(Regex("""[,&\s]+""")).filter { it.length >= 4 }
        val badWords = listOf("karaoke", "tribute", "cover", "instrumental", "ringtone", "8-bit", "slowed", "reverb", "lofi", "lo-fi", "best of", "greatest hits", "super hits", "non stop")

        var bestScore = -1000
        var bestMeta: OdItunesMeta? = null

        for (q in queries) {
            runCatching {
                val url = "https://itunes.apple.com/search?term=${URLEncoder.encode(q, "UTF-8")}&entity=song&limit=10&country=IN"
                val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 5000; readTimeout = 7000
                    setRequestProperty("User-Agent", "AppleMusicOffline/1.1")
                }
                if (conn.responseCode !in 200..299) { conn.disconnect(); return@runCatching }
                val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                conn.disconnect()
                val results = JSONObject(body).optJSONArray("results") ?: return@runCatching
                for (i in 0 until results.length()) {
                    val hit = results.optJSONObject(i) ?: continue
                    val rawTrack = hit.optString("trackName").trim()
                    val cleanTrack = SmartMetadataScanner.cleanSongTitleOnly(rawTrack).ifBlank { rawTrack }
                    val rawAlb = hit.optString("collectionName").trim()
                    val cleanAlb = SmartMetadataScanner.cleanMovieName(rawAlb).ifBlank { rawAlb }
                    val art = hit.optString("artistName").trim()
                    val hitDur = hit.optLong("trackTimeMillis", 0L)
                    val combinedLower = "$rawTrack $rawAlb $art".lowercase()

                    var score = 0
                    val nt = norm(cleanTrack)
                    score += when {
                        nt == normTitle -> 100
                        nt.startsWith(normTitle) || normTitle.startsWith(nt) -> 60
                        nt.contains(normTitle) -> 35
                        else -> -50
                    }
                    if (artistTokens.isNotEmpty()) {
                        val matched = artistTokens.count { art.lowercase().contains(it) }
                        if (matched > 0) score += matched * 35
                    }
                    if (normMovie.isNotBlank() && norm(cleanAlb).contains(normMovie)) score += 60
                    if (durMs > 0L && hitDur > 0L && kotlin.math.abs(durMs - hitDur) <= 6_000L) score += 35
                    for (bw in badWords) {
                        if (combinedLower.contains(bw) && !title.lowercase().contains(bw)) score -= 80
                    }
                    if (score > bestScore) {
                        bestScore = score
                        val art100 = hit.optString("artworkUrl100").trim()
                        bestMeta = OdItunesMeta(
                            album = cleanAlb,
                            artist = art,
                            albumArtist = art.split(",", "&", "feat.", ignoreCase = true).firstOrNull()?.trim().orEmpty().ifBlank { art },
                            genre = hit.optString("primaryGenreName").trim(),
                            year = hit.optString("releaseDate").take(4).toIntOrNull() ?: 0,
                            hdArtUrl = if (art100.isNotBlank()) art100.replace("100x100bb", "1200x1200bb") else ""
                        )
                    }
                }
            }
            if (bestScore >= 120) break
        }
        return if (bestScore >= 30) bestMeta else null
    }

    private fun downloadThumbLocally(context: Context, url: String, seed: String): String? = runCatching {
        val key = seed.replace(Regex("""[^a-zA-Z0-9_-]"""), "_").take(64)
        val dest = File(thumbDir(context), "$key.jpg")
        if (dest.exists() && !isLowResArtFile(dest.absolutePath)) return@runCatching dest.absolutePath
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 5000; readTimeout = 10_000; instanceFollowRedirects = true
        }
        if (conn.responseCode !in 200..299) { conn.disconnect(); return@runCatching null }
        conn.inputStream.use { inp -> dest.outputStream().use { out -> inp.copyTo(out) } }
        conn.disconnect()
        if (dest.exists() && dest.length() > 1024L) dest.absolutePath else null
    }.getOrNull()

    private fun isAudioFile(name: String, mime: String): Boolean {
        if (mime.startsWith("audio/", ignoreCase = true)) return true
        val ext = name.substringAfterLast('.', "").lowercase()
        return ext in setOf("mp3", "m4a", "aac", "flac", "wav", "alac", "aiff", "ogg", "opus", "wma", "mp4")
    }

    private fun guessMime(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
        "flac" -> "audio/flac"
        "wav" -> "audio/wav"
        "m4a", "mp4", "alac" -> "audio/mp4"
        "aac" -> "audio/aac"
        "ogg", "opus" -> "audio/ogg"
        "aiff" -> "audio/aiff"
        "wma" -> "audio/x-ms-wma"
        else -> "audio/mpeg"
    }

    private fun parseTrackInfoFromFilename(fileName: String): Triple<String, String, String> {
        val base = fileName.substringBeforeLast('.').replace('_', ' ').trim()
        val movieMatch = Regex("""\(From\s+["']?([^"')]+)["']?\)""", RegexOption.IGNORE_CASE).find(base)
        val movieHint = movieMatch?.groupValues?.getOrNull(1)?.trim().orEmpty()
        val cleaned = if (movieMatch != null) base.replace(movieMatch.value, "").trim() else base
        val parts = cleaned.split(" - ").map { it.trim() }.filter { it.isNotBlank() }
        return when {
            parts.size >= 3 && parts[0].all { it.isDigit() } -> Triple(parts[2], parts[1], movieHint)
            parts.size >= 2 -> Triple(parts[1], parts[0], movieHint)
            else -> Triple(cleaned, "", movieHint)
        }
    }

    private fun postForm(url: String, formBody: String): Pair<Int, String> {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"; doOutput = true; connectTimeout = 15_000; readTimeout = 25_000
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Connection", "close")
        }
        conn.outputStream.use { it.write(formBody.toByteArray(Charsets.UTF_8)) }
        val code = conn.responseCode
        val body = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
        conn.disconnect()
        return code to body
    }

    private fun getJson(url: String, bearerToken: String): Pair<Int, String> {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"; connectTimeout = 15_000; readTimeout = 25_000
            setRequestProperty("Authorization", "Bearer $bearerToken")
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Connection", "close")
        }
        val code = conn.responseCode
        val body = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
        conn.disconnect()
        return code to body
    }
}
