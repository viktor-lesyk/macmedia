package io.macmedia.app.media

import android.graphics.BitmapFactory
import android.os.Looper
import android.util.Base64
import androidx.media3.common.DeviceInfo
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.util.UnstableApi
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import io.macmedia.app.data.RemoteRepository
import io.macmedia.protocol.MediaStatePayload
import java.io.ByteArrayOutputStream
import android.graphics.Bitmap

/**
 * Mirrors remote macOS media playback into Android's Media3 MediaSession pipeline
 * without playing dummy local audio. This enables Pixel 6 lock-screen controls,
 * media notifications, Bluetooth buttons, and OnePlus Watch 3 native media controls (Mode A).
 */
@UnstableApi
class RemoteMediaPlayer(
    looper: Looper,
    private val repository: RemoteRepository
) : SimpleBasePlayer(looper) {

    private var latestState: MediaStatePayload = repository.mediaState.value
    private var cachedArtworkHash: Int = 0
    private var cachedArtworkBytes: ByteArray? = null

    fun applyRemoteState(state: MediaStatePayload) {
        latestState = state
        invalidateState()
    }

    override fun getState(): State {
        val current = latestState.currentSource()
        val isPlaying = current?.state == "playing"
        val hasSource = current != null

        val commands = Player.Commands.Builder()
            .add(Player.COMMAND_PLAY_PAUSE)
            .add(Player.COMMAND_SEEK_TO_NEXT)
            .add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
            .add(Player.COMMAND_SEEK_TO_PREVIOUS)
            .add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
            .add(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)
            .add(Player.COMMAND_SEEK_BACK)
            .add(Player.COMMAND_SEEK_FORWARD)
            .add(Player.COMMAND_GET_CURRENT_MEDIA_ITEM)
            .add(Player.COMMAND_GET_METADATA)
            .add(Player.COMMAND_GET_DEVICE_VOLUME)
            .add(Player.COMMAND_SET_DEVICE_VOLUME_WITH_FLAGS)
            .add(Player.COMMAND_ADJUST_DEVICE_VOLUME_WITH_FLAGS)
            .add(Player.COMMAND_STOP)
            .build()

        val deviceInfo = DeviceInfo.Builder(DeviceInfo.PLAYBACK_TYPE_REMOTE)
            .setMinVolume(0)
            .setMaxVolume(100)
            .build()

        val metadataBuilder = MediaMetadata.Builder()
            .setTitle(current?.title ?: "MacMedia")
            .setArtist(current?.artist ?: current?.appName ?: "Connected Mac")
            .setAlbumTitle(current?.album ?: current?.appName ?: "")

        val artBytes = decodeArtworkBytes(current?.artworkBase64)
        if (artBytes != null) {
            metadataBuilder.setArtworkData(artBytes, MediaMetadata.PICTURE_TYPE_FRONT_COVER)
        }

        val mediaItem = MediaItem.Builder()
            .setMediaId(current?.id ?: "macmedia-idle")
            .setMediaMetadata(metadataBuilder.build())
            .build()

        val durationMs = (current?.durationMs ?: 0L).coerceAtLeast(0L)
        val positionMs = (current?.positionMs ?: 0L).coerceIn(0L, if (durationMs > 0) durationMs else Long.MAX_VALUE)

        val itemData = MediaItemData.Builder(current?.id ?: "macmedia-idle")
            .setMediaItem(mediaItem)
            .setDurationUs(if (durationMs > 0) durationMs * 1000L else androidx.media3.common.C.TIME_UNSET)
            .setIsSeekable(durationMs > 0)
            .build()

        // Use a 3-item virtual playlist with current index = 1 so BasePlayer.hasPreviousMediaItem()
        // and hasNextMediaItem() are both true; otherwise BasePlayer.seekToNext() silently ignores
        // Next taps on the Pixel 6 notification card and OnePlus Watch 3!
        val prevSentinel = MediaItemData.Builder("macmedia-prev")
            .setMediaItem(MediaItem.Builder().setMediaId("macmedia-prev").build())
            .build()
        val nextSentinel = MediaItemData.Builder("macmedia-next")
            .setMediaItem(MediaItem.Builder().setMediaId("macmedia-next").build())
            .build()

        return State.Builder()
            .setAvailableCommands(commands)
            .setDeviceInfo(deviceInfo)
            .setDeviceVolume(latestState.systemVolume.coerceIn(0, 100))
            .setIsDeviceMuted(latestState.muted)
            .setPlayWhenReady(isPlaying, Player.PLAY_WHEN_READY_CHANGE_REASON_REMOTE)
            .setPlaybackState(if (hasSource) Player.STATE_READY else Player.STATE_IDLE)
            .setPlaylist(listOf(prevSentinel, itemData, nextSentinel))
            .setCurrentMediaItemIndex(1)
            .setContentPositionMs(positionMs)
            .setMaxSeekToPreviousPositionMs(Long.MAX_VALUE)
            .setSeekBackIncrementMs(10_000L)
            .setSeekForwardIncrementMs(10_000L)
            .build()
    }

    override fun handleSetDeviceVolume(deviceVolume: Int, flags: Int): ListenableFuture<*> {
        val clamped = deviceVolume.coerceIn(0, 100)
        latestState = latestState.copy(systemVolume = clamped, muted = if (clamped > 0) false else latestState.muted)
        repository.sendMediaAction("SET_VOLUME", volume = clamped)
        invalidateState()
        return Futures.immediateVoidFuture()
    }

    override fun handleIncreaseDeviceVolume(flags: Int): ListenableFuture<*> {
        val next = (latestState.systemVolume + 6).coerceIn(0, 100)
        latestState = latestState.copy(systemVolume = next, muted = false)
        repository.sendMediaAction("VOLUME_UP")
        invalidateState()
        return Futures.immediateVoidFuture()
    }

    override fun handleDecreaseDeviceVolume(flags: Int): ListenableFuture<*> {
        val next = (latestState.systemVolume - 6).coerceIn(0, 100)
        latestState = latestState.copy(systemVolume = next)
        repository.sendMediaAction("VOLUME_DOWN")
        invalidateState()
        return Futures.immediateVoidFuture()
    }

    override fun handleSetDeviceMuted(muted: Boolean, flags: Int): ListenableFuture<*> {
        if (muted != latestState.muted) {
            latestState = latestState.copy(muted = muted)
            repository.sendMediaAction("TOGGLE_MUTE")
            invalidateState()
        }
        return Futures.immediateVoidFuture()
    }

    override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
        repository.sendMediaAction(if (playWhenReady) "PLAY" else "PAUSE")
        return Futures.immediateVoidFuture()
    }

    override fun handleStop(): ListenableFuture<*> {
        repository.sendMediaAction("STOP")
        return Futures.immediateVoidFuture()
    }

    override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int): ListenableFuture<*> {
        when (seekCommand) {
            Player.COMMAND_SEEK_TO_NEXT, Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM -> {
                repository.sendMediaAction("NEXT_TRACK")
                invalidateState()
            }
            Player.COMMAND_SEEK_TO_PREVIOUS, Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM -> {
                repository.sendMediaAction("PREVIOUS_TRACK")
                invalidateState()
            }
            Player.COMMAND_SEEK_FORWARD -> {
                repository.sendMediaAction("SEEK_FORWARD", deltaMs = 10_000L)
            }
            Player.COMMAND_SEEK_BACK -> {
                repository.sendMediaAction("SEEK_BACKWARD", deltaMs = 10_000L)
            }
            else -> {
                repository.sendMediaAction("SEEK_TO", positionMs = positionMs.coerceAtLeast(0L))
            }
        }
        return Futures.immediateVoidFuture()
    }

    private fun decodeArtworkBytes(base64: String?): ByteArray? {
        if (base64.isNullOrBlank()) {
            cachedArtworkHash = 0
            cachedArtworkBytes = null
            return null
        }
        val hash = base64.hashCode()
        if (hash == cachedArtworkHash && cachedArtworkBytes != null) {
            return cachedArtworkBytes
        }
        val decoded = runCatching {
            val raw = Base64.decode(base64, Base64.DEFAULT)
            val bmp = BitmapFactory.decodeByteArray(raw, 0, raw.size) ?: return@runCatching null
            val out = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.JPEG, 82, out)
            out.toByteArray()
        }.getOrNull()
        cachedArtworkHash = hash
        cachedArtworkBytes = decoded
        return decoded
    }
}
