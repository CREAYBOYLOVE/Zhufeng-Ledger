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

internal fun parseResult(pkg:String,body:String,receipt:Boolean,codeResult:Boolean=false):Transaction? {
    if (pkg==WX && receipt) return parseQrReceipt(body)
    val text=normalizeStatus(body)
    if (sensitiveText.containsMatchIn(text) || cancelled.containsMatchIn(text)) return null
    if (pkg==WX && codeResult) return parseQrResult(text)
    return when (pkg) {
        ALI -> {
            if (codeResult && !codeResultVisible(text)) return null
            val result=if (codeResult) text.replace("交易成功","支付成功") else text
            parsePayment(ALI,"",result,true)?.takeUnless { codeResult && it.income }
        }
        WX -> if (Regex("收款成功|转账成功").containsMatchIn(text) && !isWeChatHistory(text))
            parsePayment(WX,"",text,true) else parseQrResult(text)
        else -> null
    }
}

// Alternate sizes on WeChat when a frame is inconclusive. Keep receipts at native size.
internal fun paymentImageText(bitmap:Bitmap,compact:Boolean,codeResult:Boolean=false):String {
    val width=if (codeResult) 840 else 800
    val input=if (compact && bitmap.width>width) {
        Bitmap.createScaledBitmap(bitmap,width,bitmap.height*width/bitmap.width,true).also { bitmap.recycle() }
    } else bitmap
    return recognizeLines(input).joinToString("\n") { it.text.trim() }
}

class PaymentAccessibilityService : AccessibilityService() {
    private val app get() = application as MyApplication
    private val handler = Handler(Looper.getMainLooper())
    private val qr = WechatQr()
    private val alipay = AlipayFlow()
    private var resultWindow = -1
    private var resultUntil = 0L
    private var recovering = false
    private var reading = false
    private var nextRead = 0L
    private var current = ""
    private var last = ""
    private var lastSeen = 0L
    private var windowId = -1
    private var windowClass = ""
    private var windowPackage = ""
    private var pollingUntil = 0L
    private var imageFailed = false
    private var compactFrame = true
    private var signalled = false
    private var checkoutSeen = false
    private val aliCashier get() = windowPackage==ALI && windowClass in aliCashiers
    override fun onServiceConnected() {
        super.onServiceConnected()
        app.pages.value = true
    }
    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        val pkg = event.packageName?.toString() ?: return
        if (pkg !in packages) return
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            val cls=event.className?.toString().orEmpty()
            if (cls.endsWith("Activity") || cls.endsWith("UI") || privateClass.containsMatchIn(cls) ||
                pkg==ALI && cls.substringBefore('$').endsWith("Activity") ||
                resultClass.containsMatchIn(cls) || containerClass.containsMatchIn(cls)) {
                val id=event.windowId
                val recovery=pkg==WX && cls.endsWith(".MMWebViewUI") && SystemClock.elapsedRealtime()<app.receiptUntil
                if (recovery || windowId!=id || cls!=windowClass || pkg!=windowPackage) {
                    // A state event can arrive before the previous root is replaced.
                    // The code entry can be gone by the first root lookup. Only use its class.
                    val aliTransition=pkg==ALI && (skipAlipayWindow(cls) || aliResultWindow(cls) ||
                        cls in aliCashiers || privateClass.containsMatchIn(cls))
                    if (!aliTransition && cls!=WX_CODE_ENTRY && cls!=WX_CODE_RESULT && id!=windowId && windowId>=0 && rootInActiveWindow?.windowId==windowId) {
                        handler.postDelayed({
                            if (windowId!=id && rootInActiveWindow?.windowId==id) {
                                openWindow(pkg,cls,id)
                                if (current==pkg) inspect(pkg)
                            }
                        },120)
                        return
                    }
                    openWindow(pkg,cls,id)
                }
            }
        }
        if (current==pkg && !handler.hasMessages(1)) schedule(pkg,70)
    }
    private fun openWindow(pkg:String,cls:String,id:Int) {
        handler.removeMessages(1)
        val now=SystemClock.elapsedRealtime()
        windowId=id
        windowClass=cls
        windowPackage=pkg
        current=""
        resultWindow=-1
        pollingUntil=0
        recovering=false
        signalled=false
        checkoutSeen=false
        imageFailed=false
        compactFrame=true
        val receipt=pkg==WX && cls.endsWith(".MMWebViewUI") && now<app.receiptUntil
        val scan=if (pkg==ALI) {
            qr.reset()
            alipay.visit(cls,now)
        } else {
            alipay.reset()
            qr.visit(cls,now)
        }
        if (privateClass.containsMatchIn(cls)) return
        if (pkg==ALI && skipAlipayWindow(cls)) {
            if (cls in aliCodeWindows || cls==ALI_SCANNER) last=""
            return
        }
        if (pkg==WX && (cls==WX_CODE_ENTRY || cls==WX_FRAGMENT && !scan)) return
        val codeResult=scan && (pkg==WX && cls==WX_CODE_RESULT || pkg==ALI && alipay.fromCode)
        val monitor=app.monitors.getValue(pkg)
        val cashier=cashierClass.containsMatchIn(cls) || pkg==ALI && cls in aliCashiers
        if (!receipt && !scan && !cashier && !watchText(cls,monitor.active(now))) return
        current=pkg
        if (receipt) {
            app.receiptUntil=0
            recovering=true
        } else if (cashier && !scan) {
            checkoutSeen=true
            if (app.expect(pkg,false)) last=""
            pollingUntil=monitor.until
        } else if (scan || resultClass.containsMatchIn(cls)) {
            // The scanner can open an unrelated mini app. It alone isn't a checkout.
            if (codeResult || monitor.active(now) || pkg==ALI || resultClass.containsMatchIn(cls)) {
                if (codeResult) {
                    last=""
                    app.trace(pkg,"付款码已跳转，检查结果")
                }
                if (pkg==ALI) when (cls) {
                    in aliCodeResults -> app.trace(pkg,"检查付款码结果")
                    ALI_SCAN_RESULT -> app.trace(pkg,"检查扫码付款结果")
                    ALI_NFC_RESULT -> app.trace(pkg,"检查碰一下结果")
                }
                app.expect(pkg,true)
                signalled=true
            }
            pollingUntil=now+RESULT_MS
        } else if (monitor.active(now)) {
            pollingUntil=minOf(monitor.until,now+RESULT_MS)
        } else if (paymentClass.containsMatchIn(cls)) {
            pollingUntil=now+RESULT_MS
        }
        if ((receipt || scan) && id>=0) {
            resultWindow=id
            resultUntil=now+if (receipt) 5500 else RESULT_MS
            pollingUntil=resultUntil
            nextRead=now+300
        }
    }
    private fun schedule(pkg:String,delay:Long) {
        handler.sendMessageDelayed(Message.obtain(handler, Runnable { inspect(pkg) }).apply { what = 1 },delay)
    }
    private fun inspect(pkg: String) {
        if (pkg != current) return
        val now = SystemClock.elapsedRealtime()
        val scan = resultWindow>=0 && now<=resultUntil
        if (resultWindow>=0 && !scan && (!aliCashier || now>=pollingUntil)) {
            if (recovering) android.widget.Toast.makeText(this,"未读到完整账单，请检查微信付款详情",android.widget.Toast.LENGTH_SHORT).show()
            resultWindow=-1
            current=""
            return
        }
        if (now<pollingUntil) schedule(pkg,if (pollingUntil-now>RESULT_MS) 850 else 420)
        val root = rootInActiveWindow
        if (root==null) {
            if (scan && !aliCashier) readWindow(pkg,now)
            return
        }
        if (root.packageName?.toString()!=pkg || root.windowId!=windowId) return
        val lines = mutableListOf<String>()
        var visited = 0
        var sensitive = false
        fun collect(n: AccessibilityNodeInfo, depth: Int) {
            if (n.isPassword || aliCashier && n.isEditable) sensitive=true
            if (++visited > 155 || depth > 20 || n.isEditable || n.isPassword) return
            if (n.isVisibleToUser) (n.text ?: n.contentDescription)?.toString()?.trim()?.takeIf { it.length in 1..180 }?.let(lines::add)
            for (i in 0 until n.childCount) {
                if (visited > 155) break
                n.getChild(i)?.let { collect(it, depth+1) }
            }
        }
        collect(root, 0)
        if (sensitive) return
        val body=normalizeStatus(lines.distinct().joinToString("\n"))
        if (sensitiveText.containsMatchIn(body)) return
        val inPlace=aliCashier && cashierResultVisible(windowClass,body)
        if (!recovering) {
            if (isWeChatHistory(body) || "历史订单" in body || "我的账单" in body) return
            if (cancelled.containsMatchIn(body)) {
                cancelPayment(pkg)
                return
            }
            val paid=inPlace || successText.containsMatchIn(body)
            if (!signalled && (paid || !checkoutSeen && progressText.containsMatchIn(body))) {
                checkoutSeen=true
                signalled=paid
                if (app.expect(pkg,paid) && !paid) last=""
                pollingUntil=if (paid) now+RESULT_MS else app.monitors.getValue(pkg).until
                if (!handler.hasMessages(1)) schedule(pkg,420)
            }
            if (progressText.containsMatchIn(body) || (pkg==ALI && alipayBlocked.containsMatchIn(body))) return
        }
        val result=parseResult(pkg,body,recovering,windowClass==WX_CODE_RESULT || aliCashier)
        if (result!=null) accept(pkg,result)
        else if (inPlace && resultWindow<0 && now<pollingUntil && windowId>=0 &&
            Build.VERSION.SDK_INT>=34 && app.prefs.getBoolean("aliImages",false)) {
            resultWindow=windowId
            resultUntil=minOf(pollingUntil,now+5000)
            nextRead=now
            app.trace(pkg,"收银台已显示成功，核对实付金额")
            readWindow(pkg,now)
        } else if (scan && (!aliCashier || inPlace || alipay.fromCode && codeResultVisible(body))) readWindow(pkg,now)
    }
    private fun cancelPayment(pkg:String) {
        if (app.monitors.getValue(pkg).stop()) app.trace(pkg,"付款取消或失败")
        onInterrupt()
    }
    private fun failedImage(pkg:String,window:Int) {
        reading=false
        if (window!=resultWindow || imageFailed) return
        imageFailed=true
        app.trace(pkg,"图像不可读，等待文字或通知")
    }
    private fun readWindow(pkg:String,now:Long) {
        val preference=if (pkg==ALI) "aliImages" else "qrImages"
        if (Build.VERSION.SDK_INT<34 || reading || now<nextRead || !app.prefs.getBoolean(preference,false)) return
        reading=true
        nextRead=now+750
        val window=resultWindow
        val deadline=resultUntil
        val receipt=recovering
        val codeResult=windowClass==WX_CODE_RESULT || aliCashier
        try {
            takeScreenshotOfWindow(window,mainExecutor,object:TakeScreenshotCallback {
                override fun onFailure(errorCode:Int) { failedImage(pkg,window) }
                override fun onSuccess(result:ScreenshotResult) {
                    val compact=pkg==WX && !receipt && compactFrame
                    if (window==resultWindow) compactFrame=!compactFrame
                    app.worker.launch(Dispatchers.IO) {
                        var aborted=false
                        val transaction=runCatching {
                            val bitmap=result.hardwareBuffer.use { buffer ->
                                val raw=Bitmap.wrapHardwareBuffer(buffer,result.colorSpace) ?: return@use null
                                try { raw.copy(Bitmap.Config.ARGB_8888,false) } finally { raw.recycle() }
                            } ?: return@runCatching null
                            val body=paymentImageText(bitmap,compact,codeResult)
                            aborted=!receipt && cancelled.containsMatchIn(body)
                            parseResult(pkg,body,receipt,codeResult)
                        }.getOrNull()
                        withContext(Dispatchers.Main) {
                            reading=false
                            if (aborted && window==resultWindow && deadline==resultUntil) cancelPayment(pkg)
                            // A completed frame may finish processing just after the user closes the page.
                            if (transaction!=null && deadline==resultUntil && app.prefs.getBoolean(preference,false)) {
                                if (window==resultWindow || !receipt) accept(pkg,transaction,true)
                            }
                        }
                    }
                }
            })
        } catch (_: SecurityException) { failedImage(pkg,window) }
    }
    private fun accept(pkg:String,t:Transaction,image:Boolean=false) {
        if (pkg==ALI) alipay.reset() else qr.reset()
        if (pkg==current) {
            handler.removeMessages(1)
            resultWindow=-1
            current=""
        }
        resultUntil=0
        if (t.dataSource!="截图") {
            val key=pageKey(pkg,t)
            val now=SystemClock.elapsedRealtime()
            if (last==key && now-lastSeen<90000) {
                app.monitors.getValue(pkg).stop()
                return
            }
            last=key
            lastSeen=now
        }
        app.capture(t,image)
    }
    override fun onInterrupt() {
        handler.removeCallbacksAndMessages(null)
        windowId=-1
        qr.reset()
        alipay.reset()
        resultUntil=0
        current=""
        resultWindow=-1
    }
    override fun onDestroy() {
        onInterrupt()
        app.pages.value = false
        super.onDestroy()
    }
}
