package com.friday.wimm

import com.friday.wimm.data.model.*
import java.time.LocalDateTime
import java.time.Duration

// 小乖往往只有日期、金额和备注，无法用零点时间判断是否另一笔。
fun photoDuplicate(a: Transaction, b: Transaction): Boolean {
    if (a.transactionNo != null && a.transactionNo == b.transactionNo) return true
    if (a.amount != b.amount || a.type != b.type || a.day != b.day) return false
    if (a.source == "小乖" || b.source == "小乖") return true
    if (a.source != b.source && a.source != "手记" && b.source != "手记") return false
    val shopA = a.merchant.filter { it.isLetterOrDigit() }
    val shopB = b.merchant.filter { it.isLetterOrDigit() }
    val sameShop = shopA.contains(shopB,true) || shopB.contains(shopA,true)
    if (a.source=="手记" || b.source=="手记") return sameShop
    if (a.timestamp.take(16) == b.timestamp.take(16)) return true
    if (a.dataSource=="截图" && b.dataSource=="截图") return false
    return (sameShop || a.unknownMerchant || b.unknownMerchant) && kotlin.math.abs(Duration.between(LocalDateTime.parse(a.timestamp,stamp),
        LocalDateTime.parse(b.timestamp,stamp)).seconds) <= 120
}

fun newPhotoRows(candidates:List<Transaction>, existing:List<Transaction>): List<Transaction> {
    val fresh = mutableListOf<Transaction>()
    for (t in candidates) {
        if (existing.none { photoDuplicate(it,t) } && fresh.none { photoDuplicate(it,t) }) fresh.add(t)
    }
    return fresh
}
