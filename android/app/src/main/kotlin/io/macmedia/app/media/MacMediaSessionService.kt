package io.macmedia.app.media

import android.app.PendingIntent
import android.content.Intent
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import io.macmedia.app.MacMediaApplication
import io.macmedia.app.MainActivity
import io.macmedia.app.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

@OptIn(UnstableApi::class)
class MacMediaSessionService : MediaSessionService() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var mediaSession: MediaSession? = null
    private var remotePlayer: RemoteMediaPlayer? = null

    override fun onCreate() {
        super.onCreate()
        val repository = (application as MacMediaApplication).repository
        val player = RemoteMediaPlayer(Looper.getMainLooper(), repository)
        remotePlayer = player

        val notificationProvider = DefaultMediaNotificationProvider.Builder(this)
            .build()
            .apply {
                setSmallIcon(R.drawable.ic_media_notification)
            }
        setMediaNotificationProvider(notificationProvider)

        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val session = MediaSession.Builder(this, player)
            .setId("macmedia-remote")
            .setSessionActivity(pendingIntent)
            .build()
        mediaSession = session

        // Critical: register session immediately so MediaNotificationManager posts the
        // notification, promotes foreground while playing, and publishes to Lock Screen
        // & Wear OS native Media Controls (Mode A).
        addSession(session)

        serviceScope.launch {
            repository.mediaState.collect { state ->
                player.applyRemoteState(state)
            }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onDestroy() {
        serviceScope.cancel()
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        remotePlayer = null
        super.onDestroy()
    }
}
