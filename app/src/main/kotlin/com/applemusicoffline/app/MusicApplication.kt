package com.applemusicoffline.app

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.applemusicoffline.app.cast.TvCastController
import com.applemusicoffline.app.data.MusicRepository
import com.applemusicoffline.app.playback.PlaybackController

class MusicApplication : Application(), ImageLoaderFactory {

    lateinit var repository: MusicRepository
        private set
    lateinit var playbackController: PlaybackController
        private set
    lateinit var castController: TvCastController
        private set

    override fun onCreate() {
        super.onCreate()
        repository = MusicRepository(this)
        playbackController = PlaybackController(this, repository)
        castController = TvCastController(
            context = this,
            songProvider = { id -> repository.getSongByIdFast(id) },
            onPauseLocalRequested = { playbackController.pauseLocalPlayback() }
        )
        playbackController.isCastingActiveProvider = { castController.state.value.isCasting }
        playbackController.onCastSongChanged = { song -> castController.castSong(song) }
    }

    /**
     * Global singleton Coil ImageLoader tuned for instant offline local artwork:
     * 25% RAM cache + 64 MB disk cache + RGB_565 option on thumbnails for 2x lower RAM.
     */
    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.22)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("artwork_cache"))
                    .maxSizeBytes(64L * 1024L * 1024L)
                    .build()
            }
            .respectCacheHeaders(false)
            .crossfade(120)
            .build()
    }

    override fun onTerminate() {
        castController.release()
        playbackController.release()
        super.onTerminate()
    }
}
