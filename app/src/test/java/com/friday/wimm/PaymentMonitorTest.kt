package com.friday.wimm

import com.friday.wimm.service.*
import org.junit.Assert.*
import org.junit.Test

class PaymentMonitorTest {
    @Test fun delayedSplitResult() {
        for (pkg in packages) {
            assertEquals(1560L,parseResult(pkg,"支付\n成功\n春风小吃\n15.60\n完成",false)?.amount)
            assertNull(parseResult(pkg,"未支付\n成功\n春风小吃\n15.60\n完成",false))
        }
    }
    @Test fun wechatCompletionNotification() {
        assertEquals(1560L,parsePayment(WX,"微信支付","支付完成，实付15.60元")?.amount)
        assertNull(parsePayment(WX,"微信支付","未支付完成，实付15.60元"))
    }
    @Test fun alipaySplit() {
        assertEquals(750L,parseResult(ALI,"碰一下\n付款\n成功\n付给春风小吃\n7.50\n完成",false)?.amount)
    }
    @Test fun lateResultGetsFullWindowAndOnlyOneReminder() {
        val m=PaymentMonitor()
        assertTrue(m.begin(1000))
        assertFalse(m.begin(85000,true))
        assertTrue(m.active(114999))
        assertFalse(m.check(119999))
        assertTrue(m.check(120000))
        assertFalse(m.check(120001))
    }
    @Test fun repeatedCashierDoesNotPostponeTimeout() {
        val m=PaymentMonitor()
        m.begin(2000)
        assertFalse(m.begin(89000))
        assertTrue(m.check(92000))
    }
    @Test fun notificationFirstAndSeparatePlatforms() {
        val wx=PaymentMonitor()
        val ali=PaymentMonitor()
        wx.begin(1000)
        ali.begin(1100)
        wx.saved(2000)
        assertFalse(wx.begin(2500,true))
        assertFalse(wx.check(91001))
        assertTrue(ali.check(91100))
        assertTrue(wx.begin(94000))
    }
    @Test fun cancellationAndFailure() {
        val m=PaymentMonitor()
        m.begin(1000)
        assertTrue(m.stop())
        assertFalse(m.check(120000))
        for (pkg in packages) for (msg in listOf("付款失败","交易关闭","已取消支付","用户取消","密码","人脸验证")) {
            assertNull(parseResult(pkg,"$msg\n支付成功\n¥9.00",false))
        }
    }
    @Test fun unfamiliarPaymentWindowsAndPrivateScreens() {
        for (cls in listOf("shop.NewCheckoutActivity","pay.NextPaymentUI","shop.H5Activity"))
            assertTrue(watchText(cls,false))
        for (cls in listOf("example.XRiverActivity","shop.NewResultActivity","app.UIPageFragmentActivity")) {
            assertFalse(watchText(cls,false))
            assertTrue(watchText(cls,true))
        }
        for (cls in listOf("com.alipay.mobile.verifyidentity.PaymentActivity","app.PaymentLoginActivity",
            "app.ChattingUI","app.LauncherUI","app.PaymentHistoryActivity","app.BaseScanUI"))
            assertFalse(watchText(cls,true))
    }
    @Test fun sameShopNewCheckoutAndLateMerge() {
        val first=requireNotNull(parseResult(WX,"支付成功\n春风小吃\n15.60\n完成",false)).copy(created="2026-12-19 12:00:00")
        val next=first.copy(created="2026-12-19 12:00:28")
        assertFalse(samePayment(first,next))
        assertTrue(samePayment(first,next.copy(dataSource="通知")))
    }
}
