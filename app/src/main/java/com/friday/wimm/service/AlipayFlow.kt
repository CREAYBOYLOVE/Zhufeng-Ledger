package com.friday.wimm.service

// Alipay uses the same web container for bills, mini programs and the return from checkout.
internal class AlipayFlow {
    private var cashierUntil=0L
    private var verifying=false
    private var returnUntil=0L

    fun visit(cls:String, now:Long):Boolean {
        val inCheckout=now<cashierUntil
        when {
            cls=="com.alipay.android.phone.businesscommon.ucdp.nfc.activity.NResPageActivity" ||
                cls.substringAfterLast('.') in listOf("PayResultActivity","PaySuccessActivity","AlipayResultActivity","OrderPayResultActivity") -> {
                reset()
                return true
            }
            cls=="com.alipay.android.msp.ui.views.MspContainerActivity" -> {
                val returned=inCheckout && verifying
                cashierUntil=now+45000
                returnUntil=now+6000
                verifying=false
                return returned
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
        cashierUntil=0L
        returnUntil=0L
        verifying=false
    }
}

internal val alipayBlocked=Regex("支付时间|交易时间|交易单号|交易记录|订单编号|订单详情|交易号|账单记录|历史订单|创建时间|支付流水|我的账单|全部账单|付款时间|退还|退款中|指纹|密码|验证码|请确认|待付款|待支付|未完成|失败|取消|未成功|未能|不成功")
private val paid=Regex("支付成功|付款成功|支付已完成|支付完成|已成功支付|成功付款|成功支付|扣款成功|消费成功|已向[^\\n]{1,45}(?:支付|付款)")
private val decimal=Regex("""[Yy]?\s*(?:\d{1,3}(?:,\d{3})+|\d{1,9})\.\d{2}""")

internal fun alipayPageText(body:String):String? {
    if (alipayBlocked.containsMatchIn(body)) return null
    val lines=body.replace("．",".").replace("給","给").lines().map { it.trim() }.filter { it.isNotBlank() }
    if (!paid.containsMatchIn(body)) {
        return body.takeIf { Regex("转账成功|收款成功").containsMatchIn(it) }
    }
    if (Regex("未支付|未付款|未扣款|未向|尚未|退款|收款成功|收款到账|已到账").containsMatchIn(body)) return null
    return lines.mapIndexed { i,line ->
        when {
            line=="账单详情" && "完成" in lines -> ""
            line=="碰一下" || line=="支付宝碰一下" -> ""
            decimal.matches(line) && lines.getOrNull(i-1) !in listOf("￥","¥") ->
                "¥"+line.trimStart('Y','y',' ')
            else -> line.replace("支付完成","支付成功")
        }
    }.joinToString("\n")
}
