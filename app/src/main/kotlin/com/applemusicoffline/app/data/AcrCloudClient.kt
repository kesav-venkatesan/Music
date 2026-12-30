package com.applemusicoffline.app.data

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.DataOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

data class AcrCloudConfig(
    val host: String,        // e.g. identify-ap-southeast-1.acrcloud.com
    val accessKey: String,
    val accessSecret: String
) {
    val isConfigured: Boolean get() = host.isNotBlank() && accessKey.isNotBlank() && accessSecret.isNotBlank()
}

data class AcrCloudMatch(
    val title: String,
    val artists: String,
    val album: String,
    val year: Int?,
    val genre: String?
)

/**
 * Direct in-app audio fingerprinting client for ACRCloud — the EXACT 100M+ track engine
 * that powers AHA Music! Sends the trimmed playable 15-second clip straight to ACRCloud's
 * official REST API (zero browser opening required) using the user's own free ACRCloud credentials.
 */
object AcrCloudClient {

    suspend fun identifyClip(
        clipFile: File,
        config: AcrCloudConfig
    ): Pair<AcrCloudMatch?, String?> = withContext(Dispatchers.IO) {
        if (!config.isConfigured) {
            return@withContext null to "Add your free ACRCloud Host, Access Key & Secret first."
        }
        if (!clipFile.exists() || clipFile.length() < 4096L) {
            return@withContext null to "Exported clip file is invalid."
        }
        runCatching {
            val timestamp = (System.currentTimeMillis() / 1000L).toString()
            val httpMethod = "POST"
            val httpUri = "/v1/identify"
            val dataType = "audio"
            val signatureVersion = "1"
            val stringToSign = "$httpMethod\n$httpUri\n${config.accessKey}\n$dataType\n$signatureVersion\n$timestamp"

            val mac = Mac.getInstance("HmacSHA1")
            mac.init(SecretKeySpec(config.accessSecret.toByteArray(Charsets.UTF_8), "HmacSHA1"))
            val signature = Base64.encodeToString(mac.doFinal(stringToSign.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)

            val boundary = "----AppleMusicOffline${System.currentTimeMillis()}"
            val cleanHost = config.host.removePrefix("https://").removePrefix("http://").trimEnd('/')
            val conn = (URL("https://$cleanHost$httpUri").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 10_000
                readTimeout = 20_000
                setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
            }

            DataOutputStream(conn.outputStream).use { out ->
                fun field(name: String, value: String) {
                    out.writeBytes("--$boundary\r\n")
                    out.writeBytes("Content-Disposition: form-data; name=\"$name\"\r\n\r\n")
                    out.writeBytes("$value\r\n")
                }
                field("access_key", config.accessKey.trim())
                field("sample_bytes", clipFile.length().toString())
                field("timestamp", timestamp)
                field("signature", signature)
                field("data_type", dataType)
                field("signature_version", signatureVersion)

                out.writeBytes("--$boundary\r\n")
                out.writeBytes("Content-Disposition: form-data; name=\"sample\"; filename=\"${clipFile.name}\"\r\n")
                out.writeBytes("Content-Type: application/octet-stream\r\n\r\n")
                clipFile.inputStream().use { it.copyTo(out) }
                out.writeBytes("\r\n--$boundary--\r\n")
                out.flush()
            }

            val code = conn.responseCode
            val body = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            conn.disconnect()

            if (code !in 200..299) {
                return@withContext null to "ACRCloud HTTP $code: ${body.take(120)}"
            }
            val root = JSONObject(body)
            val statusCode = root.optJSONObject("status")?.optInt("code", -1) ?: -1
            if (statusCode != 0) {
                val msg = root.optJSONObject("status")?.optString("msg", "No match found")
                return@withContext null to "ACRCloud: $msg"
            }
            val music = root.optJSONObject("metadata")?.optJSONArray("music")?.optJSONObject(0)
                ?: return@withContext null to "No matching song found in ACRCloud"

            val title = music.optString("title", "").trim()
            val album = music.optJSONObject("album")?.optString("name", "").orEmpty().trim()
            val artistsArr = music.optJSONArray("artists")
            val artists = buildList {
                if (artistsArr != null) {
                    for (i in 0 until artistsArr.length()) {
                        artistsArr.optJSONObject(i)?.optString("name")?.takeIf { it.isNotBlank() }?.let { add(it) }
                    }
                }
            }.joinToString(", ")
            val year = music.optString("release_date", "").take(4).toIntOrNull()
            val genre = music.optJSONArray("genres")?.optJSONObject(0)?.optString("name")?.takeIf { it.isNotBlank() }

            AcrCloudMatch(
                title = SmartMetadataScanner.cleanSongTitleOnly(title),
                artists = artists,
                album = SmartMetadataScanner.cleanMovieName(album),
                year = year,
                genre = genre
            ) to null
        }.getOrElse { ex ->
            null to (ex.message ?: "ACRCloud network error")
        }
    }
}
