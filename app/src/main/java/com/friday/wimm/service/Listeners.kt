// Modified from PaymentNotificationListener and PaymentAccessibilityService.
// Copyright 2025 Friday, Apache-2.0. No notification logs or remote actions.
package com.friday.wimm.service

import android.accessibilityservice.AccessibilityService
import android.app.*
import android.content.*
import android.os.*
import android.graphics.Bitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.friday.wimm.*
import com.friday.wimm.data.model.stamp
import com.friday.wimm.data.model.Transaction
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
    private val qr = WechatQr()
    private var qrWindow = -1
    private var qrUntil = 0L
    private var recovering = false
    private var reading = false
    private var nextRead = 0L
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
            val known = resultClass.containsMatchIn(cls) || generic.containsMatchIn(cls)
            if (known || cls.startsWith("$pkg.") && (cls.endsWith("UI") || cls.endsWith("Activity"))) {
                // WeChat can send a delayed state change from the previous, covered window.
                if (qrWindow>=0 && qrWindow!=event.windowId && rootInActiveWindow?.windowId==qrWindow) return
                val now = SystemClock.elapsedRealtime()
                val receipt = pkg==WX && cls.endsWith(".MMWebViewUI") && now<app.receiptUntil
                val scan = qr.visit(cls,now)
                if ((receipt || scan) && event.windowId>=0) {
                    if (qrWindow!=event.windowId || receipt) {
                        recovering=receipt
                        if (receipt) app.receiptUntil=0
                        qrWindow=event.windowId
                        qrUntil=now+if(receipt) 5500 else 30000
                        nextRead=now+350
                    }
                    current=WX
                } else if (qrWindow!=event.windowId || qrWindow<0) {
                    qrWindow=-1
                    current = if (known) pkg else ""
                    if (current.isEmpty()) last = ""
                }
                handler.removeMessages(1)
            }
        }
        if (current == pkg && !handler.hasMessages(1)) schedule(pkg,110)
    }
    private fun schedule(pkg:String,delay:Long) {
        handler.sendMessageDelayed(Message.obtain(handler, Runnable { inspect(pkg) }).apply { what = 1 },delay)
    }
    private fun inspect(pkg: String) {
        if (pkg != current) return
        val now = SystemClock.elapsedRealtime()
        val scan = qrWindow>=0
        if (scan) {
            if (now>qrUntil) {
                if (recovering) android.widget.Toast.makeText(this,"未读到完整扫码单，请检查微信付款详情",android.widget.Toast.LENGTH_SHORT).show()
                current=""
                qrWindow=-1
                return
            }
            schedule(pkg,420)
        }
        val root = rootInActiveWindow
        if (root==null) {
            if (scan) readWindow(now)
            return
        }
        if (root.packageName?.toString()!=pkg || (scan && root.windowId!=qrWindow)) return
        val lines = mutableListOf<String>()
        var visited = 0
        var sensitive = false
        fun collect(n: AccessibilityNodeInfo, depth: Int) {
            if (n.isPassword) sensitive=true
            if (++visited > 155 || depth > 20 || n.isEditable || n.isPassword) return
            if (n.isVisibleToUser) (n.text ?: n.contentDescription)?.toString()?.trim()?.takeIf { it.length in 1..180 }?.let(lines::add)
            for (i in 0 until n.childCount) {
                if (visited > 155) break
                n.getChild(i)?.let { collect(it, depth+1) }
            }
        }
        collect(root, 0)
        if (scan && sensitive) return
        val body = lines.distinct().joinToString("\n")
        if (scan) {
            val result=if(recovering) parseQrReceipt(body) else parseQrResult(body)
            if (result!=null) accept(pkg,result)
            else if (!body.contains("密码") && !body.contains("验证码")) readWindow(now)
            return
        }
        if (pkg==WX && isWeChatHistory(body)) return
        if (!Regex("支付成功|付款成功|转账成功|收款成功|已成功支付|成功付款|支付已完成").containsMatchIn(body)) return
        val t = parsePayment(pkg, "", body, true) ?: return
        accept(pkg,t)
    }
    private fun readWindow(now:Long) {
        if (Build.VERSION.SDK_INT<34 || reading || now<nextRead || !app.prefs.getBoolean("qrImages",false)) return
        reading=true
        nextRead=now+750
        val window=qrWindow
        val deadline=qrUntil
        val receipt=recovering
        try {
            takeScreenshotOfWindow(window,mainExecutor,object:TakeScreenshotCallback {
                override fun onFailure(errorCode:Int) { reading=false }
                override fun onSuccess(result:ScreenshotResult) {
                    app.worker.launch(Dispatchers.IO) {
                        val transaction=runCatching {
                            val bitmap=result.hardwareBuffer.use { buffer ->
                                val raw=Bitmap.wrapHardwareBuffer(buffer,result.colorSpace) ?: return@use null
                                try { raw.copy(Bitmap.Config.ARGB_8888,false) } finally { raw.recycle() }
                            } ?: return@runCatching null
                            val body=recognizeLines(bitmap).joinToString("\n") { it.text.trim() }
                            if (receipt) parseQrReceipt(body) else parseQrResult(body)
                        }.getOrNull()
                        withContext(Dispatchers.Main) {
                            reading=false
                            // A completed frame may finish processing just after the user closes the page.
                            if (transaction!=null && deadline==qrUntil && app.prefs.getBoolean("qrImages",false)) {
                                if (window==qrWindow || !receipt) accept(WX,transaction)
                            }
                        }
                    }
                }
            })
        } catch (_: SecurityException) { reading=false }
    }
    private fun accept(pkg:String,t:Transaction) {
        if (qrWindow>=0) {
            qrUntil=0
            handler.removeMessages(1)
            qrWindow=-1
            current=""
            if (recovering) {
                app.capture(t)
                return
            }
        }
        val key = pageKey(pkg,t)
        val now = SystemClock.elapsedRealtime()
        if (last == key && now-lastSeen < 90000) return
        last = key
        lastSeen = now
        app.capture(t)
    }
    override fun onInterrupt() {
        handler.removeCallbacksAndMessages(null)
        qrUntil=0
        current=""
        qrWindow=-1
    }
    override fun onDestroy() {
        onInterrupt()
        app.pages.value = false
        super.onDestroy()
    }
}
