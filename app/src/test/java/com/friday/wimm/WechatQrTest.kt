package com.friday.wimm

import com.friday.wimm.service.*
import org.junit.Test
import org.junit.Assert.*

class WechatQrTest {
    private val entry="com.tencent.mm.plugin.remittance.ui.RemittanceBusiUI"
    private val result="com.tencent.mm.framework.app.UIPageFragmentActivity"
    @Test fun onlyAfterQr() {
        val flow=WechatQr()
        assertFalse(flow.visit(result,1000))
        assertFalse(flow.visit(entry,2000))
        assertTrue(flow.visit(result,5000))
        assertTrue(flow.visit(result,12000))
        assertFalse(flow.visit("com.tencent.mm.ui.LauncherUI",13000))
        assertFalse(flow.visit(result,14000))
        flow.visit(entry,20000)
        assertFalse(flow.visit(result,120000))
    }
    @Test fun scanWithDelayedResult() {
        val flow=WechatQr()
        assertFalse(flow.visit("com.tencent.mm.plugin.remittance.ui.RemittanceAdapterUI",1000))
        assertFalse(flow.visit(entry,2000))
        assertTrue(flow.visit(result,5000))
        assertNull(parseQrResult("请输入支付密码\n¥6.00"))
        assertNull(parseQrResult("支付中\n¥6.00"))
        val done=requireNotNull(parseQrResult("支付成功\n春风小吃\nY6．00\n完成"))
        assertEquals(600L,done.amount)
        assertTrue(samePayment(done,done.copy(dataSource="通知",merchant="")))
        assertFalse(flow.visit(entry,26000))
    }
    @Test fun successfulQr() {
        for (screen in listOf("支付成功\n春风小吃\n￥\n6.00\n完成","付款成功\n付款给 春风小吃\n6.00\n完成",
            "支付完成\n春风小吃\n¥6.00\n完成","已向春风小吃付款6.00元\n完成","支付成功\n春风小吃\n¥6.00\n账单详情\n完成")) {
            val t=requireNotNull(parseQrResult(screen)) { screen }
            assertEquals(600L,t.amount)
            assertEquals("春风小吃",t.merchant)
            assertFalse(t.income)
        }
    }
    @Test fun rejectNonResults() {
        for (s in listOf("确认支付","付款给春风小吃","待支付","请输入支付密码","付款中","未支付成功","支付失败","已取消",
            "历史账单\n支付成功","交易单号\n支付成功","支付成功\n当前状态","支付成功\n¥16.00","收款成功","支付成功\n验证码")) {
            assertNull(s,parseQrResult("$s\n¥6.00\n完成"))
        }
        assertNull(parseQrResult("支付成功\n6\n完成"))
    }
    @Test fun singleReceipt() {
        val body="扫二维码付款-给春风小吃\n-6.00\n当前状态\n支付成功\n收款方备注\n二维码收款\n支付时间\n2025/12/12 10:02:06\n交易单号"
        val t=requireNotNull(parseQrReceipt(body))
        assertEquals("2025-12-12 10:02:06",t.timestamp)
        assertEquals("春风小吃",t.merchant)
        assertEquals(600L,t.amount)
        assertNull(parseQrReceipt(body.replace("成功","失败")))
        assertNull(parseQrReceipt(body.replace("-6.00","+6.00")))
        assertNull(parseQrReceipt(body.replace("12/12","13/55")))
        assertNotNull(parseQrReceipt(body.replace("支付时间","").replace("当前状态","")))
        assertNull(parseQrReceipt(body.replace("2025/12/12","")))
        assertTrue(newPhotoRows(listOf(t),listOf(t.copy(timestamp="2025-12-12 10:02:00",transactionNo=null))).isEmpty())
    }
}
