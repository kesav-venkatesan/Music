package com.applemusicoffline.app.cast

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.mediarouter.media.MediaControlIntent
import androidx.mediarouter.media.MediaRouteSelector
import androidx.mediarouter.media.MediaRouter
import com.applemusicoffline.app.data.CastDevice
import com.applemusicoffline.app.data.CastProtocol
import com.applemusicoffline.app.data.CastUiState
import com.applemusicoffline.app.data.Song
import com.google.android.gms.cast.MediaInfo
import com.google.android.gms.cast.MediaLoadRequestData
import com.google.android.gms.cast.MediaMetadata
import com.google.android.gms.cast.framework.CastContext
import com.google.android.gms.cast.framework.CastSession
import com.google.android.gms.cast.framework.SessionManagerListener
import com.google.android.gms.common.images.WebImage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Unified local TV casting controller supporting:
 * 1. DLNA / UPnP Smart TVs (Samsung, LG, Sony, Roku, Kodi, VLC) — pure offline LAN
 * 2. Google Cast / Chromecast / Android TV — streaming local file via LocalMediaServer
 * 3. Android MediaRouter / Wireless Display / Bluetooth shortcut
 */
class TvCastController(
    private val context: Context,
    private val songProvider: (Long) -> Song?,
    private val onPauseLocalRequested: () -> Unit
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val localServer = LocalMediaServer(context, songProvider)
    private val dlnaManager = DlnaCastManager(context)
    private val mediaRouter: MediaRouter = MediaRouter.getInstance(context)
    private val routeSelector = MediaRouteSelector.Builder()
        .addControlCategory(MediaControlIntent.CATEGORY_REMOTE_PLAYBACK)
        .addControlCategory(MediaControlIntent.CATEGORY_LIVE_AUDIO)
        .build()

    private var castContext: CastContext? = null
    private var activeCastSession: CastSession? = null

    private val _state = MutableStateFlow(CastUiState())
    val state: StateFlow<CastUiState> = _state.asStateFlow()

    private val castSessionListener = object : SessionManagerListener<CastSession> {
        override fun onSessionStarting(session: CastSession) {
            _state.update { it.copy(statusMessage = "Connecting to Google Cast TV…") }
        }

        override fun onSessionStarted(session: CastSession, sessionId: String) {
            activeCastSession = session
            val name = session.castDevice?.friendlyName ?: "Google Cast TV"
            _state.update {
                it.copy(
                    connectedDevice = CastDevice(
                        id = "gcast:$sessionId",
                        name = name,
                        subtitle = "Google Cast · Connected",
                        protocol = CastProtocol.GOOGLE_CAST
                    ),
                    isCasting = true,
                    isPlayingOnTv = true,
                    statusMessage = "Connected to $name"
                )
            }
            onPauseLocalRequested()
        }

        override fun onSessionStartFailed(session: CastSession, error: Int) {
            _state.update { it.copy(statusMessage = "Could not connect to TV (error $error)") }
        }

        override fun onSessionEnding(session: CastSession) {}

        override fun onSessionEnded(session: CastSession, error: Int) {
            activeCastSession = null
            _state.update {
                it.copy(
                    connectedDevice = null,
                    isCasting = false,
                    isPlayingOnTv = false,
                    statusMessage = "Disconnected from TV"
                )
            }
            localServer.stop()
        }

        override fun onSessionResuming(session: CastSession, sessionId: String) {}
        override fun onSessionResumed(session: CastSession, wasSuspended: Boolean) {
            activeCastSession = session
        }
        override fun onSessionResumeFailed(session: CastSession, error: Int) {}
        override fun onSessionSuspended(session: CastSession, reason: Int) {}
    }

    init {
        runCatching {
            castContext = CastContext.getSharedInstance(context)
            castContext?.sessionManager?.addSessionManagerListener(
                castSessionListener,
                CastSession::class.java
            )
            activeCastSession = castContext?.sessionManager?.currentCastSession
        }
    }

    fun scanForDevices() {
        val wifiIp = localServer.getLocalWifiIpAddress()
        _state.update {
            it.copy(
                isScanning = true,
                wifiIpAddress = wifiIp,
                statusMessage = if (wifiIp == null) {
                    "Connect to Wi-Fi to discover Smart TVs on your local network."
                } else {
                    "Scanning Wi-Fi ($wifiIp) for TVs & speakers…"
                }
            )
        }
        scope.launch {
            val routerDevices = collectMediaRouterDevices()
            val dlnaDevices = if (wifiIp != null) dlnaManager.discoverDevices(3200) else emptyList()
            val merged = (dlnaDevices + routerDevices).distinctBy { it.name.lowercase() }
            _state.update {
                it.copy(
                    isScanning = false,
                    devices = merged,
                    statusMessage = when {
                        merged.isNotEmpty() -> "Found ${merged.size} cast target${if (merged.size == 1) "" else "s"} on your network"
                        wifiIp == null -> "No Wi-Fi detected. Join the same Wi-Fi network as your TV."
                        else -> "No DLNA or Cast TVs responded. Ensure your TV is powered on and on the same Wi-Fi."
                    }
                )
            }
        }
    }

    private fun collectMediaRouterDevices(): List<CastDevice> {
        val result = mutableListOf<CastDevice>()
        for (route in mediaRouter.routes) {
            if (route.isDefault || !route.matchesSelector(routeSelector)) continue
            val isCast = route.supportsControlCategory(MediaControlIntent.CATEGORY_REMOTE_PLAYBACK)
            result.add(
                CastDevice(
                    id = "route:${route.id}",
                    name = route.name,
                    subtitle = route.description?.takeIf { it.isNotBlank() } ?: if (isCast) "Google Cast / TV" else "Wireless Audio",
                    protocol = if (isCast) CastProtocol.GOOGLE_CAST else CastProtocol.MEDIA_ROUTER,
                    routeId = route.id
                )
            )
        }
        return result
    }

    fun connectAndCast(device: CastDevice, song: Song?) {
        when (device.protocol) {
            CastProtocol.DLNA -> {
                if (song == null) {
                    _state.update { it.copy(statusMessage = "Pick a song first to cast to ${device.name}.") }
                    return
                }
                scope.launch {
                    _state.update { it.copy(statusMessage = "Sending \"${song.title}\" to ${device.name}…") }
                    val streamUrl = localServer.buildAudioUrl(song.id)
                    val artUrl = localServer.buildArtUrl(song.albumId)
                    if (streamUrl == null) {
                        _state.update { it.copy(statusMessage = "Wi-Fi IP unavailable. Cannot host local stream.") }
                        return@launch
                    }
                    val ok = dlnaManager.castSong(device, song, streamUrl, artUrl)
                    if (ok) {
                        onPauseLocalRequested()
                        _state.update {
                            it.copy(
                                connectedDevice = device,
                                isCasting = true,
                                isPlayingOnTv = true,
                                localServerUrl = streamUrl,
                                statusMessage = "Casting \"${song.title}\" to ${device.name}"
                            )
                        }
                    } else {
                        _state.update { it.copy(statusMessage = "Failed to start playback on ${device.name}.") }
                    }
                }
            }
            CastProtocol.GOOGLE_CAST, CastProtocol.MEDIA_ROUTER -> {
                val route = mediaRouter.routes.firstOrNull { it.id == device.routeId }
                if (route != null) {
                    mediaRouter.selectRoute(route)
                    _state.update {
                        it.copy(
                            connectedDevice = device,
                            isCasting = true,
                            statusMessage = "Routing audio to ${device.name}…"
                        )
                    }
                    if (song != null) castSongToGoogleCastSession(song)
                } else {
                    _state.update { it.copy(statusMessage = "Device no longer available. Rescan.") }
                }
            }
        }
    }

    fun castSong(song: Song) {
        val dev = _state.value.connectedDevice ?: return
        if (dev.protocol == CastProtocol.DLNA) {
            scope.launch {
                val streamUrl = localServer.buildAudioUrl(song.id) ?: return@launch
                val artUrl = localServer.buildArtUrl(song.albumId)
                val ok = dlnaManager.castSong(dev, song, streamUrl, artUrl)
                _state.update {
                    it.copy(
                        isPlayingOnTv = ok,
                        localServerUrl = streamUrl,
                        statusMessage = if (ok) "Now casting \"${song.title}\" to ${dev.name}" else "Failed to cast track"
                    )
                }
            }
        } else {
            castSongToGoogleCastSession(song)
        }
    }

    private fun castSongToGoogleCastSession(song: Song) {
        val remoteClient = activeCastSession?.remoteMediaClient ?: return
        val streamUrl = localServer.buildAudioUrl(song.id) ?: return
        val artUrl = localServer.buildArtUrl(song.albumId)
        val meta = MediaMetadata(MediaMetadata.MEDIA_TYPE_MUSIC_TRACK).apply {
            putString(MediaMetadata.KEY_TITLE, song.title)
            putString(MediaMetadata.KEY_ARTIST, song.artist)
            putString(MediaMetadata.KEY_ALBUM_TITLE, song.album)
            if (artUrl != null) addImage(WebImage(Uri.parse(artUrl)))
        }
        val info = MediaInfo.Builder(streamUrl)
            .setStreamType(MediaInfo.STREAM_TYPE_BUFFERED)
            .setContentType(song.mimeType.ifBlank { "audio/mpeg" })
            .setMetadata(meta)
            .setStreamDuration(song.durationMs)
            .build()
        remoteClient.load(MediaLoadRequestData.Builder().setMediaInfo(info).setAutoplay(true).build())
        onPauseLocalRequested()
        _state.update {
            it.copy(isCasting = true, isPlayingOnTv = true, statusMessage = "Casting \"${song.title}\"")
        }
    }

    fun toggleTvPlayPause() {
        val dev = _state.value.connectedDevice ?: return
        val currentlyPlaying = _state.value.isPlayingOnTv
        if (dev.protocol == CastProtocol.DLNA) {
            scope.launch {
                val ok = if (currentlyPlaying) dlnaManager.pause(dev) else dlnaManager.play(dev)
                if (ok) _state.update { it.copy(isPlayingOnTv = !currentlyPlaying) }
            }
        } else {
            val rc = activeCastSession?.remoteMediaClient ?: return
            if (currentlyPlaying) rc.pause() else rc.play()
            _state.update { it.copy(isPlayingOnTv = !currentlyPlaying) }
        }
    }

    fun seekOnTv(positionMs: Long) {
        val dev = _state.value.connectedDevice ?: return
        if (dev.protocol == CastProtocol.DLNA) {
            scope.launch { dlnaManager.seek(dev, positionMs) }
        } else {
            activeCastSession?.remoteMediaClient?.seek(positionMs)
        }
        _state.update { it.copy(tvPositionMs = positionMs) }
    }

    fun setTvVolume(volume: Int) {
        val v = volume.coerceIn(0, 100)
        _state.update { it.copy(tvVolume = v) }
        val dev = _state.value.connectedDevice ?: return
        if (dev.protocol == CastProtocol.DLNA) {
            scope.launch { dlnaManager.setVolume(dev, v) }
        } else {
            runCatching { activeCastSession?.volume = v / 100.0 }
        }
    }

    fun disconnect() {
        val dev = _state.value.connectedDevice
        if (dev?.protocol == CastProtocol.DLNA) {
            scope.launch { dlnaManager.stop(dev) }
        }
        runCatching {
            if (activeCastSession != null) {
                castContext?.sessionManager?.endCurrentSession(true)
            }
            if (dev?.routeId != null) {
                mediaRouter.unselect(MediaRouter.UNSELECT_REASON_STOPPED)
            }
        }
        localServer.stop()
        _state.update {
            it.copy(
                connectedDevice = null,
                isCasting = false,
                isPlayingOnTv = false,
                localServerUrl = null,
                statusMessage = "Stopped casting"
            )
        }
    }

    fun openSystemCastSettings() {
        runCatching {
            val intent = Intent("android.settings.CAST_SETTINGS").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }.onFailure {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
    }

    fun release() {
        disconnect()
        runCatching {
            castContext?.sessionManager?.removeSessionManagerListener(
                castSessionListener,
                CastSession::class.java
            )
        }
    }
}
