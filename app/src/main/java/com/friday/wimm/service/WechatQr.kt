package com.friday.wimm.service

import com.friday.wimm.data.model.*
import java.time.LocalDateTime

internal const val WX_CODE_ENTRY="com.tencent.mm.plugin.offline.ui.WalletOfflineEntranceUI"
internal const val WX_FRAGMENT="com.tencent.mm.framework.app.UIPageFragmentActivity"
internal const val WX_CODE_RESULT="com.tencent.mm.plugin.lite.ui.WxaLiteAppLiteUI"

// The shared fragment shows a live code in one flow and a result in the other.
internal class WechatQr {
    private var until=0L
    private var codeUntil=0L
    private var scannedUntil=0L
    private var webUntil=0L
    private var scannedWeb=false
    fun reset() {
        until=0
        codeUntil=0
        scannedUntil=0
        webUntil=0
        scannedWeb=false
    }
    fun visit(cls:String, now:Long):Boolean {
        when(cls) {
            WX_CODE_ENTRY -> {
                reset()
                codeUntil=now+90000
            }
            WX_CODE_RESULT -> {
                val expected=now<codeUntil
                reset()
                return expected
            }
            "com.tencent.mm.plugin.remittance.ui.RemittanceAdapterUI",
            "com.tencent.mm.plugin.remittance.ui.RemittanceBusiUI",
            "com.tencent.mm.plugin.remittance.ui.RemittanceUI" -> {
                reset()
                until=now+90000
            }
            WX_FRAGMENT -> return now<until
            "com.tencent.mm.plugin.scanner.ui.BaseScanUI" -> {
                reset()
                scannedUntil=now+15000
            }
            "com.tencent.mm.plugin.webview.ui.tools.MMWebViewUI" -> {
                // A rapid switch can omit WalletBrandUI. Only arm after the scanner.
                if (scannedWeb && now<webUntil) return false
                val scanned=now<scannedUntil
                reset()
                scannedWeb=scanned
                if (scanned) webUntil=now+30000
            }
            "com.tencent.mm.plugin.wallet_index.ui.WalletBrandUI" -> {
                reset()
                webUntil=now+15000
            }
            "com.tencent.mm.plugin.lite.ui.WxaLiteAppTransparentLiteUI" -> {
                scannedWeb=false
                return now<webUntil
            }
            else -> reset()
        }
        return false
    }
}

private val history=Regex("目前状态|目前狀態|當前狀態|支付時間|全部賬單|目前状態|商家全稱|商家全称|当前状态|交易单号|支付时间|交易时间|交易详情|历史账单|交易记录|全部账单|收款方备注|订单编号")
internal fun isWeChatHistory(body:String) = history.containsMatchIn(body) || "二维码收款" in body
private val success=Regex("支付成功|付款成功|已成功支付|成功付款|支付已完成|支付完成|已向[^\n]{1,45}(?:支付|付款)")
private val amountLabel=Regex("""(订单|商品|支付|付款|实付|优惠|扣款)金[颜額]""")
internal fun parseQrResult(body:String):Transaction? {
    if (isWeChatHistory(body) || !success.containsMatchIn(body)) return null
    if (Regex("密码|付款中|待收款|请确认|未完成|未向|失败|取消|退款|未支付|未付款|未成功|尚未|未能|不成功").containsMatchIn(body)) return null
    val lines=splitPrice.replace(body.replace("．","."),".").lines().map { it.trim() }.filter { it.isNotEmpty() }
    val normalized=lines.mapIndexed { i,line ->
        when {
            line.matches(Regex("""[Yy]\s*\d{1,9}\.\d{2}""")) -> "¥"+line.drop(1).trim()
            line=="账单详情" && lines.contains("完成") -> ""
            line.matches(Regex("""\d{1,9}\.\d{2}""")) && lines.getOrNull(i-1) !in listOf("￥","¥") -> "¥$line"
            else -> amountLabel.replace(line.replace("支付完成","支付成功"),"$1金额")
        }
    }.joinToString("\n")
    return parsePayment(WX,"",normalized,true)?.takeUnless { it.income }
}

// Only for an explicit request to recover one WeChat payment. Never use the current time.
internal fun parseQrReceipt(body:String):Transaction? {
    val text=body.replace(Regex("""[ \t]"""),"").replace("給","给").replace("時間","时间")
        .replace(Regex("(目前|当前|當前)[状狀][态態]"),"当前状态")
    if ("支付成功" !in text || Regex("退款|失败|关闭|取消|未支付|未成功|待支付|支付中|尚未").containsMatchIn(text)) return null
    val bill=wechatBreakdown.replace(text,"\n")
    val price=Regex("""(?m)^[-−－一–—](\d{1,9})[.．](\d{2})$""").findAll(bill).singleOrNull() ?: return null
    val header=bill.take(price.range.first).trimEnd().substringAfterLast('\n')
    val qrName=Regex("""扫二维码付款[-一—–－]?给([^\n]{1,55})""").matchEntire(header)?.groupValues?.get(1)
    val labels="当前状态" in text && "支付时间" in text
    // Faint time labels can be misread. Require the status, merchant field and a unique timestamp.
    val merchantBill=Regex("""当前状态[：:]?\s*支付成功""").containsMatchIn(text) &&
        Regex("商[家户戶]全[称稱]").containsMatchIn(text)
    if (!labels && !merchantBill && !(qrName!=null && "二维码收款" in text) &&
        !("全部账单" in text && Regex("交易单号|商户单号|支付方式|商品").containsMatchIn(text))) return null
    val merchant=qrName ?: header.takeIf {
        it.length in 2..64 && it.any(Char::isLetter) &&
            !Regex("全部账单|交易详情|微信支付|转账|红包|退款|支付成功|收款|付款码").containsMatchIn(it)
    } ?: return null
    val cents=price.groupValues[1].toLong()*100+price.groupValues[2].toLong()
    if (cents==0L) return null
    val date=Regex("""20\d\d[/\-]\d\d[/\-]\d\d\s*\d\d:\d\d:\d\d""").findAll(text).singleOrNull()?.value?.replace('/','-') ?: return null
    val paid=date.take(10)+" "+date.takeLast(8)
    if (runCatching { LocalDateTime.parse(paid,stamp) }.getOrNull()?.isAfter(LocalDateTime.now()) != false) return null
    return Transaction(amount=cents,merchant=merchant,source="微信",category=shopCategory(merchant),
        timestamp=paid,dataSource="截图",transactionNo="wxqr:$paid:$cents")
}
