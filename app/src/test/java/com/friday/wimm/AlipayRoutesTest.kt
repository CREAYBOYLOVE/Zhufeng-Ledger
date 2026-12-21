package com.friday.wimm

import com.friday.wimm.service.*
import org.junit.Assert.*
import org.junit.Test

class AlipayRoutesTest {
    private val code="com.alipay.mobile.onsitepay9.payer.OspTabHostActivity"
    private val scanner="com.alipay.mobile.scan.as.main.MainCaptureActivity"
    private val web="com.alipay.mobile.nebulax.xriver.activity.XRiverActivity"
    private val msp="com.alipay.android.msp.ui.views.MspContainerActivity"
    private val verify="com.alipay.mobile.verifyidentity.module.fingerprint.FingerprintCheckActivity"
    private val nfc="com.alipay.android.phone.nfcpay.ui.NfcPayActivity"
    private val nfcResult="com.alipay.android.phone.businesscommon.ucdp.nfc.activity.NResPageActivity"

    @Test fun merchantScansCode() {
        for (result in listOf("com.alipay.mobile.onsitepay9.payer.PaySuccessActivity",
            "com.alipay.mobile.onsitepay9.payer.KoubeiPaySuccessActivity",
            "com.alipay.android.phone.offlinepay.ui.OPSuccessActivity")) {
            val flow=AlipayFlow()
            assertFalse(flow.visit(code,1000))
            assertTrue(result,flow.visit(result,9000))
        }
    }
    @Test fun userScansMerchant() {
        val flow=AlipayFlow()
        assertFalse(flow.visit(scanner,1000))
        assertFalse(flow.visit("com.alipay.mobile.payee.ui.PayeeQRPayFormActivity",3200))
        assertTrue(flow.visit("com.alipay.mobile.payee.ui.PayeeQRPayerPayResultActivity",6200))
    }
    @Test fun nfcWithSplitShopAndPrice() {
        val flow=AlipayFlow()
        assertFalse(flow.visit(nfc,1000))
        assertFalse(flow.visit("com.alipay.mobile.quinox.SchemeLauncherActivity",1700))
        assertTrue(flow.visit(nfcResult,18500))
        val t=requireNotNull(parseResult(ALI,"支付宝碰一下\n支付成功\n付给\n星河面馆\n￥\n8.50\n完成",false))
        assertEquals(850L,t.amount)
        assertEquals("星河面馆",t.merchant)
    }
    @Test fun verifiedCashierDelayedReturn() {
        for (cls in listOf(msp,"com.alipay.android.msp.ui.views.MspUniRenderActivity",
            "com.alipay.android.msp.ui.views.MspWebActivity")) {
            val flow=AlipayFlow()
            assertFalse(flow.visit(cls,1000))
            assertFalse(flow.visit(verify,3000))
            assertTrue(flow.visit(msp,5400))
            assertTrue(flow.visit(web,14800))
            assertFalse(flow.visit(web,15000))
        }
    }
    @Test fun splitCompletionAndNotice() {
        val t=requireNotNull(parseResult(ALI,"付款码\n付款\n完成\n商家：春风小吃\n实付 6.90元\n完成",false))
        val n=requireNotNull(parsePayment(ALI,"支付宝","付款完成，实付6.90元，商家：春风小吃"))
        assertEquals(690L,t.amount)
        assertTrue(samePayment(t,n))
    }
    @Test fun noCaptureOnCodeOrGenericReturn() {
        for (cls in listOf(code,scanner,"com.alipay.mobile.onsitepay.merge.OnsitepayActivity",
            "com.alipay.android.phone.offlinepay.ui.OfflinePayActivity","com.alipay.mobile.payee.ui.PayeeQRNewActivity")) {
            val f=AlipayFlow()
            f.visit(msp,1000)
            assertTrue(skipAlipayWindow(cls))
            assertFalse(f.visit(cls,2000))
            assertFalse(f.visit(web,3000))
        }
    }
    @Test fun verifiedReturnExpiresAndStopsAtUnrelatedPage() {
        for (next in listOf("com.eg.android.AlipayGphone.AlipayLogin",code,scanner,"com.alipay.mobile.bill.list.ui.BillMainListActivity")) {
            val flow=AlipayFlow()
            flow.visit(msp,1000)
            flow.visit(verify,2000)
            assertTrue(flow.visit(msp,3000))
            assertFalse(flow.visit(next,3500))
            assertFalse(flow.visit(web,4000))
        }
        val flow=AlipayFlow()
        flow.visit(msp,1000)
        flow.visit(verify,2000)
        assertTrue(flow.visit(msp,3000))
        assertFalse(flow.visit(web,18001))
    }
    @Test fun notificationCompletionCannotOverrideFailure() {
        assertEquals(690L,parsePayment(ALI,"付款完成","实付6.90元")?.amount)
        for (msg in listOf("未付款完成","付款失败","已取消","待付款","处理中","验证码")) {
            assertNull(parsePayment(ALI,"支付宝","$msg，实付6.90元"))
        }
    }
    @Test fun rejectCodeInstructionsOrUnpaid() {
        for (msg in listOf("向商家展示付款码","付款码自动刷新","请出示付款码","待支付","请确认","未付款完成",
            "付款失败","交易关闭","指纹验证","账单记录","历史订单")) {
            assertNull(msg,parseResult(ALI,"$msg\n支付成功\n¥6.90",false))
        }
    }
}
