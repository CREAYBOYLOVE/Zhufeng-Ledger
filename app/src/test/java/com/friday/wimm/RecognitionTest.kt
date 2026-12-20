package com.friday.wimm

import com.friday.wimm.service.*
import com.friday.wimm.data.model.*
import org.junit.Test
import org.junit.Assert.*

class RecognitionTest {
    @Test fun recoverOnlyWhileDisconnected() {
        assertTrue(inRecoveryWindow(WX,1500,1000,2200))
        assertTrue(inRecoveryWindow(ALI,2200,1000,2200))
        assertFalse(inRecoveryWindow("other",1500,1000,2200))
        assertFalse(inRecoveryWindow(WX,900,1000,2200))
        assertFalse(inRecoveryWindow(ALI,2400,1000,2200))
    }
    @Test fun noHistoryOnFirstStartOrLongBreak() {
        assertFalse(inRecoveryWindow(ALI,1500,0,2200))
        assertFalse(inRecoveryWindow(WX,125000,1000,126000))
        assertFalse(inRecoveryWindow(WX,1500,2000,1000))
    }
    @Test fun differentShopsSameAmountOnPage() {
        val first = parsePayment(WX,"","支付成功\n湖畔餐厅\n￥19.90",true)!!
        val second = parsePayment(WX,"","支付成功\n云朵咖啡\n￥19.90",true)!!
        assertEquals(pageKey(WX,first),pageKey(WX,first.copy(created="2026-12-21 09:30:00")))
        assertNotEquals(pageKey(WX,first),pageKey(WX,second))
    }
    @Test fun numericMerchantIsNotAnAmount() {
        val t = parsePayment(WX,"","支付成功\n24小时便利店\n￥18.90\n完成",true)!!
        assertEquals(1890L,t.amount)
        assertEquals("24小时便利店",t.merchant)
    }
    @Test fun timestampIsNotAnAmount() {
        assertNull(parsePayment(ALI,"支付宝","支付成功\n2026-12-20 12:34:56"))
    }
    @Test fun inlineBalanceIsNotAPayment() {
        assertEquals(1500L,parsePayment(ALI,"支付宝","支付成功 15.00元，账户余额 388.20元")?.amount)
        assertNull(parsePayment(ALI,"支付宝","支付成功，账户余额 388.20元"))
    }
    @Test fun failedOrPendingPayment() {
        for (msg in listOf("未支付成功 30元","付款未成功 30元","尚未付款成功 ￥30.00","支付凭证 待确认收款 30元"))
            assertNull(msg,parsePayment(WX,"微信支付",msg))
    }
    @Test fun currencyAndDecimals() {
        assertEquals(4590L,parsePayment(WX,"微信支付","你已向桥边餐馆支付45.90元，已优惠5.00元")?.amount)
        assertEquals(2000L,parsePayment(ALI,"支付宝","付款成功\n20.00\n完成")?.amount)
    }
    @Test fun separateNotificationIdsAreDistinct() {
        val a = parsePayment(WX,"微信支付","已付款 5.00元")!!.copy(transactionNo="n-com.tencent.mm-101-123")
        assertFalse(samePayment(a,a.copy(transactionNo="n-com.tencent.mm-102-456")))
    }
    @Test fun wechatExpense() {
        val t = parsePayment(WX,"微信支付","你已向春风便利店付款18.90元")!!
        assertEquals(1890L,t.amount)
        assertEquals("春风便利店",t.merchant)
        assertFalse(t.income)
        assertEquals("购物",t.category)
    }
    @Test fun alipayExpense() {
        val t = parsePayment(ALI,"支付宝","支付成功，付款金额：￥1,203.05，商家：星河面馆")!!
        assertEquals(120305L,t.amount)
        assertEquals("星河面馆",t.merchant)
    }
    @Test fun receipt() {
        val t = parsePayment(WX,"","支付成功\n春风咖啡\n¥\n18.60\n完成",true)!!
        assertEquals(1860L,t.amount)
        assertEquals("春风咖啡",t.merchant)
    }
    @Test fun income() {
        assertTrue(parsePayment(ALI,"支付宝","收钱到账 75.20元")!!.income)
        assertTrue(parsePayment(WX,"微信收款助手","微信支付收款到账0.01元")!!.income)
    }
    @Test fun actualAmount() {
        assertEquals(1970L,parsePayment(ALI,"支付宝","支付成功\n原价25元\n实付19.70元\n已优惠5.3元")!!.amount)
    }
    @Test fun skipUnconfirmed() {
        for (msg in listOf("你好 30元","支付失败 20元","等待支付 5.99元","支付成功 账单详情 19.00元",
            "输入验证码 支付成功 53元","支付成功","支付成功 ¥0.00","转账待收款 8元","支付成功 ¥10.00 ¥20.00"))
            assertNull(msg,parsePayment(WX,"微信支付",msg))
        assertNull(parsePayment("other","支付宝","支付成功 3.00元"))
        assertNull(parsePayment(WX,"同学","支付成功 3.00元"))
    }
    @Test fun mergeChannels() {
        val a = parsePayment(WX,"微信支付","付款成功 10元")!!.copy(created="2026-12-01 00:00:00")
        val b = a.copy(dataSource="页面",created="2026-12-01 00:00:37",merchant="春风超市")
        assertTrue(samePayment(a,b))
        assertFalse(samePayment(a,b.copy(source="支付宝")))
        assertFalse(samePayment(a,b.copy(created="2026-12-01 00:01:00")))
        assertFalse(samePayment(a.copy(merchant="面包店"),b))
        assertFalse(samePayment(a,b.copy(dataSource="通知")))
    }
    @Test fun totals() {
        val out=Transaction(amount=1350)
        val rows=listOf(out,out.copy(counted=false),out.copy(type="income",amount=120))
        assertEquals(1350L,rows.total(false))
        assertEquals(120L,rows.total(true))
    }
}
