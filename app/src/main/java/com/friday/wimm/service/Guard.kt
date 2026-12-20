package com.friday.wimm.service

import android.app.*
import android.content.*
import android.os.Build
import android.os.IBinder
import android.service.notification.NotificationListenerService
import com.friday.wimm.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.combine

class Guard : Service() {
    companion object { const val STATUS_ID = 7 }
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private val app get() = application as MyApplication
    private fun status() : Notification {
        val text = listOf("通知" to app.notifications.value, "成功页" to app.pages.value)
            .joinToString("  ·  ") { it.first + if (it.second) "已连接" else "未连接" }
        return Notification.Builder(this, "monitor").setSmallIcon(R.drawable.status_wind)
            .setContentTitle(getString(R.string.app_name)+" · 后台运行中").setContentText(text)
            .apply {
                if (Build.VERSION.SDK_INT >= 31) setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
            }
            .setOngoing(true).setOnlyAlertOnce(true).setShowWhen(false)
            .setContentIntent(PendingIntent.getActivity(this, 1, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
            .build()
    }
    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("monitor","后台运行",NotificationManager.IMPORTANCE_LOW))
        scope.launch { combine(app.notifications,app.pages) { a,b -> a to b }.collect {
            if (app.guard.value) nm.notify(STATUS_ID,status())
        } }
        scope.launch {
            // Give Android a chance to restore the listener before requesting a bind.
            delay(3000)
            val listener = ComponentName(this@Guard,PaymentNotificationListener::class.java)
            if (!app.notifications.value && nm.isNotificationListenerAccessGranted(listener)) {
                runCatching { NotificationListenerService.requestRebind(listener) }
            }
        }
    }
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!app.prefs.getBoolean("guard",false)) { stopSelf(); return START_NOT_STICKY }
        startForeground(STATUS_ID,status())
        app.guard.value = true
        return START_STICKY
    }
    override fun onBind(intent: Intent?) : IBinder? = null
    override fun onDestroy() {
        scope.cancel()
        app.guard.value = false
        super.onDestroy()
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as MyApplication
        if ((intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED)
            && app.prefs.getBoolean("guard",false) && !app.guard.value) {
            runCatching { context.startForegroundService(Intent(context, Guard::class.java)) }
        }
    }
}
