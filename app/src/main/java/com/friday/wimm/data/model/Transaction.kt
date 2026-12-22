// Copyright 2025 Friday, Apache-2.0. Adapted for integer cents and Xiaoguai fields.
package com.friday.wimm.data.model

import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

val stamp = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss").withResolverStyle(java.time.format.ResolverStyle.STRICT)
fun now() = LocalDateTime.now().format(stamp)
fun money(cents: Long) = java.math.BigDecimal.valueOf(cents, 2).toPlainString()

data class Transaction(
    val id: Long = 0,
    val amount: Long,
    val merchant: String = "",
    val category: String = "其他",
    val source: String = "手记",
    val timestamp: String = now(),
    val note: String = "",
    val type: String = "expense",
    val transactionNo: String? = null,
    val dataSource: String = "手动",
    val created: String = now(),
    val counted: Boolean = true
) {
    val income get() = type == "income"
    val unknownMerchant get() = merchant.isBlank() || (merchant=="其他" && dataSource in listOf("页面","通知","页面+通知"))
    val day get() = timestamp.take(10)
    fun fields() = listOf(timestamp, money(if (income) amount else -amount), category,
        if (income) "收入" else "支出", note, if (counted) "是" else "否", created, merchant, source, dataSource)
}
