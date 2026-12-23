package com.yanglinkui.bochoy.grinder.session

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.yanglinkui.bochoy.grinder.MainActivity
import com.yanglinkui.bochoy.grinder.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.Instant

/** Foreground service for active commands, grinding, recovery, and multi-step countdowns. */
class GrindSessionService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var requestJob: Job? = null
    private var sessionJob: Job? = null
    private var tickerJob: Job? = null
    private var currentRequest: SessionRequest? = null
    private var latestState: GrindSessionCoordinator.State? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
        // A short Sending phase can be stopped before onStartCommand. Fulfil the foreground
        // contract before observing that queued stop, even if the request has already cleared.
        renderNotification()
        requestJob = serviceScope.launch {
            requests.collect { request ->
                sessionJob?.cancel()
                tickerJob?.cancel()
                currentRequest = request
                latestState = null
                if (request == null) {
                    stopSelf()
                    return@collect
                }
                sessionJob = launch {
                    request.coordinator.state.collect { state ->
                        latestState = state
                        renderNotification()
                    }
                }
                tickerJob = launch {
                    while (isActive) {
                        delay(1_000)
                        if (latestState?.phase is GrindSessionCoordinator.Phase.Grinding) {
                            renderNotification()
                        }
                    }
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        renderNotification()
        if (requests.value == null) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onDestroy() {
        requestJob?.cancel()
        sessionJob?.cancel()
        tickerJob?.cancel()
        serviceScope.cancel()
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    private fun renderNotification() {
        val request = currentRequest ?: requests.value
        val notification = buildNotification(request, latestState ?: request?.coordinator?.state?.value)
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE,
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        }.onFailure { error ->
            // A service/permission failure must never issue a motor command.
            android.util.Log.e("GrindSessionService", "Unable to render session foreground service", error)
            stopSelf()
        }
    }

    private fun buildNotification(
        request: SessionRequest?,
        state: GrindSessionCoordinator.State?,
    ): Notification {
        val phase = state?.phase
        val run = state?.multiStepRun
        val step = run?.let {
            getString(R.string.multi_step_progress, it.currentStepIndex + 1, it.plan.steps.size)
        }
        val status = when (phase) {
            null -> null
            is GrindSessionCoordinator.Phase.Grinding -> {
                val elapsed = SessionElapsed.seconds(phase.startedAt, Instant.now())
                getString(R.string.state_grinding) + " · " + elapsed + " " +
                    getString(R.string.session_elapsed)
            }
            GrindSessionCoordinator.Phase.Sending -> getString(R.string.params_sending)
            else -> getString(R.string.ready_title)
        }
        val text = listOfNotNull(step, status).joinToString(" · ")
        val contentIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_grinder)
            .setContentTitle(request?.deviceName?.ifBlank { null } ?: getString(R.string.app_name))
            .setContentText(text)
            .setContentIntent(contentIntent)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .build()
    }

    private fun createChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.app_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            setShowBadge(false)
            lockscreenVisibility = Notification.VISIBILITY_PRIVATE
        }
        manager.createNotificationChannel(channel)
    }

    data class SessionRequest(
        val coordinator: GrindSessionCoordinator,
        val deviceName: String,
    )

    companion object {
        private const val CHANNEL_ID = "active_grind_session"
        private const val NOTIFICATION_ID = 41
        private val requests = MutableStateFlow<SessionRequest?>(null)

        fun sync(context: Context, coordinator: GrindSessionCoordinator, deviceName: String) {
            requests.value = SessionRequest(coordinator, deviceName)
            val intent = Intent(context, GrindSessionService::class.java)
            runCatching { ContextCompat.startForegroundService(context, intent) }
                .onFailure { error ->
                    android.util.Log.e("GrindSessionService", "Unable to start session service", error)
                }
        }

        fun stop(context: Context) {
            requests.value = null
            context.stopService(Intent(context, GrindSessionService::class.java))
        }

        internal fun requiresForeground(state: GrindSessionCoordinator.State): Boolean =
            SessionForegroundPolicy.requiresForeground(state)
    }
}
