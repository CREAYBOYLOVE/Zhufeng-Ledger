package com.friday.wimm

import com.friday.wimm.data.model.*
import com.friday.wimm.service.shopCategory
import java.time.*
import kotlin.math.abs

// Coordinates are normalised to a page width of 1000.
data class BillLine(val text: String,val left:Int,val right:Int,val y:Int)

private val monthLabel = Regex("""^(20\d{2})\s*([/年])\s*(\d{1,2})(?:月|[^\d]|$)""")
private val price = Regex("""([+＋\-−一–—－])\s*[¥￥]?\s*((?:\d{1,3}(?:[,，]\d{3})+|\d{1,9})[.．]\d{2})$""")
private val clock = Regex("""([01]?\d|2[0-3])[:：]([0-5]\d)$""")
private val dayLabel = Regex("""^(\d{1,2})[/月.-](\d{1,2})日?$""")
private val exclude = Regex("自动转入|自動轉入|零钱充值|余额宝|理财转入|提现|信用卡还款|还款成功|内部转账|交易关闭|已关闭|已退款|全额退款|退款成功|已退回|支付失败|待付款|退款到账|重点关注|退款时间|转入余额")

private fun billDate(label:String, month:YearMonth, taken:LocalDate?): LocalDate? {
    val day = when(label) {
        "今天","今日" -> taken
        "昨天","昨日" -> taken?.minusDays(1)
        "前天" -> taken?.minusDays(2)
        else -> {
            val fields = dayLabel.matchEntire(label)?.groupValues ?: return null
            runCatching { LocalDate.of(month.year,fields[1].toInt(),fields[2].toInt()) }.getOrNull()
        }
    }
    return day?.takeIf { YearMonth.from(it)==month && !it.isAfter(LocalDate.now()) }
}

fun parseBillPhoto(lines:List<BillLine>, taken:LocalDate?, imageId:String):List<Transaction> {
    val header = lines.firstNotNullOfOrNull { line ->
        if (line.left>200) null else monthLabel.find(line.text.trim())?.let { line.y to it.groupValues }
    } ?: return emptyList()
    val values = header.second
    val month = runCatching { YearMonth.of(values[1].toInt(),values[3].toInt()) }.getOrNull() ?: return emptyList()
    val wx = values[2]=="/" || lines.any { it.y<header.first && it.text.contains("查找交易") }
    val source = if(wx) "微信" else "支付宝"
    val output = mutableListOf<Transaction>()
    val dates = lines.filter { it.left in 110..400 && it.y>header.first && clock.containsMatchIn(it.text.trim()) }
    val days = dates.map { billDate(it.text.trim().replace(clock,"").filterNot(Char::isWhitespace),month,taken) }
    for (line in lines) {
        if(line.y<header.first+45 || line.right<815) continue
        val match = price.find(line.text.trim()) ?: continue
        val inline = line.text.trim().take(match.range.first).trim()
        val merchant = if (inline.isNotEmpty() && line.left in 40..360) inline else
            lines.filter { it.left in 40..360 && it.right in 195 until line.right && abs(it.y-line.y)<=30 }
                .minByOrNull { abs(it.y-line.y) }?.text?.trim() ?: continue
        if (merchant.length !in 1..75 || merchant.none(Char::isLetterOrDigit)) continue
        val idx = dates.indexOfFirst { it.y-line.y in 32..175 }
        if (idx<0) continue
        val timeLine = dates[idx]
        val time = clock.find(timeLine.text.trim())!!.groupValues
        // Only recover an unreadable day when the bill rows on both sides agree.
        val day = days[idx] ?: days.take(idx).lastOrNull { it!=null }?.takeIf {
            it==days.drop(idx+1).firstOrNull { d -> d!=null } && timeLine.text.none { c -> c in "/月日-" }
        } ?: continue
        val whenPaid = day.atTime(time[1].toInt(),time[2].toInt())
        val detail = lines.filter { it.y>line.y+25 && it.y<timeLine.y-18 }.joinToString("") { it.text }
        if (exclude.containsMatchIn(merchant+detail)) continue
        val cents = match.groupValues[2].filter(Char::isDigit).toLongOrNull() ?: continue
        if (cents<=0) continue
        val income = match.groupValues[1] in listOf("+","＋")
        val category = when {
            income -> "收款"
            "餐" in detail || "美食" in detail -> "餐饮"
            "交通" in detail -> "交通"
            "文化" in detail || "娱乐" in detail -> "娱乐"
            "购物" in detail -> "购物"
            else -> shopCategory(merchant)
        }
        val type = if (income) "income" else "expense"
        val key = "photo:$imageId:$source:$type:$cents:" + timeLine.text.trim().replace(" ","")
        output.add(Transaction(amount=cents,merchant=merchant,category=category,source=source,
            timestamp=whenPaid.format(stamp),type=type,transactionNo=key,dataSource="截图"))
    }
    return output
}
