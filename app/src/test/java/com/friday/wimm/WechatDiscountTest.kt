package com.friday.wimm

import com.friday.wimm.service.*
import org.junit.Test
import org.junit.Assert.*

class WechatDiscountTest {
    @Test fun actualWinsOverOrderAndPaymentLabels() {
        for (label in listOf("实付","实际支付金额","实际付款","实际扣款","优惠后实付","优惠后金额")) {
            val body="支付成功\n支付金额：6.00元\n微信立减金 -0.26元\n$label\n￥\n5.74\n春风小吃\n完成"
            val row=parseResult(WX,body,false,true)
            assertEquals(label,574L,row?.amount)
            assertEquals(label,"春风小吃",row?.merchant)
        }
    }

    @Test fun inlineNotificationAndPageAgree() {
        val notice=parsePayment(WX,"微信支付","支付完成，原价6元 已优惠0.26元 实付5.74元，商家：春风小吃")
        assertEquals(574L,notice?.amount)
        val page=parseResult(WX,"支付成功\n5.74\n订单金额\n6.00\n优惠券\n0.26\n完成",false)
        assertEquals(574L,page?.amount)
        assertEquals("其他",page?.merchant)
        assertTrue(samePayment(requireNotNull(page),requireNotNull(notice)))
    }

    @Test fun severalDiscountsAreNotExpenses() {
        val body="付款成功\n订单原价\n8.00\n商家券\n-¥2.00\n微信支付立减金\n￥-0.26\n春风小吃\n5.74\n完成"
        val row=parseResult(WX,body,false)
        assertEquals(574L,row?.amount)
        assertEquals("春风小吃",row?.merchant)
        assertEquals(574L,parsePayment(WX,"微信支付","已向春风小吃支付5.74元，订单金额6元，优惠0.26元")?.amount)
    }

    @Test fun noGuessFromDiscountOrConflictingAmounts() {
        for (detail in listOf("订单金额\n6.00\n优惠\n-0.26","优惠金额：0.26元","原价\n6.00\n已优惠\n6.00",
            "订单金额6元，实付0元","支付金额6元，实际支付0元","实付5.74元，实际付款5.75元","¥5.74\n¥6.00")) {
            assertNull(detail,parseResult(WX,"支付成功\n$detail\n完成",false))
            assertNull(detail,parsePayment(WX,"微信支付","支付成功\n$detail"))
        }
    }

    @Test fun paymentGuardsStillApply() {
        for (status in listOf("待支付","支付失败","支付成功\n退款中","已取消","账单详情\n当前状态\n支付成功"))
            assertNull(parseResult(WX,"$status\n实付5.74元\n已优惠0.26元",false))
        assertNull(parsePayment(WX,"好友","支付成功，实付5.74元"))
    }

    @Test fun splitDecimalsAndOffers() {
        assertEquals(574L,parseResult(WX,"支付成功\n5.74\n订单金颜\n6.00\n优惠\n0.26\n完成",false,true)?.amount)
        val row=parseResult(WX,"支付成功\n原价\n6.00\n实付\n5.\n74\n已优惠\n0.26\n完成",false)
        assertEquals(574L,row?.amount)
        assertNull(parseResult(WX,"支付成功\n满20减5元\n完成",false))
        assertEquals(574L,parseResult(WX,"支付成功\n5.74\n满20减5元\n完成",false)?.amount)
    }

    @Test fun receiptKeepsSignedTotalAndOriginalTime() {
        val body="春风小吃\n-5.74\n当前状态\n支付成功\n订单金额\n6.00\n微信立减金\n-0.26\n支付时间\n2025/12/12 10:02:06"
        val t=parseResult(WX,body,true)
        assertEquals(574L,t?.amount)
        assertEquals("2025-12-12 10:02:06",t?.timestamp)
        assertNull(parseResult(WX,body,false))
        assertNull(parseResult(WX,body+"\n-3.20",true))
    }
}
