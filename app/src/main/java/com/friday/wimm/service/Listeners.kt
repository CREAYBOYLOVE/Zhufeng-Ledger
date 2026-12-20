// Modified from PaymentNotificationListener and PaymentAccessibilityService.
// Copyright 2025 Friday, Apache-2.0. No notification logs or remote actions.
package com.friday.wimm.service

import android.accessibilityservice.AccessibilityService
import android.app.*
import android.content.*
import android.os.*
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.friday.wimm.*
import com.friday.wimm.data.model.stamp
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.launch

internal fun inRecoveryWindow(pkg:String,posted:Long,from:Long,until:Long) =
    pkg in packages && from>0 && until-from in 0L..120000L && posted in from..until

class PaymentNotificationListener : NotificationListenerService() {
    private val app get() = application as MyApplication
    override fun onListenerConnected() {
        super.onListenerConnected()
        app.notifications.value = true
        val connectedAt = System.currentTimeMillis()
        val disconnectedAt = app.listenerDisconnectedAt
        app.listenerDisconnectedAt = 0
        if (!app.prefs.getBoolean("guard",false)) return
        app.worker.launch {
            val since = if (disconnectedAt>0) disconnectedAt else lastSystemExit()
            if (since<=0 || connectedAt-since !in 0L..120000L || !app.notifications.value) return@launch
            val pending = runCatching { activeNotifications }.getOrNull() ?: return@launch
            pending.filter { inRecoveryWindow(it.packageName,it.postTime,since,connectedAt) }
                .sortedBy { it.postTime }.forEach { record(it) }
        }
    }
    private fun lastSystemExit(): Long {
        if (Build.VERSION.SDK_INT<30) return 0
        val exit = runCatching {
            getSystemService(ActivityManager::class.java).getHistoricalProcessExitReasons(packageName,0,1).firstOrNull()
        }.getOrNull() ?: return 0
        return when (exit.reason) {
            ApplicationExitInfo.REASON_OTHER, ApplicationExitInfo.REASON_LOW_MEMORY,
            ApplicationExitInfo.REASON_SIGNALED, ApplicationExitInfo.REASON_PACKAGE_UPDATED -> exit.timestamp
            else -> 0
        }
    }
    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        app.notifications.value = false
        app.listenerDisconnectedAt = System.currentTimeMillis()
        val component = ComponentName(this,javaClass)
        if (getSystemService(NotificationManager::class.java).isNotificationListenerAccessGranted(component)) {
            runCatching { requestRebind(component) }
        }
    }
    override fun onDestroy() {
        app.notifications.value = false
        super.onDestroy()
    }
    override fun onNotificationPosted(sbn: StatusBarNotification) = record(sbn)
    private fun record(sbn: StatusBarNotification) {
        val pkg = sbn.packageName
        if (pkg !in packages || sbn.notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        if (System.currentTimeMillis() - sbn.postTime > 120000) return
        val extras = sbn.notification.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val text = listOf(Notification.EXTRA_BIG_TEXT, Notification.EXTRA_TEXT, Notification.EXTRA_SUB_TEXT)
            .mapNotNull { extras.getCharSequence(it)?.toString() }.distinct().joinToString("\n").take(1500)
        val t = parsePayment(pkg, title, text) ?: return
        val posted = Instant.ofEpochMilli(sbn.postTime).atZone(ZoneId.systemDefault()).format(stamp)
        app.capture(t.copy(timestamp=posted,created=posted,transactionNo = "n-$pkg-" + sbn.id + "-" + sbn.postTime))
    }
}

class PaymentAccessibilityService : AccessibilityService() {
    private val app get() = application as MyApplication
    private val handler = Handler(Looper.getMainLooper())
    private var current = ""
    private var last = ""
    private var lastSeen = 0L
    private val resultClass = Regex("PayResult|PaySuccess|OrderPayResult|TransferResult|WalletOrderInfo|RemittanceResult|PayFinish|PayReceipt|CashierActivity|MspContainer|PayeeQR|TransResult",RegexOption.IGNORE_CASE)
    private val generic = Regex("H5Activity|H5Trans|Nebula|WebViewUI|AppBrandUI|AlipayResult|AlipayLogin|FlyBirdWindow|UCWebView|WalletMixOrder", RegexOption.IGNORE_CASE)
    override fun onServiceConnected() {
        super.onServiceConnected()
        app.pages.value = true
    }
    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        val pkg = event.packageName?.toString() ?: return
        if (pkg !in packages) return
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            val cls = event.className?.toString().orEmpty()
            if (!cls.startsWith("android.widget.") && !cls.startsWith("android.view.")) {
                current = if (resultClass.containsMatchIn(cls) || generic.containsMatchIn(cls)) pkg else ""
                if (current.isEmpty()) last = ""
            }
        }
        if (current != pkg || handler.hasMessages(1)) return
        handler.sendMessageDelayed(Message.obtain(handler, Runnable { inspect(pkg) }).apply { what = 1 }, 110)
    }
    private fun inspect(pkg: String) {
        if (pkg != current) return
        val root = rootInActiveWindow ?: return
        if (root.packageName?.toString() != pkg) return
        val lines = mutableListOf<String>()
        var visited = 0
        fun collect(n: AccessibilityNodeInfo, depth: Int) {
            if (++visited > 155 || depth > 20 || n.isEditable || n.isPassword) return
            if (n.isVisibleToUser) (n.text ?: n.contentDescription)?.toString()?.trim()?.takeIf { it.length in 1..180 }?.let(lines::add)
            for (i in 0 until n.childCount) {
                if (visited > 155) break
                n.getChild(i)?.let { collect(it, depth+1) }
            }
        }
        collect(root, 0)
        val body = lines.distinct().joinToString("\n")
        if (!Regex("支付成功|付款成功|转账成功|收款成功|已成功支付|成功付款|支付已完成").containsMatchIn(body)) return
        val t = parsePayment(pkg, "", body, true) ?: return
        val key = pageKey(pkg,t)
        val now = SystemClock.elapsedRealtime()
        if (last == key && now-lastSeen < 90000) return
        last = key
        lastSeen = now
        app.capture(t)
    }
    override fun onInterrupt() { handler.removeCallbacksAndMessages(null) }
    override fun onDestroy() {
        onInterrupt()
        app.pages.value = false
        super.onDestroy()
    }
}
