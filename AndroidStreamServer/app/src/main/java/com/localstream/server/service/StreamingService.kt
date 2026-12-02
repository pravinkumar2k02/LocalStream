package com.localstream.server.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import com.localstream.server.MainActivity
import com.localstream.server.R
import com.localstream.server.data.AppState
import com.localstream.server.model.MediaFile
import com.localstream.server.server.AccessRules
import com.localstream.server.server.OpenedMedia
import com.localstream.server.server.StreamingHttpServer
import com.localstream.server.util.NetworkUtils
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.FileInputStream
import kotlin.concurrent.thread

sealed interface ServerStatus {
    data object Stopped : ServerStatus
    data object Starting : ServerStatus
    data class Running(val https: Boolean, val port: Int) : ServerStatus
    data class Failed(val message: String) : ServerStatus
}

class StreamingService : Service() {

    companion object {
        private const val TAG = "StreamingService"
        private const val CHANNEL_ID = "local_streaming_channel"
        private const val NOTIFICATION_ID = 1001
        private const val ACTION_START = "ACTION_START"
        private const val ACTION_STOP = "ACTION_STOP"
        private const val ACTION_RESTART = "ACTION_RESTART"

        private val _status = MutableStateFlow<ServerStatus>(ServerStatus.Stopped)
        val status: StateFlow<ServerStatus> = _status.asStateFlow()

        @Volatile
        private var server: StreamingHttpServer? = null

        fun updateFiles(files: List<MediaFile>) {
            server?.updateFiles(files)
        }

        fun updateRules(rules: AccessRules) {
            server?.updateRules(rules)
        }

        fun start(context: Context) = send(context, ACTION_START)

        /** Picks up a change that needs a new port, such as switching HTTPS on or off. */
        fun restart(context: Context) = send(context, ACTION_RESTART)

        fun stop(context: Context) {
            context.startService(Intent(context, StreamingService::class.java).setAction(ACTION_STOP))
        }

        private fun send(context: Context, action: String) {
            val intent = Intent(context, StreamingService::class.java).setAction(action)
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            } catch (e: IllegalStateException) {
                Log.w(TAG, "Android would not start the server: ${e.message}")
            }
        }
    }

    private val main = Handler(Looper.getMainLooper())
    private var wakeLock: PowerManager.WakeLock? = null

    // Raised on every start and stop, so a slow start that has been overtaken is thrown away
    private var generation = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        val power = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "LocalStream::Streaming")
            .apply { setReferenceCounted(false) }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                // Every startForegroundService() call must be answered with startForeground()
                if (!enterForeground()) return START_NOT_STICKY
                if (server == null) startServer()
            }
            ACTION_RESTART -> {
                if (!enterForeground()) return START_NOT_STICKY
                closeServer()
                startServer()
            }
            else -> shutDown()
        }
        return START_NOT_STICKY
    }

    private fun startServer() {
        val mine = ++generation
        val settings = AppState.settings.value
        _status.value = ServerStatus.Starting
        val created = StreamingHttpServer(
            requestedPort = settings.port,
            useHttps = settings.useHttps,
            sessions = AppState.sessions,
            openMedia = ::openMedia,
            rules = settings.accessRules,
            onLog = AppState::log,
            onActivity = ::keepAwake
        )
        thread(name = "stream-start") {
            val failure = runCatching { created.start() }.exceptionOrNull()
            main.post {
                when {
                    mine != generation -> created.stop()
                    failure != null -> {
                        Log.e(TAG, "Could not start the server", failure)
                        val message = "Could not open port ${settings.port}: ${failure.message}"
                        AppState.log(message)
                        _status.value = ServerStatus.Failed(message)
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        stopSelf()
                    }
                    else -> {
                        server = created
                        created.updateFiles(AppState.files.value)
                        // Settings may have changed while the certificate was being made
                        created.updateRules(AppState.settings.value.accessRules)
                        _status.value = ServerStatus.Running(settings.useHttps, created.port)
                        notificationManager().notify(NOTIFICATION_ID, buildNotification())
                    }
                }
            }
        }
    }

    private fun openMedia(file: MediaFile): OpenedMedia? {
        val uri = file.uri ?: return null
        val descriptor = contentResolver.openFileDescriptor(uri, "r") ?: return null
        val length = if (descriptor.statSize > 0) descriptor.statSize else file.size
        return OpenedMedia(length, FileInputStream(descriptor.fileDescriptor), descriptor)
    }

    /** Keeps the phone awake while a laptop is being served, and for a minute afterwards. */
    private fun keepAwake(activeRequests: Int) {
        wakeLock?.acquire(if (activeRequests > 0) 6 * 60 * 60 * 1000L else 60_000L)
    }

    private fun closeServer() {
        generation++
        server?.stop()
        server = null
        wakeLock?.let { if (it.isHeld) it.release() }
    }

    private fun shutDown() {
        closeServer()
        _status.value = ServerStatus.Stopped
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        closeServer()
        if (_status.value !is ServerStatus.Failed) _status.value = ServerStatus.Stopped
        super.onDestroy()
    }

    private fun enterForeground(): Boolean = try {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            // Serving another device over the network; unlike "data sync" it has no daily time limit
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        true
    } catch (e: Exception) {
        Log.w(TAG, "startForeground failed", e)
        _status.value = ServerStatus.Failed("Android would not let the server run: ${e.message}")
        stopSelf()
        false
    }

    private fun buildNotification(): Notification {
        val settings = AppState.settings.value
        val running = server
        val title: String
        val text: String
        if (running == null) {
            title = "Starting server…"
            text = "Preparing the connection"
        } else {
            val scheme = if (running.useHttps) "https" else "http"
            title = "Server running (${scheme.uppercase()})"
            val access = if (settings.pinAuthEnabled) "PIN ${settings.pin}" else "paired devices only"
            text = "$scheme://${NetworkUtils.getPrimaryIpAddress()}:${running.port} · $access"
        }
        val openApp = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stop = PendingIntent.getService(
            this, 1, Intent(this, StreamingService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_stream)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(openApp)
            .addAction(R.drawable.ic_stat_stream, "Stop", stop)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
    }

    private fun notificationManager() = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, "Streaming server", NotificationManager.IMPORTANCE_LOW)
                .apply { description = "Shows that the server is running" }
            notificationManager().createNotificationChannel(channel)
        }
    }
}
