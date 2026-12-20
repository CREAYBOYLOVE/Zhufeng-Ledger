package com.friday.wimm.service

import com.friday.wimm.data.model.*
import java.time.LocalDateTime

// WeChat also uses this activity outside payments. Require the preceding QR cashier.
internal class WechatQr {
    private var until=0L
    fun visit(cls:String, now:Long):Boolean {
        when(cls) {
            "com.tencent.mm.plugin.remittance.ui.RemittanceAdapterUI",
            "com.tencent.mm.plugin.remittance.ui.RemittanceBusiUI",
            "com.tencent.mm.plugin.remittance.ui.RemittanceUI" -> until=now+90000
            "com.tencent.mm.framework.app.UIPageFragmentActivity" -> return now<until
            else -> until=0
        }
        return false
    }
}

private val history=Regex("当前状态|交易单号|支付时间|交易时间|交易详情|历史账单|交易记录|全部账单|收款方备注|订单编号")
internal fun isWeChatHistory(body:String) = history.containsMatchIn(body) || "二维码收款" in body
private val success=Regex("支付成功|付款成功|已成功支付|成功付款|支付已完成|支付完成|已向[^\n]{1,45}(?:支付|付款)")
internal fun parseQrResult(body:String):Transaction? {
    if (isWeChatHistory(body) || !success.containsMatchIn(body)) return null
    if (Regex("密码|付款中|待收款|请确认|未完成|未向|失败|取消|退款|未支付|未付款|未成功|尚未|未能|不成功").containsMatchIn(body)) return null
    val lines=body.replace("．",".").lines().map { it.trim() }.filter { it.isNotEmpty() }
    val normalized=lines.mapIndexed { i,line ->
        when {
            line.matches(Regex("""[Yy]\s*\d{1,9}\.\d{2}""")) -> "¥"+line.drop(1).trim()
            line=="账单详情" && lines.contains("完成") -> ""
            line.matches(Regex("""\d{1,9}\.\d{2}""")) && lines.getOrNull(i-1) !in listOf("￥","¥") -> "¥$line"
            else -> line.replace("支付完成","支付成功")
        }
    }.joinToString("\n")
    return parsePayment(WX,"",normalized,true)?.takeUnless { it.income }
}

// Only for an explicit request to recover one QR payment. Never use the current time.
internal fun parseQrReceipt(body:String):Transaction? {
    val text=body.replace("給","给").replace("時間","时间").replace("當前狀態","当前状态").replace(Regex("[ \\t]"),"")
    if (("二维码收款" !in text && ("当前状态" !in text || "支付时间" !in text)) || "支付成功" !in text ||
        Regex("退款|失败|关闭|取消").containsMatchIn(text)) return null
    val merchant=Regex("""扫二维码付款[-一—–－]?给([^\n]{1,55})""").find(text)?.groupValues?.get(1) ?: return null
    val price=Regex("""(?m)^[-−－一–—](\d{1,9})[.．](\d{2})$""").findAll(text).singleOrNull() ?: return null
    val cents=price.groupValues[1].toLong()*100+price.groupValues[2].toLong()
    if (cents==0L) return null
    val date=Regex("""20\d\d[/\-]\d\d[/\-]\d\d\s*\d\d:\d\d:\d\d""").find(text)?.value?.replace('/','-') ?: return null
    val paid=date.take(10)+" "+date.takeLast(8)
    if (runCatching { LocalDateTime.parse(paid,stamp) }.getOrNull()?.isAfter(LocalDateTime.now()) != false) return null
    return Transaction(amount=cents,merchant=merchant,source="微信",category=shopCategory(merchant),
        timestamp=paid,dataSource="截图",transactionNo="wxqr:$paid:$cents")
}
