package com.friday.wimm.service

internal val aliCodeWindows=setOf(
    "com.alipay.mobile.onsitepay9.payer.OspTabHostActivity",
    "com.alipay.mobile.onsitepay.merge.OnsitepayActivity",
    "com.alipay.android.phone.offlinepay.ui.OfflinePayActivity",
    "com.alipay.mobile.onsitepay.xiaomi.XiaomiQuickpayActivity",
    "com.alipay.mobile.onsitepay.honorquickpay.HonorQuickpayActivity"
)
internal const val ALI_SCANNER="com.alipay.mobile.scan.as.main.MainCaptureActivity"
internal const val ALI_NFC_RESULT="com.alipay.android.phone.businesscommon.ucdp.nfc.activity.NResPageActivity"
internal const val ALI_SCAN_RESULT="com.alipay.mobile.payee.ui.PayeeQRPayerPayResultActivity"
internal val aliCodeResults=setOf(
    "com.alipay.mobile.onsitepay9.payer.PaySuccessActivity",
    "com.alipay.mobile.onsitepay9.payer.KoubeiPaySuccessActivity",
    "com.alipay.android.phone.offlinepay.ui.OPSuccessActivity"
)
internal val aliCashiers=setOf(
    "com.alipay.android.msp.ui.views.MspContainerActivity",
    "com.alipay.android.msp.ui.views.MspUniRenderActivity",
    "com.alipay.android.msp.ui.views.MspWebActivity"
)
internal fun skipAlipayWindow(cls:String)=cls in aliCodeWindows || cls==ALI_SCANNER ||
    cls=="com.alipay.mobile.payee.ui.PayeeQRActivity" || cls=="com.alipay.mobile.payee.ui.PayeeQRNewActivity"

internal fun aliResultWindow(cls:String)=cls==ALI_NFC_RESULT || cls==ALI_SCAN_RESULT ||
    cls in aliCodeResults || cls.substringAfterLast('.') in listOf("PayResultActivity","PaySuccessActivity","AlipayResultActivity","OrderPayResultActivity")

// Alipay uses the same web container for bills, mini programs and the return from checkout.
internal class AlipayFlow {
    private var codeUntil=0L
    var fromCode=false
        private set
    private var cashierUntil=0L
    private var verifying=false
    private var returnUntil=0L

    fun visit(cls:String, now:Long):Boolean {
        val inCheckout=now<cashierUntil
        fromCode=now<codeUntil && cls=="com.alipay.android.msp.ui.views.MspContainerActivity"
        codeUntil=0
        when {
            cls in aliCodeWindows -> {
                reset()
                codeUntil=now+90000
            }
            aliResultWindow(cls) -> {
                reset()
                return true
            }
            cls in aliCashiers -> {
                val returned=inCheckout && verifying
                cashierUntil=now+90000
                returnUntil=now+when {
                    returned -> 15000
                    cls.endsWith(".MspContainerActivity") -> 6000
                    else -> 0
                }
                verifying=false
                return fromCode || returned && cls.endsWith(".MspContainerActivity")
            }
            cls.startsWith("com.alipay.mobile.verifyidentity.") -> {
                verifying=inCheckout
                returnUntil=0L
            }
            cls=="com.alipay.mobile.nebulax.xriver.activity.XRiverActivity" ||
                cls=="com.flybird.app.FBAppWindowActivity" -> {
                val returned=now<returnUntil
                reset()
                return returned
            }
            else -> reset()
        }
        return false
    }

    fun reset() {
        codeUntil=0
        fromCode=false
        cashierUntil=0L
        returnUntil=0L
        verifying=false
    }
}

internal val alipayBlocked=Regex("展示付款码|出示付款码|付款码自动刷新|刷新付款码|付款码数字|请勿截屏|支付时间|交易时间|交易单号|交易记录|订单编号|订单详情|交易号|账单记录|历史订单|创建时间|支付流水|我的账单|全部账单|付款时间|退还|退款中|指纹|密码|验证码|请确认|待付款|待支付|未完成|失败|取消|未成功|未能|不成功")
private val paid=Regex("支付成功|付款成功|支付已完成|支付完成|已成功支付|成功付款|成功支付|扣款成功|消费成功|已向[^\\n]{1,45}(?:支付|付款)")
// External apps can return directly from the original cashier without opening a result activity.
private val unsafeCashier=Regex("退款|收款|到账|未支付|未付款|未向|尚未|交易详情|历史账单|付款码|验证|指紋|密碼|驗證|支付時間|交易時間|交易記錄|訂單編號|賬單詳情|待確認|失敗")
internal fun cashierResultVisible(cls:String,body:String):Boolean =
    cls in aliCashiers && codeResultVisible(body) &&
        (paid.containsMatchIn(body) || "交易成功" in body || "付款完成" in body)
internal fun codeResultVisible(body:String)=
    !alipayBlocked.containsMatchIn(body) && !sensitiveText.containsMatchIn(body) && !unsafeCashier.containsMatchIn(body) &&
        !progressText.containsMatchIn(body) && !cancelled.containsMatchIn(body) &&
        (paid.containsMatchIn(body) || "交易成功" in body || "付款完成" in body || "完成" in body.lines())
private val decimal=Regex("""[Yy]?\s*(?:\d{1,3}(?:,\d{3})+|\d{1,9})\.\d{2}""")
private val otherPrice=Regex("""(?m)^[ \t]*(?:订单金额|訂單金額|原价|優惠券|优惠券|已优惠|优惠金额|券|立减)[：:\s]*[-−]?[¥￥]?\s*\d+(?:\.\d{1,2})?元?[ \t]*$""")
private val faceValue=Regex("""(?:充值(?:面值)?|面值)[：: \t¥￥]*\d+(?:\.\d{1,2})?\s*元""")

internal fun alipayPrices(body:String):String {
    val normalized=body.replace("．",".").replace("給","给")
        .replace("支付寶","支付宝").replace("隨機","随机").replace("立減","立减")
        .replace("訂單","订单").replace("金額","金额").replace("優惠","优惠")
        .replace("實際","实际").replace("實付","实付")
    return faceValue.replace(amountLabel.replace(splitPrice.replace(normalized,"."),"$1金额"),"")
}

internal fun alipayPageText(body:String):String? {
    if (alipayBlocked.containsMatchIn(body)) return null
    val prices=alipayPrices(body).replace("付款完成","付款成功")
    val lines=otherPrice.replace(prices,"").lines().map { it.trim() }.filter { it.isNotBlank() }
    if (!paid.containsMatchIn(prices)) {
        return body.takeIf { Regex("转账成功|收款成功").containsMatchIn(it) }
    }
    if (Regex("未支付|未付款|未扣款|未向|尚未|退款|收款成功|收款到账|已到账").containsMatchIn(body)) return null
    return lines.mapIndexed { i,line ->
        when {
            line=="账单详情" && "完成" in lines -> ""
            line=="碰一下" || line=="支付宝碰一下" || line=="扫一扫" || line=="付给" -> ""
            decimal.matches(line) && lines.getOrNull(i-1) !in listOf("￥","¥") ->
                "¥"+line.trimStart('Y','y',' ')
            else -> line.replace("支付完成","支付成功")
        }
    }.joinToString("\n")
}
