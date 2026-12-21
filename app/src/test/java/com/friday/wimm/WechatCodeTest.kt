package com.friday.wimm

import com.friday.wimm.service.*
import org.junit.Assert.*
import org.junit.Test

class WechatCodeTest {
    private val entry="com.tencent.mm.plugin.offline.ui.WalletOfflineEntranceUI"
    private val code="com.tencent.mm.framework.app.UIPageFragmentActivity"
    private val result="com.tencent.mm.plugin.lite.ui.WxaLiteAppLiteUI"

    @Test fun merchantScanAfterShowingCode() {
        for (delay in listOf(5000L,13000L,31000L)) {
            val qr=WechatQr()
            assertFalse(qr.visit(entry,1000))
            assertFalse(qr.visit(code,1050))
            assertTrue(qr.visit(result,1000+delay))
        }
    }
    @Test fun rapidHandoffWithoutIntermediateEvent() {
        val qr=WechatQr()
        assertFalse(qr.visit(entry,1000))
        assertTrue(qr.visit(result,6000))
    }
    @Test fun noCaptureOnUnrelatedMiniAppOrExpiredFlow() {
        val qr=WechatQr()
        assertFalse(qr.visit(code,1000))
        assertFalse(qr.visit(result,2100))
        qr.visit(entry,3000)
        qr.visit(code,3100)
        qr.visit("com.tencent.mm.ui.LauncherUI",4200)
        assertFalse(qr.visit(result,4400))
        qr.visit(entry,5000)
        assertFalse(qr.visit(code,5500))
        assertFalse(qr.visit(result,96000))
    }
    @Test fun neverTreatCodeAsPreviousScanResult() {
        val qr=WechatQr()
        qr.visit("com.tencent.mm.plugin.remittance.ui.RemittanceBusiUI",1000)
        assertFalse(qr.visit(entry,1100))
        assertFalse(qr.visit(code,1150))
    }
    @Test fun resultIsOneShotAndDoesNotSurviveSwitchToScanner() {
        val qr=WechatQr()
        qr.visit(entry,1000)
        qr.visit(code,1100)
        assertTrue(qr.visit(result,5000))
        assertFalse(qr.visit(result,5100))
        qr.visit(entry,6000)
        qr.visit("com.tencent.mm.plugin.remittance.ui.RemittanceBusiUI",7000)
        assertTrue(qr.visit(code,7100))
        assertFalse(qr.visit(result,7500))
    }
    @Test fun requireSuccessfulExpenseAndMergeNotification() {
        val t=requireNotNull(parseResult(WX,"支付成功\n春风小吃\n1.50\n完成",false,true))
        assertEquals(150L,t.amount)
        assertEquals("春风小吃",t.merchant)
        assertTrue(samePayment(t,requireNotNull(parsePayment(WX,"微信支付","已付款 1.50元"))))
        for (msg in listOf("收款成功","转账成功","付款码","付款失败","付款中","支付已取消",
            "输入密码","支付成功\n交易单号","支付成功\n¥3.00","未付款成功")) {
            assertNull(msg,parseResult(WX,"$msg\n¥1.50",false,true))
        }
    }
}
