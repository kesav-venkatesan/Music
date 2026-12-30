package com.applemusicoffline.app.cast

import android.content.Context
import android.net.wifi.WifiManager
import com.applemusicoffline.app.data.CastDevice
import com.applemusicoffline.app.data.CastProtocol
import com.applemusicoffline.app.data.Song
import com.applemusicoffline.app.data.formatMillis
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.StringReader
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL

/**
 * Pure Kotlin DLNA / UPnP MediaRenderer discovery & SOAP playback controller.
 * Works completely offline on local Wi-Fi with Samsung, LG, Sony, Roku, Kodi,
 * VLC, and other Smart TVs — no internet or Google Play Services required!
 */
class DlnaCastManager(private val context: Context) {

    suspend fun discoverDevices(timeoutMs: Int = 3000): List<CastDevice> = withContext(Dispatchers.IO) {
        val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val lock = wifi?.createMulticastLock("AppleMusicOfflineSSDP")?.apply {
            setReferenceCounted(false)
            runCatching { acquire() }
        }
        val locations = linkedSetOf<String>()
        try {
            val targets = listOf(
                "urn:schemas-upnp-org:device:MediaRenderer:1",
                "urn:schemas-upnp-org:service:AVTransport:1"
            )
            DatagramSocket().use { socket ->
                socket.soTimeout = 750
                val group = InetAddress.getByName("239.255.255.250")
                for (st in targets) {
                    val query = buildString {
                        append("M-SEARCH * HTTP/1.1\r\n")
                        append("HOST: 239.255.255.250:1900\r\n")
                        append("MAN: \"ssdp:discover\"\r\n")
                        append("MX: 2\r\n")
                        append("ST: $st\r\n\r\n")
                    }
                    val bytes = query.toByteArray(Charsets.UTF_8)
                    val packet = DatagramPacket(bytes, bytes.size, group, 1900)
                    runCatching { socket.send(packet) }
                }

                val endAt = System.currentTimeMillis() + timeoutMs
                val buffer = ByteArray(4096)
                while (System.currentTimeMillis() < endAt) {
                    val response = DatagramPacket(buffer, buffer.size)
                    val ok = runCatching { socket.receive(response) }.isSuccess
                    if (!ok) continue
                    val text = String(response.data, 0, response.length, Charsets.UTF_8)
                    val location = text.lineSequence()
                        .firstOrNull { it.startsWith("LOCATION:", ignoreCase = true) }
                        ?.substringAfter(':')
                        ?.trim()
                    if (!location.isNullOrBlank()) locations.add(location)
                }
            }
        } finally {
            runCatching { lock?.release() }
        }

        val devices = mutableListOf<CastDevice>()
        for (loc in locations) {
            fetchDeviceDescription(loc)?.let { devices.add(it) }
        }
        devices.distinctBy { it.controlUrl ?: it.id }
    }

    private fun fetchDeviceDescription(locationUrl: String): CastDevice? = runCatching {
        val conn = (URL(locationUrl).openConnection() as HttpURLConnection).apply {
            connectTimeout = 2000
            readTimeout = 2500
        }
        val xml = conn.inputStream.bufferedReader().use { it.readText() }
        conn.disconnect()

        val baseUrl = URL(locationUrl)
        var friendlyName = baseUrl.host
        var manufacturer = "Smart TV"
        var currentServiceType = ""
        var avControlUrl: String? = null
        var avServiceType: String? = null
        var renderControlUrl: String? = null

        val parser = XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }.newPullParser()
        parser.setInput(StringReader(xml))
        var tag = ""
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> tag = parser.name.lowercase()
                XmlPullParser.TEXT -> {
                    val value = parser.text.trim()
                    if (value.isNotEmpty()) {
                        when (tag) {
                            "friendlyname" -> if (friendlyName == baseUrl.host) friendlyName = value
                            "manufacturer" -> manufacturer = value
                            "servicetype" -> currentServiceType = value
                            "controlurl" -> {
                                val abs = URL(baseUrl, value).toString()
                                if (currentServiceType.contains("AVTransport", ignoreCase = true)) {
                                    avControlUrl = abs
                                    avServiceType = currentServiceType
                                } else if (currentServiceType.contains("RenderingControl", ignoreCase = true)) {
                                    renderControlUrl = abs
                                }
                            }
                        }
                    }
                }
                XmlPullParser.END_TAG -> tag = ""
            }
            event = parser.next()
        }

        if (avControlUrl == null) return@runCatching null
        CastDevice(
            id = "dlna:$locationUrl",
            name = friendlyName,
            subtitle = "$manufacturer · ${baseUrl.host}",
            protocol = CastProtocol.DLNA,
            controlUrl = avControlUrl,
            renderingControlUrl = renderControlUrl,
            serviceType = avServiceType ?: "urn:schemas-upnp-org:service:AVTransport:1"
        )
    }.getOrNull()

    suspend fun castSong(
        device: CastDevice,
        song: Song,
        streamUrl: String,
        artUrl: String?
    ): Boolean = withContext(Dispatchers.IO) {
        val ctrlUrl = device.controlUrl ?: return@withContext false
        val svc = device.serviceType ?: "urn:schemas-upnp-org:service:AVTransport:1"
        val mime = song.mimeType.ifBlank { "audio/mpeg" }
        val escTitle = xmlEscape(song.title)
        val escArtist = xmlEscape(song.artist)
        val escAlbum = xmlEscape(song.album)
        val escStream = xmlEscape(streamUrl)
        val artTag = artUrl?.let { "<upnp:albumArtURI>${xmlEscape(it)}</upnp:albumArtURI>" }.orEmpty()

        val didl = xmlEscape(
            """<DIDL-Lite xmlns="urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/" xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:upnp="urn:schemas-upnp-org:metadata-1-0/upnp/"><item id="${song.id}" parentID="0" restricted="1"><dc:title>$escTitle</dc:title><dc:creator>$escArtist</dc:creator><upnp:artist>$escArtist</upnp:artist><upnp:album>$escAlbum</upnp:album>$artTag<upnp:class>object.item.audioItem.musicTrack</upnp:class><res protocolInfo="http-get:*:$mime:DLNA.ORG_OP=01;DLNA.ORG_CI=0" duration="${formatMillis(song.durationMs)}">$escStream</res></item></DIDL-Lite>"""
        )

        val setUriBody = """
            <u:SetAVTransportURI xmlns:u="$svc">
                <InstanceID>0</InstanceID>
                <CurrentURI>$escStream</CurrentURI>
                <CurrentURIMetaData>$didl</CurrentURIMetaData>
            </u:SetAVTransportURI>
        """.trimIndent()

        if (!sendSoap(ctrlUrl, svc, "SetAVTransportURI", setUriBody)) return@withContext false
        play(device)
    }

    suspend fun play(device: CastDevice): Boolean = withContext(Dispatchers.IO) {
        val ctrl = device.controlUrl ?: return@withContext false
        val svc = device.serviceType ?: "urn:schemas-upnp-org:service:AVTransport:1"
        sendSoap(ctrl, svc, "Play", """<u:Play xmlns:u="$svc"><InstanceID>0</InstanceID><Speed>1</Speed></u:Play>""")
    }

    suspend fun pause(device: CastDevice): Boolean = withContext(Dispatchers.IO) {
        val ctrl = device.controlUrl ?: return@withContext false
        val svc = device.serviceType ?: "urn:schemas-upnp-org:service:AVTransport:1"
        sendSoap(ctrl, svc, "Pause", """<u:Pause xmlns:u="$svc"><InstanceID>0</InstanceID></u:Pause>""")
    }

    suspend fun stop(device: CastDevice): Boolean = withContext(Dispatchers.IO) {
        val ctrl = device.controlUrl ?: return@withContext false
        val svc = device.serviceType ?: "urn:schemas-upnp-org:service:AVTransport:1"
        sendSoap(ctrl, svc, "Stop", """<u:Stop xmlns:u="$svc"><InstanceID>0</InstanceID></u:Stop>""")
    }

    suspend fun seek(device: CastDevice, positionMs: Long): Boolean = withContext(Dispatchers.IO) {
        val ctrl = device.controlUrl ?: return@withContext false
        val svc = device.serviceType ?: "urn:schemas-upnp-org:service:AVTransport:1"
        val totalSec = (positionMs / 1000L).coerceAtLeast(0L)
        val target = "%02d:%02d:%02d".format(totalSec / 3600L, (totalSec % 3600L) / 60L, totalSec % 60L)
        sendSoap(
            ctrl,
            svc,
            "Seek",
            """<u:Seek xmlns:u="$svc"><InstanceID>0</InstanceID><Unit>REL_TIME</Unit><Target>$target</Target></u:Seek>"""
        )
    }

    suspend fun setVolume(device: CastDevice, volume0To100: Int): Boolean = withContext(Dispatchers.IO) {
        val ctrl = device.renderingControlUrl ?: return@withContext false
        val svc = "urn:schemas-upnp-org:service:RenderingControl:1"
        val v = volume0To100.coerceIn(0, 100)
        sendSoap(
            ctrl,
            svc,
            "SetVolume",
            """<u:SetVolume xmlns:u="$svc"><InstanceID>0</InstanceID><Channel>Master</Channel><DesiredVolume>$v</DesiredVolume></u:SetVolume>"""
        )
    }

    private fun sendSoap(controlUrl: String, serviceType: String, action: String, body: String): Boolean =
        runCatching {
            val envelope = """<?xml version="1.0" encoding="utf-8"?><s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/"><s:Body>$body</s:Body></s:Envelope>"""
            val conn = (URL(controlUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 3000
                readTimeout = 4000
                setRequestProperty("Content-Type", "text/xml; charset=\"utf-8\"")
                setRequestProperty("SOAPACTION", "\"$serviceType#$action\"")
            }
            conn.outputStream.use { it.write(envelope.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            conn.disconnect()
            code in 200..299
        }.getOrDefault(false)

    private fun xmlEscape(text: String): String =
        text.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&apos;")
}
