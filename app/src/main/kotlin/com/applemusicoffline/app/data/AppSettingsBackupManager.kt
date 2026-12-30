package com.applemusicoffline.app.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

enum class BackupAccessLevel { READ_ONLY, READ_WRITE, OWNER }

data class SettingsBackupOptions(
    val includeMetadataScanner: Boolean = true,
    val includeRealAudioMode: Boolean = true,
    val includeDownloadBots: Boolean = true,
    val includeTelegramChannel: Boolean = true,
    val includeOneDrive: Boolean = true,
    val includeFirebase: Boolean = true,
    val allowCloudWrite: Boolean = false, // Safe default: READ_ONLY when sharing!
    val accessLevel: BackupAccessLevel = if (allowCloudWrite) BackupAccessLevel.READ_WRITE else BackupAccessLevel.READ_ONLY
) {
    val effectiveLevel: BackupAccessLevel
        get() = when {
            accessLevel == BackupAccessLevel.OWNER -> BackupAccessLevel.OWNER
            accessLevel == BackupAccessLevel.READ_WRITE || allowCloudWrite -> BackupAccessLevel.READ_WRITE
            else -> BackupAccessLevel.READ_ONLY
        }
    val hasAnySelected: Boolean
        get() = includeMetadataScanner || includeRealAudioMode || includeDownloadBots ||
            includeTelegramChannel || includeOneDrive || includeFirebase
}

data class BackupRestoreResult(
    val ok: Boolean,
    val message: String,
    val oneDriveCount: Int = 0,
    val hasTelegram: Boolean = false,
    val hasFirebase: Boolean = false,
    val hasGeminiKey: Boolean = false
)

/**
 * Selective Application Settings Backup & Restore (`AMOBACKUP1:...` / `music_settings_backup.amobackup`).
 *
 * Users can check ANY combination of sections before exporting (e.g. ONLY Download Bots to share
 * with a friend!), and importing a partial backup ONLY updates the included sections without
 * wiping the receiver's other settings!
 */
object AppSettingsBackupManager {

    private const val PREFIX = "AMOBACKUP1:"
    private const val SMART_PREFS = "smart_scan_prefs"
    private const val KEY_IMPORTED_MASKED_KEYS = "imported_masked_keys"
    private const val KEY_CLOUD_WRITE_ALLOWED = "cloud_write_allowed"

    /** True for creators (default) and importers granted Read & Write; false for Read-Only importers! */
    fun isCloudWriteAllowed(context: Context): Boolean =
        context.getSharedPreferences(SMART_PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_CLOUD_WRITE_ALLOWED, true)

    fun setCloudWriteAllowed(context: Context, allowed: Boolean) {
        context.getSharedPreferences(SMART_PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_CLOUD_WRITE_ALLOWED, allowed).commit()
    }

    fun loadImportedMaskedKeys(context: Context): Set<String> {
        val sp = context.getSharedPreferences(SMART_PREFS, Context.MODE_PRIVATE)
        val raw = sp.getStringSet(KEY_IMPORTED_MASKED_KEYS, emptySet())?.toSet().orEmpty()
        if (raw.isEmpty()) return emptySet()
        // Never treat blank/empty fields as locked imported secrets!
        val tg = runCatching { TelegramChannelStore.loadConfig(context) }.getOrNull()
        val fb = runCatching { FirebaseCatalogStore.loadConfig(context) }.getOrNull()
        val od = runCatching { OneDriveStore.loadAccounts(context) }.getOrNull().orEmpty()
        val gem = runCatching { SecureKeyVault.getSecret(context, sp, "gemini_api_key") }.getOrDefault("")
        val tmdb = runCatching { SecureKeyVault.getSecret(context, sp, "tmdb_api_key") }.getOrDefault("")
        val tdId = sp.getInt("tdlib_api_id", 0)
        val tdHash = sp.getString("tdlib_api_hash", "").orEmpty()
        val cleaned = raw.filterTo(mutableSetOf()) { k ->
            when (k) {
                "download_bots_imported" -> tg != null && (tg.downloadBots.isNotEmpty() || tg.downloadBotUsername.isNotBlank())
                "tg_stream_token" -> tg != null && tg.streamBotToken.isNotBlank()
                "tg_channel_id" -> tg != null && tg.streamChannelId.isNotBlank()
                "tg_bot_token" -> SecureKeyVault.getSecret(context, sp, "tg_bot_token").isNotBlank()
                "tg_chat_id" -> SecureKeyVault.getSecret(context, sp, "tg_chat_id").isNotBlank()
                "od_client_id" -> od.any { it.clientId.isNotBlank() }
                "od_tenant_id" -> od.any { it.tenantId.isNotBlank() }
                "firebase_url" -> fb != null && fb.databaseUrl.isNotBlank()
                "firebase_key" -> fb != null && fb.apiKeyOrToken.isNotBlank()
                "gemini_api_key" -> gem.isNotBlank()
                "tmdb_api_key" -> tmdb.isNotBlank()
                "tdlib_api_id" -> tdId > 0
                "tdlib_api_hash" -> tdHash.isNotBlank()
                else -> true
            }
        }
        if (cleaned.size != raw.size) {
            sp.edit().putStringSet(KEY_IMPORTED_MASKED_KEYS, cleaned).commit()
        }
        return cleaned
    }

    fun clearImportedMaskForKey(context: Context, key: String) {
        val sp = context.getSharedPreferences(SMART_PREFS, Context.MODE_PRIVATE)
        val cur = (sp.getStringSet(KEY_IMPORTED_MASKED_KEYS, emptySet()) ?: emptySet()).toMutableSet()
        if (cur.remove(key)) {
            sp.edit().putStringSet(KEY_IMPORTED_MASKED_KEYS, cur).commit()
        }
    }

    fun clearImportedMaskForKeys(context: Context, keys: Collection<String>) {
        if (keys.isEmpty()) return
        val sp = context.getSharedPreferences(SMART_PREFS, Context.MODE_PRIVATE)
        val cur = (sp.getStringSet(KEY_IMPORTED_MASKED_KEYS, emptySet()) ?: emptySet()).toMutableSet()
        if (cur.removeAll(keys.toSet())) {
            sp.edit().putStringSet(KEY_IMPORTED_MASKED_KEYS, cur).commit()
        }
    }

    private fun markImportedKeysMasked(context: Context, keys: Collection<String>) {
        if (keys.isEmpty()) return
        val sp = context.getSharedPreferences(SMART_PREFS, Context.MODE_PRIVATE)
        val cur = (sp.getStringSet(KEY_IMPORTED_MASKED_KEYS, emptySet()) ?: emptySet()).toMutableSet()
        cur.addAll(keys)
        sp.edit().putStringSet(KEY_IMPORTED_MASKED_KEYS, cur).commit()
    }
    private val MASK = byteArrayOf(
        0x73, 0x19, 0xA4.toByte(), 0x5D, 0xC8.toByte(), 0x2E, 0x8B.toByte(), 0x41,
        0x66, 0xF0.toByte(), 0x3A, 0x97.toByte(), 0x14, 0xD2.toByte(), 0x58, 0x0F
    )

    fun exportAllSettingsEncoded(
        context: Context,
        options: SettingsBackupOptions = SettingsBackupOptions()
    ): String {
        val tg = TelegramChannelStore.loadConfig(context)
        val odAccounts = OneDriveStore.loadAccounts(context)
        val fb = FirebaseCatalogStore.loadConfig(context)
        val sp = context.getSharedPreferences(SMART_PREFS, Context.MODE_PRIVATE)

        val root = JSONObject().apply {
            val level = options.effectiveLevel
            val isOwnerExport = level == BackupAccessLevel.OWNER
            val permLabel = level.name
            put("v", 5)
            put("exportedAt", System.currentTimeMillis())
            put("cloudPermission", permLabel)
            put("isOwnerBackup", isOwnerExport)
            // Only create a one-time Firebase /invites token for non-Owner secret shares!
            // OWNER backups stay reusable so you can reinstall or move ownership to another phone.
            val hasSensitiveSecrets = options.includeTelegramChannel ||
                options.includeOneDrive ||
                options.includeFirebase ||
                options.includeMetadataScanner ||
                options.includeRealAudioMode
            val invite = if (!isOwnerExport && hasSensitiveSecrets) {
                FirebaseCatalogStore.createOneTimeInviteSync(context, permLabel)
            } else null
            if (invite != null) {
                put("inviteId", invite.first)
                put("inviteDbUrl", invite.second)
            }
            val lockedKeys = loadImportedMaskedKeys(context)

            if (options.includeDownloadBots && "download_bots_imported" !in lockedKeys) {
                put("downloadBots", JSONObject().apply {
                    put("downloadBotUsername", tg.downloadBotUsername)
                    put("downloadBots", JSONArray().apply { tg.downloadBots.forEach { put(it) } })
                })
            }

            if (options.includeTelegramChannel && "tg_stream_token" !in lockedKeys && "tg_channel_id" !in lockedKeys) {
                put("telegramChannel", JSONObject().apply {
                    put("profileName", tg.profileName)
                    put("streamBotUsername", tg.streamBotUsername)
                    put("streamBotToken", tg.streamBotToken)
                    put("streamChannelId", tg.streamChannelId)
                    put("includeDmUploads", tg.includeDmUploads)
                    put("tg_bot_username", sp.getString("tg_bot_username", "").orEmpty())
                    put("tg_bot_token", sp.getString("tg_bot_token", "").orEmpty())
                    put("tg_chat_id", sp.getString("tg_chat_id", "").orEmpty())
                })
            }

            if (options.includeOneDrive && "od_client_id" !in lockedKeys && "od_tenant_id" !in lockedKeys) {
                put("oneDriveAccounts", JSONArray().apply {
                    for (acc in odAccounts) {
                        put(JSONObject().apply {
                            put("accountId", acc.accountId)
                            put("label", acc.label)
                            put("clientId", acc.clientId)
                            put("tenantId", acc.tenantId)
                            put("folderPath", acc.folderPath)
                            put("accessToken", acc.accessToken)
                            put("refreshToken", acc.refreshToken)
                            put("expiresAtMs", acc.expiresAtMs)
                            put("userEmail", acc.userEmail)
                            put("userDisplayName", acc.userDisplayName)
                            put("lastSyncCount", acc.lastSyncCount)
                        })
                    }
                })
            }

            if (options.includeFirebase && "firebase_url" !in lockedKeys && "firebase_key" !in lockedKeys) {
                put("firebase", JSONObject().apply {
                    put("databaseUrl", fb.cleanBaseUrl)
                    put("apiKeyOrToken", fb.apiKeyOrToken)
                    put("mode", fb.mode.name)
                    put("isImportedMasked", !isOwnerExport)
                })
            }

            if (options.includeMetadataScanner && "gemini_api_key" !in lockedKeys && "tmdb_api_key" !in lockedKeys) {
                put("metadataScanner", JSONObject().apply {
                    put("gemini_api_key", SecureKeyVault.getSecret(context, sp, "gemini_api_key"))
                    put("tmdb_api_key", SecureKeyVault.getSecret(context, sp, "tmdb_api_key"))
                    put("selected_gemini_model", sp.getString("selected_gemini_model", SmartMetadataScanner.MODEL_AUTO).orEmpty())
                    put("acr_host", sp.getString("acr_host", "").orEmpty())
                    put("acr_access_key", sp.getString("acr_access_key", "").orEmpty())
                    put("acr_access_secret", sp.getString("acr_access_secret", "").orEmpty())
                })
            }

            if (options.includeRealAudioMode && "tdlib_api_id" !in lockedKeys && "tdlib_api_hash" !in lockedKeys) {
                put("realAudioMode", JSONObject().apply {
                    put("tg_real_audio_mode", sp.getBoolean("tg_real_audio_mode", false))
                    put("tg_real_audio_quality_mode", sp.getString("tg_real_audio_quality_mode", RealAudioQualityMode.HI_RES.name).orEmpty())
                    put("tdlib_api_id", sp.getInt("tdlib_api_id", 0))
                    put("tdlib_api_hash", sp.getString("tdlib_api_hash", "").orEmpty())
                })
            }
        }

        val rawBytes = root.toString().toByteArray(Charsets.UTF_8)
        val masked = ByteArray(rawBytes.size) { i ->
            (rawBytes[i].toInt() xor MASK[i % MASK.size].toInt()).toByte()
        }
        val b64 = android.util.Base64.encodeToString(
            masked,
            android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP or android.util.Base64.NO_PADDING
        )
        return "$PREFIX$b64"
    }

    fun createBackupFile(context: Context, encoded: String): File {
        val dir = File(context.cacheDir, "backup_packs").apply { mkdirs() }
        val file = File(dir, "music_settings_backup.amo")
        file.writeText(encoded, Charsets.UTF_8)
        // Also save a copy into public Downloads/ so the user has the .amo file locally too!
        runCatching {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                val cv = android.content.ContentValues().apply {
                    put(android.provider.MediaStore.Downloads.DISPLAY_NAME, "music_settings_backup_${System.currentTimeMillis() / 1000L}.amo")
                    put(android.provider.MediaStore.Downloads.MIME_TYPE, "application/octet-stream")
                    put(android.provider.MediaStore.Downloads.IS_PENDING, 1)
                }
                val col = android.provider.MediaStore.Downloads.getContentUri(android.provider.MediaStore.VOLUME_EXTERNAL_PRIMARY)
                val uri = context.contentResolver.insert(col, cv)
                if (uri != null) {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(encoded.toByteArray(Charsets.UTF_8))
                    }
                    cv.clear()
                    cv.put(android.provider.MediaStore.Downloads.IS_PENDING, 0)
                    context.contentResolver.update(uri, cv, null, null)
                }
            }
        }
        return file
    }

    fun restoreAllSettingsFromText(context: Context, rawInput: String): BackupRestoreResult {
        val trimmed = rawInput.trim()
        if (!trimmed.startsWith(PREFIX)) {
            return BackupRestoreResult(
                ok = false,
                message = "Invalid backup file/code — expected AMOBACKUP1:..."
            )
        }
        val payload = trimmed.removePrefix(PREFIX).replace(Regex("""\s+"""), "")
        if (payload.isBlank()) {
            return BackupRestoreResult(ok = false, message = "Backup file is empty.")
        }

        return runCatching {
            val masked = android.util.Base64.decode(
                payload,
                android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP or android.util.Base64.NO_PADDING
            )
            val raw = ByteArray(masked.size) { i ->
                (masked[i].toInt() xor MASK[i % MASK.size].toInt()).toByte()
            }
            val root = JSONObject(String(raw, Charsets.UTF_8))

            val perm = root.optString("cloudPermission", "READ_ONLY").uppercase()
            val isOwnerBackup = perm == "OWNER" || root.optBoolean("isOwnerBackup", false)
            val grantWrite = isOwnerBackup || perm == "READ_WRITE"

            // ONE-TIME INVITE CHECK: Skip for OWNER backups so you can reinstall/restore freely!
            // For shared friend files, verify `/invites/<id>` exists & consume it so re-sharing fails!
            val inviteId = root.optString("inviteId").trim()
            val inviteDbUrl = root.optString("inviteDbUrl").trim()
            if (!isOwnerBackup && inviteId.isNotBlank() && inviteDbUrl.isNotBlank()) {
                val inviteAuth = root.optJSONObject("firebase")?.optString("apiKeyOrToken").orEmpty()
                val (valid, errMsg) = FirebaseCatalogStore.verifyAndConsumeOneTimeInviteSync(
                    inviteDbUrl = inviteDbUrl,
                    inviteId = inviteId,
                    authToken = inviteAuth
                )
                if (!valid) {
                    return@runCatching BackupRestoreResult(ok = false, message = errMsg)
                }
            }

            val spEditor = context.getSharedPreferences(SMART_PREFS, Context.MODE_PRIVATE).edit()
            var spChanged = false
            val restoredLabels = mutableListOf<String>()

            // Apply Read-Only vs Read & Write vs Owner permission embedded by the exporter!
            spEditor.putBoolean(KEY_CLOUD_WRITE_ALLOWED, grantWrite)
            if (isOwnerBackup) {
                // Full owner restore: clear ALL imported key locks so every eye button, edit & export works!
                spEditor.putStringSet(KEY_IMPORTED_MASKED_KEYS, emptySet())
            }
            spChanged = true

            // Current Telegram config (merge selectively so partial imports never wipe other fields!)
            val newlyMasked = mutableSetOf<String>()
            var curTg = TelegramChannelStore.loadConfig(context)
            var tgChanged = false
            var hasTg = false

            // v2: Download Bots only
            root.optJSONObject("downloadBots")?.let { dbObj ->
                val incomingBots = buildList {
                    val arr = dbObj.optJSONArray("downloadBots")
                    if (arr != null) {
                        for (i in 0 until arr.length()) {
                            arr.optString(i).trim().removePrefix("@").takeIf { it.isNotBlank() }?.let { add(it) }
                        }
                    }
                }.distinct()
                val activeDl = dbObj.optString("downloadBotUsername").trim().removePrefix("@")
                // Merge incoming bots cleanly with any existing bots on the receiver's phone!
                val mergedBots = (incomingBots + listOfNotNull(activeDl.takeIf { it.isNotBlank() }) + curTg.downloadBots)
                    .map { it.trim().removePrefix("@") }
                    .filter { it.isNotBlank() }
                    .distinctBy { it.lowercase() }
                curTg = curTg.copy(
                    downloadBotUsername = activeDl.ifBlank { mergedBots.firstOrNull() ?: curTg.downloadBotUsername },
                    downloadBots = mergedBots.ifEmpty { curTg.downloadBots }
                )
                tgChanged = true
                hasTg = true
                if (incomingBots.isNotEmpty() || activeDl.isNotBlank()) {
                    newlyMasked.add("download_bots_imported")
                }
                restoredLabels.add("${incomingBots.size.coerceAtLeast(if (activeDl.isNotBlank()) 1 else 0)} Download Bots")
            }

            // v2: Telegram Channel Details
            root.optJSONObject("telegramChannel")?.let { tcObj ->
                val newTok = tcObj.optString("streamBotToken", curTg.streamBotToken)
                val newCh = tcObj.optString("streamChannelId", curTg.streamChannelId)
                curTg = curTg.copy(
                    profileName = tcObj.optString("profileName", curTg.profileName).ifBlank { curTg.profileName },
                    streamBotUsername = tcObj.optString("streamBotUsername", curTg.streamBotUsername),
                    streamBotToken = newTok,
                    streamChannelId = newCh,
                    includeDmUploads = tcObj.optBoolean("includeDmUploads", curTg.includeDmUploads)
                )
                tgChanged = true
                hasTg = true
                val botTok = tcObj.optString("tg_bot_token")
                val botChat = tcObj.optString("tg_chat_id")
                spEditor
                    .putString("tg_bot_username", tcObj.optString("tg_bot_username"))
                    .putString("tg_bot_token", botTok)
                    .putString("tg_chat_id", botChat)
                spChanged = true
                if (newTok.isNotBlank()) newlyMasked.add("tg_stream_token")
                if (newCh.isNotBlank()) newlyMasked.add("tg_channel_id")
                if (botTok.isNotBlank()) newlyMasked.add("tg_bot_token")
                if (botChat.isNotBlank()) newlyMasked.add("tg_chat_id")
                restoredLabels.add("Telegram Channel")
            }

            // v1 legacy combined Telegram block (backwards compatibility!)
            root.optJSONObject("telegram")?.let { tgObj ->
                val bots = buildList {
                    val arr = tgObj.optJSONArray("downloadBots")
                    if (arr != null) {
                        for (i in 0 until arr.length()) {
                            arr.optString(i).trim().removePrefix("@").takeIf { it.isNotBlank() }?.let { add(it) }
                        }
                    }
                }.distinct().toMutableList()
                val activeDlBot = tgObj.optString("downloadBotUsername", "").trim().removePrefix("@")
                if (activeDlBot.isNotBlank() && bots.none { it.equals(activeDlBot, ignoreCase = true) }) {
                    bots.add(0, activeDlBot)
                }
                curTg = TelegramChannelConfig(
                    profileName = tgObj.optString("profileName", "My Music").ifBlank { "My Music" },
                    downloadBotUsername = activeDlBot.ifBlank { bots.firstOrNull().orEmpty() },
                    downloadBots = bots,
                    streamBotUsername = tgObj.optString("streamBotUsername", ""),
                    streamBotToken = tgObj.optString("streamBotToken"),
                    streamChannelId = tgObj.optString("streamChannelId"),
                    includeDmUploads = tgObj.optBoolean("includeDmUploads", false)
                )
                tgChanged = true
                hasTg = true
                newlyMasked.addAll(listOf("download_bots_imported", "tg_stream_token", "tg_channel_id"))
                restoredLabels.add("Telegram (${curTg.downloadBots.size} bots)")
            }

            if (tgChanged) TelegramChannelStore.saveConfig(context, curTg)

            // OneDrive Accounts (only touched if present in backup!)
            var odCount = 0
            root.optJSONArray("oneDriveAccounts")?.let { odArr ->
                val restoredAccounts = buildList {
                    for (i in 0 until odArr.length()) {
                        val o = odArr.optJSONObject(i) ?: continue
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
                if (restoredAccounts.isNotEmpty()) {
                    OneDriveStore.saveAccounts(context, restoredAccounts)
                    odCount = restoredAccounts.size
                    if (restoredAccounts.any { it.clientId.isNotBlank() }) newlyMasked.add("od_client_id")
                    if (restoredAccounts.any { it.tenantId.isNotBlank() }) newlyMasked.add("od_tenant_id")
                    restoredLabels.add("$odCount OneDrive ${if (odCount == 1) "account" else "accounts"}")
                }
            }

            // Firebase (only touched if present in backup!)
            var hasFb = false
            root.optJSONObject("firebase")?.let { fbObj ->
                val modeStr = fbObj.optString("mode", FirebaseAccessMode.PUBLIC_READ.name)
                // Force PUBLIC_READ if exporter granted Read-Only permission!
                val mode = if (!grantWrite) FirebaseAccessMode.PUBLIC_READ
                else runCatching { FirebaseAccessMode.valueOf(modeStr) }
                    .getOrDefault(FirebaseAccessMode.PUBLIC_READ)
                val fbCfg = FirebaseCatalogConfig(
                    databaseUrl = fbObj.optString("databaseUrl"),
                    apiKeyOrToken = fbObj.optString("apiKeyOrToken"),
                    mode = mode,
                    lastSyncCount = FirebaseCatalogStore.loadConfig(context).lastSyncCount,
                    isImportedMasked = !isOwnerBackup
                )
                FirebaseCatalogStore.saveConfig(context, fbCfg)
                hasFb = fbCfg.isConfigured
                if (fbCfg.databaseUrl.isNotBlank()) newlyMasked.add("firebase_url")
                if (fbCfg.apiKeyOrToken.isNotBlank()) newlyMasked.add("firebase_key")
                restoredLabels.add("Firebase")
            }

            // v2: Metadata Scanner (only touched if present!)
            var hasGemini = false
            root.optJSONObject("metadataScanner")?.let { msObj ->
                val gKey = msObj.optString("gemini_api_key")
                val tKey = msObj.optString("tmdb_api_key")
                val model = msObj.optString("selected_gemini_model", SmartMetadataScanner.MODEL_AUTO)
                    .ifBlank { SmartMetadataScanner.MODEL_AUTO }
                SecureKeyVault.putEncrypted(context, spEditor, "gemini_api_key", gKey)
                if (msObj.has("tmdb_api_key")) {
                    SecureKeyVault.putEncrypted(context, spEditor, "tmdb_api_key", tKey)
                }
                SecureKeyVault.putEncrypted(context, spEditor, "acr_access_key", msObj.optString("acr_access_key"))
                SecureKeyVault.putEncrypted(context, spEditor, "acr_access_secret", msObj.optString("acr_access_secret"))
                spEditor
                    .putString("selected_gemini_model", model)
                    .putString("acr_host", msObj.optString("acr_host"))
                spChanged = true
                hasGemini = gKey.isNotBlank()
                if (gKey.isNotBlank()) newlyMasked.add("gemini_api_key")
                if (tKey.isNotBlank()) newlyMasked.add("tmdb_api_key")
                restoredLabels.add("Metadata Scanner")
            }

            // v2: Telegram Real Audio Mode (only touched if present!)
            root.optJSONObject("realAudioMode")?.let { raObj ->
                val raId = raObj.optInt("tdlib_api_id", 0)
                val raHash = raObj.optString("tdlib_api_hash", "")
                spEditor
                    .putBoolean("tg_real_audio_mode", raObj.optBoolean("tg_real_audio_mode", false))
                    .putString("tg_real_audio_quality_mode", raObj.optString("tg_real_audio_quality_mode", RealAudioQualityMode.HI_RES.name))
                    .putInt("tdlib_api_id", raId)
                    .putString("tdlib_api_hash", raHash)
                spChanged = true
                if (raId > 0) newlyMasked.add("tdlib_api_id")
                if (raHash.isNotBlank()) newlyMasked.add("tdlib_api_hash")
                restoredLabels.add("Real Audio Mode")
            }

            // v1 legacy smartScan block (backwards compatibility!)
            root.optJSONObject("smartScan")?.let { spObj ->
                val geminiKey = spObj.optString("gemini_api_key")
                val model = spObj.optString("selected_gemini_model", SmartMetadataScanner.MODEL_AUTO)
                    .ifBlank { SmartMetadataScanner.MODEL_AUTO }
                spEditor
                    .putString("gemini_api_key", geminiKey)
                    .putString("selected_gemini_model", model)
                    .putString("acr_host", spObj.optString("acr_host"))
                    .putString("acr_access_key", spObj.optString("acr_access_key"))
                    .putString("acr_access_secret", spObj.optString("acr_access_secret"))
                    .putString("tg_bot_username", spObj.optString("tg_bot_username"))
                    .putString("tg_bot_token", spObj.optString("tg_bot_token"))
                    .putString("tg_chat_id", spObj.optString("tg_chat_id"))
                    .putBoolean("tg_real_audio_mode", spObj.optBoolean("tg_real_audio_mode", false))
                    .putString("tg_real_audio_quality_mode", spObj.optString("tg_real_audio_quality_mode", RealAudioQualityMode.HI_RES.name))
                    .putInt("tdlib_api_id", spObj.optInt("tdlib_api_id", 0))
                    .putString("tdlib_api_hash", spObj.optString("tdlib_api_hash", ""))
                spChanged = true
                hasGemini = geminiKey.isNotBlank()
                restoredLabels.add("AI & Real Audio")
            }

            if (spChanged) spEditor.apply()
            if (!isOwnerBackup) {
                markImportedKeysMasked(context, newlyMasked)
            }

            val summary = if (restoredLabels.isNotEmpty()) {
                val suffix = if (isOwnerBackup) " as Owner ✓" else " ✓"
                "Restored ${restoredLabels.distinct().joinToString(", ")}$suffix"
            } else {
                if (isOwnerBackup) "Owner backup restored ✓" else "Backup restored successfully ✓"
            }
            BackupRestoreResult(
                ok = true,
                message = summary,
                oneDriveCount = odCount,
                hasTelegram = hasTg,
                hasFirebase = hasFb,
                hasGeminiKey = hasGemini
            )
        }.getOrElse { ex ->
            BackupRestoreResult(
                ok = false,
                message = "Could not decode backup: ${ex.message ?: "corrupted data"}"
            )
        }
    }
}
