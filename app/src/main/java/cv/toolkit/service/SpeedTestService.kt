package cv.toolkit.service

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
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import cv.toolkit.MainActivity
import cv.toolkit.R
import cv.toolkit.network.SpeedDirection
import cv.toolkit.network.SpeedState
import cv.toolkit.network.SpeedTest
import cv.toolkit.network.TestTarget
import cv.toolkit.network.speedFigure
import cv.toolkit.screens.formatByteSize
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Keeps the speed test going, with its figures in a notification, while the app is in the background. */
class SpeedTestService : Service() {
    private val scope = CoroutineScope(Dispatchers.Main.immediate + SupervisorJob())

    companion object {
        private const val CHANNEL_ID = "speed_test_channel"
        private const val NOTIFICATION_ID = 1
        private const val ACTION_START = "START"
        private const val ACTION_STOP = "STOP"
        private const val EXTRA_NAME = "name"
        private const val EXTRA_URL = "url"
        private const val EXTRA_USER_AGENT = "user_agent"
        private const val EXTRA_UPLOAD = "upload"
        private const val EXTRA_THREAD_COUNT = "thread_count"

        fun start(context: Context, target: TestTarget, direction: SpeedDirection, threads: Int) {
            val intent = Intent(context, SpeedTestService::class.java)
                .setAction(ACTION_START)
                .putExtra(EXTRA_NAME, target.name)
                .putExtra(EXTRA_URL, target.url)
                .putExtra(EXTRA_USER_AGENT, target.userAgent)
                .putExtra(EXTRA_UPLOAD, direction == SpeedDirection.UPLOAD)
                .putExtra(EXTRA_THREAD_COUNT, threads)
            ContextCompat.startForegroundService(context, intent)
        }
    }

    override fun onCreate() {
        super.onCreate()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, "Speed Test", NotificationManager.IMPORTANCE_LOW)
            notifications().createNotificationChannel(channel)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                // Android closes the app when a started foreground service does not show itself at once.
                val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
                ServiceCompat.startForeground(this, NOTIFICATION_ID, notification(SpeedState()), type)
                startTest(
                    target = TestTarget(
                        name = intent.getStringExtra(EXTRA_NAME).orEmpty(),
                        url = intent.getStringExtra(EXTRA_URL).orEmpty(),
                        userAgent = intent.getStringExtra(EXTRA_USER_AGENT).orEmpty(),
                    ),
                    direction = if (intent.getBooleanExtra(EXTRA_UPLOAD, false)) SpeedDirection.UPLOAD else SpeedDirection.DOWNLOAD,
                    threads = intent.getIntExtra(EXTRA_THREAD_COUNT, 6),
                )
            }
            ACTION_STOP -> {
                SpeedTest.stop()
                // The notification can outlive the test when Android has restarted the app.
                if (!SpeedTest.state.value.running) finish()
            }
        }
        return START_NOT_STICKY
    }

    private fun startTest(target: TestTarget, direction: SpeedDirection, threads: Int) {
        if (SpeedTest.state.value.running) return
        scope.launch {
            val updates = launch {
                while (isActive) {
                    delay(1_000)
                    notifications().notify(NOTIFICATION_ID, notification(SpeedTest.state.value))
                }
            }
            SpeedTest.run(target, direction, threads)
            updates.cancel()
            finish()
        }
    }

    private fun finish() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    /** Android 15 allows six hours a day in the background and closes apps that ignore the end of it. */
    override fun onTimeout(startId: Int, fgsType: Int) {
        SpeedTest.stop()
        finish()
    }

    private fun notifications(): NotificationManager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager

    private fun notification(state: SpeedState): Notification {
        val stop = Intent(this, SpeedTestService::class.java).setAction(ACTION_STOP)
        val open = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("${state.direction.label} ${speedFigure(state.currentMbps)} Mbps")
            .setContentText("Average ${speedFigure(state.averageMbps)} Mbps, ${formatByteSize(state.bytes)} used")
            .setSmallIcon(R.drawable.ic_stat_name)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(PendingIntent.getActivity(this, 0, open, PendingIntent.FLAG_IMMUTABLE))
            .addAction(0, "Stop", PendingIntent.getService(this, 0, stop, PendingIntent.FLAG_IMMUTABLE))
            .build()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
