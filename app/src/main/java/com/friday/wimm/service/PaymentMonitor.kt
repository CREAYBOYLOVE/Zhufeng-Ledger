package com.friday.wimm.service

// Only a cashier or a strong payment signal starts a check. A scanner alone does not.
internal val cashierClass=Regex("(?:Remittance(?:Busi|Adapter)?UI|WalletBrandUI|MspContainerActivity|NfcPayActivity|CashierActivity)$")
internal val resultClass=Regex("PayResult|PaySuccess|OrderPayResult|TransferResult|WalletOrderInfo|RemittanceResult|PayFinish|PayReceipt|TransResult|AlipayResult|NResPageActivity",RegexOption.IGNORE_CASE)
internal val containerClass=Regex("H5Activity|H5Trans|Nebula|WebViewUI|AppBrandUI|FlyBirdWindow|UCWebView|WalletMixOrder|PayeeQR",RegexOption.IGNORE_CASE)
internal val privateClass=Regex("verifyidentity|fingerprint|biometric|password|pwd|login|faceverify|chatting|launcherUI|billdetail|history",RegexOption.IGNORE_CASE)
private val returnClass=Regex("XRiverActivity|FBAppWindowActivity|UIPageFragmentActivity|TransparentLiteUI|ResultActivity|ResultUI")
internal val paymentClass=Regex("Cashier|Checkout|Remittance|WalletPay|Payment|PayOrder|TradePay|NfcPay|PayPage",RegexOption.IGNORE_CASE)
internal val sensitiveText=Regex("密码|验证码|指纹|人脸验证|刷脸验证|身份验证")
internal val cancelled=Regex("未支付成功|未付款成功|未支付完成|支付失败|付款失败|交易失败|交易关闭|已取消支付|已取消付款|支付已取消|付款已取消|支付取消|付款取消|用户取消")
internal val progressText=Regex("正在支付|支付处理中|付款处理中|正在付款|支付中|付款中|确认付款|确认支付")
internal val successText=Regex("支付成功|付款成功|支付完成|支付已完成|成功付款|已成功支付|扣款成功|消费成功|已向[^\\n]{1,45}(?:支付|付款)")
private val splitStatus=Regex("""(支付|付款|扣款|消费)\s+(成功|完成)""")
internal fun normalizeStatus(text:String)=splitStatus.replace(text,"$1$2")

internal fun watchText(cls:String,active:Boolean):Boolean =
    !privateClass.containsMatchIn(cls) && (cashierClass.containsMatchIn(cls) ||
        resultClass.containsMatchIn(cls) || paymentClass.containsMatchIn(cls) ||
        containerClass.containsMatchIn(cls) || active && returnClass.containsMatchIn(cls))

// State is confined to the main thread. Each platform has its own deadline.
internal const val RESULT_MS=30000L
internal class PaymentMonitor {
    var until=0L
        private set
    private var confirmedAt=-1L
    fun active(now:Long)=now<until
    fun begin(now:Long, result:Boolean=false):Boolean {
        if (result && confirmedAt>=0 && now-confirmedAt<5000) return false
        val fresh=until==0L
        if (fresh || result) until=now+if (result) RESULT_MS+5000 else 90000L
        if (!result) confirmedAt=-1
        return fresh
    }
    fun stop():Boolean {
        val pending=until!=0L
        until=0
        return pending
    }
    fun saved(now:Long) {
        confirmedAt=now
        stop()
    }
    fun check(now:Long)=until!=0L && now>=until && stop()
}
