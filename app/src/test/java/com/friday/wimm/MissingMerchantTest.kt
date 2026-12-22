package com.friday.wimm

import com.friday.wimm.service.*
import org.junit.Assert.*
import org.junit.Test

class MissingMerchantTest {
    @Test fun authorizationIsNotAConnection() {
        assertEquals("去开启",listenerStatus(false,false))
        assertEquals("已授权，待连接",listenerStatus(false,true))
        assertEquals("已连接",listenerStatus(true,true))
    }
    @Test fun paidAmountNotOrderOrCoupon() {
        val result="交易成功\n5.74\n订单金额\n6.00\n券\n-0.26\n完成"
        val t=requireNotNull(parseResult(ALI,result,false,true))
        assertNull(parseResult(ALI,result,false))
        assertEquals(574L,t.amount)
        assertEquals("其他",t.merchant)
        assertNull(parseResult(ALI,result+"\n支付时间\n2025-02-01 12:00:00",false,true))
        assertNull(parseResult(ALI,"支付成功\n订单金额\n6.00\n券\n0.26\n完成",false))
        assertNull(parseResult(ALI,"交易成功\n收款到账\n5.74\n完成",false,true))
    }
    @Test fun requireVisibleResultBeforeReadingSharedCashierImage() {
        assertTrue(codeResultVisible("支付成功\n完成"))
        assertTrue(codeResultVisible("交易成功"))
        for (body in listOf("","付款码","确认支付","请输入密码\n完成","指纹验证","交易记录\n交易成功","支付失败\n完成"))
            assertFalse(body,codeResultVisible(body))
    }
    private val code="com.alipay.mobile.onsitepay.merge.OnsitepayActivity"
    private val cashier="com.alipay.android.msp.ui.views.MspContainerActivity"
    @Test fun directlyFromPaymentCodeToCashier() {
        val f=AlipayFlow()
        assertFalse(f.visit(code,1000))
        assertTrue(f.visit(cashier,5000))
        assertFalse(f.visit(cashier,6000))
        f.visit(code,10000)
        assertFalse(f.visit(cashier,101000))
        f.visit(code,120000)
        f.visit("com.eg.android.AlipayGphone.AlipayLogin",121000)
        assertFalse(f.visit(cashier,122000))
    }
    @Test fun amountOnlySuccess() {
        for (pkg in packages) {
            val a=requireNotNull(parseResult(pkg,"支付成功\n¥6.50\n完成",false))
            val b=requireNotNull(parsePayment(pkg,if(pkg==WX) "微信支付" else "支付宝","支付成功，实付6.50元"))
            for (row in listOf(a,b)) {
                assertEquals(650L,row.amount)
                assertEquals("其他",row.merchant)
                assertTrue(row.paymentFeedback()!!.endsWith("\n其他"))
            }
            assertTrue(samePayment(a,b.copy(merchant="星河面馆")))
            assertTrue(samePayment(b,a.copy(merchant="星河面馆")))
        }
    }
    @Test fun merchantLabelsAreNotShopNames() {
        for (label in listOf("花呗","商家未识别","商家：--","商家：未知","收款方：完成","付给","实付金额","蚂蚁森林")) {
            val t=requireNotNull(parseResult(ALI,"支付成功\n¥8.60\n$label\n完成",false))
            assertEquals(label,"其他",t.merchant)
        }
    }
    @Test fun splitAmountOnSuccess() {
        assertEquals(150L,parseResult(ALI,"支付成功\n￥\n1\n.50\n完成",false)?.amount)
        assertEquals(1230L,parseResult(ALI,"支付成功\n实付\n12.\n30\n完成",false)?.amount)
    }
    @Test fun neverInventAnExpense() {
        for (text in listOf("¥1.50","确认付款\n¥1.50","付款中\n¥1.50","支付失败\n¥1.50","支付成功\n退款中\n¥1.50",
            "交易关闭\n¥1.50","支付成功\n交易时间\n¥1.50","支付成功\n¥2.00\n¥1.50","支付成功\n完成","支付成功\n已优惠1.50元"))
            assertNull(text,parseResult(ALI,text,false))
        assertTrue(requireNotNull(parsePayment(ALI,"支付宝","退款成功 1.50元")).income)
    }
}
