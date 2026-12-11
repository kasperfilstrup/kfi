package app.shufflefit

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.ServiceCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlin.math.ceil

/** Foreground service: keeps the timer and cue sounds running with the screen off or the phone in a pocket. */
class WorkoutService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var wake: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_TOGGLE -> WorkoutEngine.togglePause()
            ACTION_STOP -> WorkoutEngine.stop()
            else -> startWorkout()
        }
        return START_NOT_STICKY
    }

    private fun startWorkout() {
        val pending = WorkoutEngine.pending
        if (pending == null) {
            stopSelf()
            return
        }
        WorkoutEngine.pending = null
        ensureChannel()
        ServiceCompat.startForeground(
            this, NOTIF_ID, buildNotification("KFi - Shuffle Fitness", "Starting…", false),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
        )
        val pm = getSystemService(POWER_SERVICE) as PowerManager
        wake = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "shufflefit:workout").apply {
            setReferenceCounted(false)
            acquire(3 * 60 * 60 * 1000L)
        }
        val runner = Runner(applicationContext, pending.first, pending.second, scope) {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
        WorkoutEngine.runner = runner
        runner.begin(WorkoutEngine.pendingStart)

        scope.launch {
            WorkoutEngine.state.filterNotNull()
                .map { Triple(it.index, ceil(it.remaining).toInt(), it.paused) }
                .distinctUntilChanged()
                .collect { updateNotification() }
        }
    }

    private fun updateNotification() {
        val run = WorkoutEngine.state.value ?: return
        if (run.finished) return
        val st = run.step
        val title = if (st.kind == Kind.WORK) st.exercise.name else "Up next: ${st.exercise.name}"
        val text = (if (run.paused) "Paused · " else "") + fmt(run.remaining) + " · " + Planner.phaseName[st.phase]
        getSystemService(NotificationManager::class.java).notify(NOTIF_ID, buildNotification(title, text, run.paused))
    }

    private fun ensureChannel() {
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Workout", NotificationManager.IMPORTANCE_LOW))
        }
    }

    private fun buildNotification(title: String, text: String, paused: Boolean): Notification {
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        fun action(label: String, act: String): Notification.Action = Notification.Action.Builder(
            Icon.createWithResource(this, R.drawable.ic_stat), label,
            PendingIntent.getService(this, act.hashCode(), Intent(this, WorkoutService::class.java).setAction(act), PendingIntent.FLAG_IMMUTABLE),
        ).build()
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_WORKOUT)
            .addAction(action(if (paused) "Resume" else "Pause", ACTION_TOGGLE))
            .addAction(action("End", ACTION_STOP))
            .build()
    }

    override fun onDestroy() {
        WorkoutEngine.runner?.release()
        scope.cancel()
        wake?.takeIf { it.isHeld }?.release()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "workout"
        private const val NOTIF_ID = 42
        const val ACTION_TOGGLE = "app.shufflefit.TOGGLE"
        const val ACTION_STOP = "app.shufflefit.STOP"
    }
}
