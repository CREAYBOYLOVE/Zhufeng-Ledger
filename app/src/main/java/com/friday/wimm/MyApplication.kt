// Adapted from WhereIsMyMoney (Friday, Apache-2.0) for a single local ledger.
package com.friday.wimm

import android.app.Application
import android.content.Context
import android.os.SystemClock
import android.os.Handler
import android.os.Looper
import com.friday.wimm.data.database.DatabaseHelper
import com.friday.wimm.data.model.Transaction
import com.friday.wimm.data.model.money
import com.friday.wimm.service.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.concurrent.Executors

internal fun Transaction.paymentFeedback():String? {
    if (income || source !in listOf("微信","支付宝") || dataSource !in listOf("通知","页面","页面+通知")) return null
    val shop=merchant.trim().replace(Regex("""\s+""")," ").ifBlank { "其他" }
    return "$source 已记账 ¥${money(amount)}\n$shop"
}

class MyApplication : Application() {
    val db by lazy { DatabaseHelper(this) }
    val prefs by lazy { getSharedPreferences("ledger", Context.MODE_PRIVATE) }
    val worker = CoroutineScope(SupervisorJob() + Executors.newSingleThreadExecutor().asCoroutineDispatcher())
    val rows = MutableStateFlow<List<Transaction>>(emptyList())
    val notifications = MutableStateFlow(false)
    var listenerDisconnectedAt = 0L
    var receiptUntil = 0L
    val pages = MutableStateFlow(false)
    val guard = MutableStateFlow(false)
    val error = MutableStateFlow("")
    internal val monitors=packages.associateWith { PaymentMonitor() }
    val diagnostics by lazy { MutableStateFlow(prefs.getString("diagnostics","").orEmpty()) }
    private val timer by lazy { Handler(Looper.getMainLooper()) }

    internal fun trace(pkg:String,step:String) {
        val platform=if (pkg==WX) "微信" else "支付宝"
        val time=java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("MM-dd HH:mm:ss"))
        val recent=("$time  $platform  $step\n"+diagnostics.value).trimEnd().lines().take(10).joinToString("\n")
        diagnostics.value=recent
        prefs.edit().putString("diagnostics",recent).apply()
    }
    internal fun expect(pkg:String,result:Boolean):Boolean {
        val monitor=monitors.getValue(pkg)
        val now=SystemClock.elapsedRealtime()
        val previous=monitor.until
        val fresh=monitor.begin(now,result)
        if (monitor.until!=previous) {
            if (fresh) trace(pkg,if (result) "等待付款结果" else "进入收银台")
            timer.removeCallbacksAndMessages(monitor)
            timer.postDelayed({
                if (monitor.check(SystemClock.elapsedRealtime())) {
                    trace(pkg,"未确认入账，请核对")
                    val name=if (pkg==WX) "微信" else "支付宝"
                    feedback("$name 未确认记账，请核对账单\n请勿重复付款")
                }
            },monitor,monitor.until-now)
        }
        return fresh
    }
    private fun recorded(t:Transaction,step:String) {
        if (t.income || t.dataSource=="截图") return
        val pkg=if (t.source=="微信") WX else ALI
        mainExecutor.execute {
            monitors.getValue(pkg).saved(SystemClock.elapsedRealtime())
            trace(pkg,step)
        }
    }
    override fun onCreate() {
        super.onCreate()
        worker.launch { refresh() }
    }
    fun refresh() { rows.value = db.getAllTransactions() }
    private fun feedback(message:String) {
        mainExecutor.execute { android.widget.Toast.makeText(this,message,android.widget.Toast.LENGTH_SHORT).show() }
    }
    fun capture(t: Transaction, image:Boolean=false) = worker.launch {
        try {
            if (t.dataSource=="截图") {
                if (rows.value.any { photoDuplicate(it,t) }) {
                    feedback("这笔已在账本中，没有重复记入")
                    return@launch
                }
                db.save(t)
                refresh()
                feedback("已按微信原付款时间补记一笔")
                return@launch
            }
            if (rows.value.any { (t.transactionNo!=null && it.transactionNo==t.transactionNo) ||
                    (it.dataSource=="截图" && photoDuplicate(it,t)) }) {
                recorded(t,"已在账本中")
                return@launch
            }
            val old = rows.value.firstOrNull { samePayment(it, t) }
            val savedId = if (old == null) db.save(t)
            else {
                val merged = old.copy(
                    merchant = if (old.unknownMerchant && !t.unknownMerchant) t.merchant else old.merchant,
                    category = if (old.category == "其他") t.category else old.category,
                    dataSource = if (old.dataSource.contains(t.dataSource)) old.dataSource else "页面+通知",
                    transactionNo = old.transactionNo ?: t.transactionNo)
                if (merged == old) {
                    recorded(t,"已在账本中")
                    return@launch
                }
                db.save(merged)
            }
            refresh()
            recorded(t,when {
                old!=null -> "已合并重复记录"
                image -> "图像识别已记账"
                t.dataSource=="通知" -> "通知已记账"
                else -> "页面文字已记账"
            })
            if (old == null && !t.income) worker.launch {
                // A payment notification may arrive before the page supplies the merchant.
                if (t.unknownMerchant) delay(1500)
                rows.value.firstOrNull { it.id==savedId }?.paymentFeedback()?.let(::feedback)
            }
        } catch (_: Exception) {
            error.value = "自动记账未保存，请检查存储空间并手动补记"
            mainExecutor.execute { trace(if (t.source=="微信") WX else ALI,"保存失败，请检查存储") }
        }
    }
}
