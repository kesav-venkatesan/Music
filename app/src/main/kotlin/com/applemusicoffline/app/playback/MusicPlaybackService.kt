package com.applemusicoffline.app.playback

import android.app.PendingIntent
import android.content.Intent
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.applemusicoffline.app.MainActivity
import com.applemusicoffline.app.MusicApplication
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Background Media3 playback service exposing FULL 5-button Apple Music notification &
 * lock-screen controls:
 *   [ ★ Favourite ]  [ ⏮ Previous ]  [ ⏸/▶ Play/Pause ]  [ ⏭ Next ]  [ 🔀 Shuffle ]
 */
@OptIn(UnstableApi::class)
class MusicPlaybackService : MediaSessionService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var exoPlayer: ExoPlayer? = null
    private var mediaSession: MediaSession? = null

    private fun buildCustomLayout(
        isFavourite: Boolean,
        shuffleEnabled: Boolean
    ): List<CommandButton> {
        val favButton = CommandButton.Builder(
            if (isFavourite) CommandButton.ICON_STAR_FILLED else CommandButton.ICON_STAR_UNFILLED
        )
            .setDisplayName(if (isFavourite) "Unfavourite" else "Favourite")
            .setSessionCommand(SessionCommand(ACTION_TOGGLE_FAV, Bundle.EMPTY))
            .setSlots(CommandButton.SLOT_OVERFLOW, CommandButton.SLOT_BACK_SECONDARY)
            .build()

        val shuffleButton = CommandButton.Builder(
            if (shuffleEnabled) CommandButton.ICON_SHUFFLE_ON else CommandButton.ICON_SHUFFLE_OFF
        )
            .setDisplayName(if (shuffleEnabled) "Shuffle On" else "Shuffle Off")
            .setSessionCommand(SessionCommand(ACTION_TOGGLE_SHUFFLE, Bundle.EMPTY))
            .setSlots(CommandButton.SLOT_OVERFLOW, CommandButton.SLOT_FORWARD_SECONDARY)
            .build()

        return listOf(favButton, shuffleButton)
    }

    override fun onCreate() {
        super.onCreate()
        val app = application as MusicApplication

        val audioAttrs = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        val httpFactory = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(10_000)
            .setReadTimeoutMs(25_000)
            .setUserAgent("AppleMusicOffline/1.4")
        val mediaSourceFactory = DefaultMediaSourceFactory(DefaultDataSource.Factory(this, httpFactory))

        // Fast-start streaming buffer: start playback after just 500 ms of audio (instead of 2.5 s)
        // and recover from seeks after 1 s (instead of 5 s) — huge speedup for Hi-Res FLAC/WAV!
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                /* minBufferMs = */ 15_000,
                /* maxBufferMs = */ 45_000,
                /* bufferForPlaybackMs = */ 500,
                /* bufferForPlaybackAfterRebufferMs = */ 1_000
            )
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()

        val basePlayer = ExoPlayer.Builder(this)
            .setMediaSourceFactory(mediaSourceFactory)
            .setLoadControl(loadControl)
            .setAudioAttributes(audioAttrs, true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()

        // ForwardingPlayer forces Previous & Next buttons to ALWAYS be enabled in notification/lock screen
        // and routes them cleanly through our PlaybackController queue & history!
        val sessionPlayer = object : ForwardingPlayer(basePlayer) {
            override fun getAvailableCommands(): Player.Commands {
                return super.getAvailableCommands().buildUpon()
                    .add(Player.COMMAND_SEEK_TO_NEXT)
                    .add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
                    .add(Player.COMMAND_SEEK_TO_PREVIOUS)
                    .add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
                    .add(Player.COMMAND_SET_SHUFFLE_MODE)
                    .build()
            }

            override fun isCommandAvailable(command: Int): Boolean {
                return when (command) {
                    Player.COMMAND_SEEK_TO_NEXT,
                    Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                    Player.COMMAND_SEEK_TO_PREVIOUS,
                    Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
                    Player.COMMAND_SET_SHUFFLE_MODE -> true
                    else -> super.isCommandAvailable(command)
                }
            }

            override fun seekToNext() {
                app.playbackController.skipNext()
            }

            override fun seekToNextMediaItem() {
                app.playbackController.skipNext()
            }

            override fun seekToPrevious() {
                app.playbackController.skipPrevious()
            }

            override fun seekToPreviousMediaItem() {
                app.playbackController.skipPrevious()
            }

            override fun setShuffleModeEnabled(shuffleModeEnabled: Boolean) {
                if (app.playbackController.state.value.shuffleEnabled != shuffleModeEnabled) {
                    app.playbackController.toggleShuffle()
                }
            }

            override fun getShuffleModeEnabled(): Boolean {
                return app.playbackController.state.value.shuffleEnabled
            }
        }

        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_OPEN_NOW_PLAYING, true)
        }
        val sessionActivity = PendingIntent.getActivity(
            this,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val callback = object : MediaSession.Callback {
            override fun onConnect(
                session: MediaSession,
                controller: MediaSession.ControllerInfo
            ): MediaSession.ConnectionResult {
                val sessionCommands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon()
                    .add(SessionCommand(ACTION_TOGGLE_FAV, Bundle.EMPTY))
                    .add(SessionCommand(ACTION_TOGGLE_SHUFFLE, Bundle.EMPTY))
                    .build()
                val playerCommands = MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS.buildUpon()
                    .add(Player.COMMAND_SEEK_TO_NEXT)
                    .add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
                    .add(Player.COMMAND_SEEK_TO_PREVIOUS)
                    .add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
                    .add(Player.COMMAND_SET_SHUFFLE_MODE)
                    .build()
                val st = app.playbackController.state.value
                return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                    .setAvailableSessionCommands(sessionCommands)
                    .setAvailablePlayerCommands(playerCommands)
                    .setCustomLayout(
                        buildCustomLayout(
                            isFavourite = st.currentSong?.isFavourite == true,
                            shuffleEnabled = st.shuffleEnabled
                        )
                    )
                    .build()
            }

            override fun onCustomCommand(
                session: MediaSession,
                controller: MediaSession.ControllerInfo,
                customCommand: SessionCommand,
                args: Bundle
            ): ListenableFuture<SessionResult> {
                when (customCommand.customAction) {
                    ACTION_TOGGLE_FAV -> {
                        app.playbackController.state.value.currentSong?.let { song ->
                            app.repository.toggleFavourite(song)
                        }
                    }
                    ACTION_TOGGLE_SHUFFLE -> {
                        app.playbackController.toggleShuffle()
                    }
                }
                return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }

            override fun onAddMediaItems(
                mediaSession: MediaSession,
                controller: MediaSession.ControllerInfo,
                mediaItems: MutableList<MediaItem>
            ): ListenableFuture<MutableList<MediaItem>> {
                return Futures.immediateFuture(mediaItems)
            }
        }

        exoPlayer = basePlayer
        mediaSession = MediaSession.Builder(this, sessionPlayer)
            .setSessionActivity(sessionActivity)
            .setCallback(callback)
            .setCustomLayout(buildCustomLayout(isFavourite = false, shuffleEnabled = false))
            .build()

        // Keep notification Star & Shuffle icons live-synced!
        scope.launch {
            combine(
                app.playbackController.state,
                app.repository.songs
            ) { pb, _ ->
                Pair(pb.currentSong?.isFavourite == true, pb.shuffleEnabled)
            }.collect { (fav, shuf) ->
                val layout = buildCustomLayout(isFavourite = fav, shuffleEnabled = shuf)
                mediaSession?.setCustomLayout(layout)
            }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? =
        mediaSession

    /**
     * Keep the media notification, lock-screen card, and paused playback session alive while the
     * app stays in the background — prevents Android 12–15 / One UI from dismissing paused
     * notification controls after 2–3 minutes of inactivity!
     */
    override fun onUpdateNotification(session: MediaSession, startInForegroundRequired: Boolean) {
        val app = application as MusicApplication
        val hasTrack = session.player.currentMediaItem != null ||
            app.playbackController.state.value.currentSong != null
        val keepAlive = startInForegroundRequired || hasTrack
        try {
            super.onUpdateNotification(session, keepAlive)
        } catch (_: Exception) {
            // Fall back safely if Android rejects a cold foreground promotion
            runCatching { super.onUpdateNotification(session, startInForegroundRequired) }
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        // Only stop cleanly if user explicitly swiped the app away from Recents while NOT playing
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        scope.cancel()
        mediaSession?.release()
        exoPlayer?.release()
        mediaSession = null
        exoPlayer = null
        super.onDestroy()
    }

    companion object {
        const val ACTION_TOGGLE_FAV = "com.applemusicoffline.app.ACTION_TOGGLE_FAV"
        const val ACTION_TOGGLE_SHUFFLE = "com.applemusicoffline.app.ACTION_TOGGLE_SHUFFLE"
    }
}
