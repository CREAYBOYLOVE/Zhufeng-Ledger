// Adapted from WhereIsMyMoney (Friday, Apache-2.0) for a single local ledger.
package com.friday.wimm

import android.app.Application
import android.content.Context
import com.friday.wimm.data.database.DatabaseHelper
import com.friday.wimm.data.model.Transaction
import com.friday.wimm.data.model.money
import com.friday.wimm.service.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.concurrent.Executors

internal fun Transaction.paymentFeedback():String? {
    if (income || source !in listOf("微信","支付宝") || dataSource !in listOf("通知","页面","页面+通知")) return null
    val shop=merchant.trim().replace(Regex("""\s+""")," ").ifBlank { "商家未识别" }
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
    override fun onCreate() {
        super.onCreate()
        worker.launch { refresh() }
    }
    fun refresh() { rows.value = db.getAllTransactions() }
    private fun feedback(message:String) {
        mainExecutor.execute { android.widget.Toast.makeText(this,message,android.widget.Toast.LENGTH_SHORT).show() }
    }
    fun capture(t: Transaction) = worker.launch {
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
            if (t.transactionNo != null && rows.value.any { it.transactionNo == t.transactionNo }) return@launch
            if (rows.value.any { it.dataSource=="截图" && photoDuplicate(it,t) }) return@launch
            val old = rows.value.firstOrNull { samePayment(it, t) }
            val savedId = if (old == null) db.save(t)
            else {
                val merged = old.copy(
                    merchant = old.merchant.ifBlank { t.merchant },
                    category = if (old.category == "其他") t.category else old.category,
                    dataSource = if (old.dataSource.contains(t.dataSource)) old.dataSource else "页面+通知",
                    transactionNo = old.transactionNo ?: t.transactionNo)
                if (merged == old) return@launch
                db.save(merged)
            }
            refresh()
            if (old == null && !t.income) worker.launch {
                // A payment notification may arrive before the page supplies the merchant.
                if (t.merchant.isBlank()) delay(1500)
                rows.value.firstOrNull { it.id==savedId }?.paymentFeedback()?.let(::feedback)
            }
        } catch (_: Exception) { error.value = "自动记账未保存，请检查存储空间并手动补记" }
    }
}
