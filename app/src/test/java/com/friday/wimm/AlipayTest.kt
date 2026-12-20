package com.friday.wimm

import com.friday.wimm.service.*
import org.junit.Assert.*
import org.junit.Test

class AlipayTest {
    @Test fun nfcAmountAndShop() {
        val t=requireNotNull(parsePayment(ALI,"","碰一下支付成功\n付给春风小吃\n6.00\n完成",true))
        assertEquals(600L,t.amount)
        assertEquals("春风小吃",t.merchant)
        assertEquals("支付宝",t.source)
        assertFalse(t.income)
    }
    @Test fun rejectOldBillAndUnconfirmed() {
        for (label in listOf("支付时间","交易时间","交易单号","交易记录","账单详情","历史账单","订单编号","支付密码","指纹验证","退款中")) {
            assertNull(label,parsePayment(ALI,"","支付成功\n¥8.50\n$label",true))
        }
    }
    @Test fun paidNotification() {
        val t=requireNotNull(parsePayment(ALI,"支付宝","碰一下支付完成，实付12.30元，商家：春风小吃"))
        assertEquals(1230L,t.amount)
        assertEquals("春风小吃",t.merchant)
    }
    private val nfc="com.alipay.android.phone.businesscommon.ucdp.nfc.activity.NResPageActivity"
    private val web="com.alipay.mobile.nebulax.xriver.activity.XRiverActivity"
    private val cashier="com.alipay.android.msp.ui.views.MspContainerActivity"
    private val verify="com.alipay.mobile.verifyidentity.module.fingerprint.FingerprintCheckActivity"
    @Test fun tapToPay() {
        val flow=AlipayFlow()
        assertFalse(flow.visit("com.alipay.android.phone.nfcpay.ui.NfcPayActivity",1000))
        assertFalse(flow.visit("com.alipay.mobile.quinox.SchemeLauncherActivity",2000))
        assertTrue(flow.visit(nfc,4000))
        assertFalse(flow.visit(web,5000))
        assertTrue(AlipayFlow().visit(nfc,1000))
    }
    @Test fun cashierReturnOnly() {
        val flow=AlipayFlow()
        assertFalse(flow.visit(web,1000))
        assertFalse(flow.visit(cashier,1500))
        assertFalse(flow.visit(verify,1800))
        assertTrue(flow.visit(cashier,5500))
        assertTrue(flow.visit(web,6200))
        assertFalse(flow.visit(web,8000))
        assertFalse(flow.visit("com.eg.android.AlipayGphone.AlipayLogin",8500))
        assertFalse(flow.visit(verify,8800))
        assertFalse(flow.visit(cashier,9000))
        assertFalse(flow.visit(web,85000))
    }
    @Test fun noWebCaptureAfterCancellationOrDelay() {
        val flow=AlipayFlow()
        assertFalse(flow.visit(cashier,500))
        assertFalse(flow.visit(web,10000))
        assertFalse(flow.visit(cashier,10500))
        assertFalse(flow.visit(verify,11000))
        assertFalse(flow.visit(web,11500))
        assertEquals(980L,parsePayment(ALI,"碰一下支付完成","商家：春风小吃，实付9.80元")?.amount)
    }
    @Test fun rejectAmbiguousAndIncomplete() {
        for (s in listOf("支付中","支付失败","取消支付","等待付款","尚未支付成功","未付款成功","支付成功\n交易记录",
            "支付成功\n¥11.00","待确认支付","指纹验证支付成功","支付成功\n输入密码","支付成功\n退款中")) {
            assertNull(s,parseResult(ALI,"$s\n¥7.80",false))
        }
        assertNull(parseResult(ALI,"支付成功\n完成",false))
        assertNull(parseResult("unrelated","支付成功\n¥7.80",false))
    }
    @Test fun paidAndDiscount() {
        val t=requireNotNull(parseResult(ALI,"碰一下\n支付成功\n原价20元\n实付\n18.80\n已优惠1.2元\n商家：春风小吃\n完成",false))
        assertEquals(1880L,t.amount)
        assertEquals("春风小吃",t.merchant)
        val n=requireNotNull(parsePayment(ALI,"支付宝","付款成功，付款金额18.80元，商家：春风小吃"))
        assertTrue(samePayment(t,n))
        assertTrue(samePayment(n,t))
    }
    @Test fun ocrAndSeparateCurrency() {
        for (line in listOf("Y12．30","￥\n12.30","¥12.30","12.30元","12.30")) {
            val t=requireNotNull(parseResult(ALI,"支付宝碰一下\n支付完成\n春风小吃\n$line\n完成",false))
            assertEquals(1230L,t.amount)
            assertEquals("春风小吃",t.merchant)
            assertEquals("支付宝",t.source)
        }
    }
}
