package com.friday.wimm

import com.friday.wimm.service.*
import org.junit.Assert.*
import org.junit.Test

class AlipayInPlaceTest {
    private val msp="com.alipay.android.msp.ui.views.MspContainerActivity"
    @Test fun resultShownInTheSameCashier() {
        val scan=AlipayFlow().visit(msp,1000)
        val body="支付成功\n完成"
        assertNull(parseResult(ALI,body,false))
        val image="支付成功\n实付 8.50元\n完成"
        assertFalse(scan)
        val result=if (cashierResultVisible(msp,body)) parseResult(ALI,image,false,true) else null
        assertEquals(850L,result?.amount)
        assertEquals("其他",result?.merchant)
        val notice=requireNotNull(parsePayment(ALI,"支付宝","支付成功，实付8.50元，商家：星河通讯"))
        assertTrue(samePayment(requireNotNull(result),notice))
    }
    @Test fun explicitPaymentWithDiscountAndRechargeFaceValue() {
        val body="支付成功\n话费充值 10.00元\n订单金额10.00元，已优惠1.50元 实付8.50元\n完成"
        assertEquals(850L,parseResult(ALI,body,false)?.amount)
        assertEquals(850L,parsePayment(ALI,"支付宝",body)?.amount)
        val page="交易成功\n8.50\n訂單金額\n8.51\n支付寶隨機立減\n-0.01\n完成"
        assertTrue(cashierResultVisible(msp,page))
        assertEquals(850L,parseResult(ALI,page,false,true)?.amount)
        assertEquals(850L,parseResult(ALI,"支付成功\n8.50\n订单金颜\n8.51\n支付宝随机立减\n-0.01\n完成",false,true)?.amount)
        assertNull(parseResult(ALI,page,false))
        assertNull(parseResult(ALI,page.replace("8.50\n",""),false,true))
        assertNull(parseResult(ALI,"支付成功\n实付0元\n订单金额10元",false))
        assertNull(parseResult(ALI,"支付成功\n话费充值10元\n完成",false,true))
        assertNull(parsePayment(ALI,"支付宝","支付成功，话费充值10元，订单金额8.51元，立减0.01元"))
        assertNull(parseResult(ALI,"支付成功\n实付8元\n实际支付7元",false))
    }
    @Test fun neverReadPrivateOrUnconfirmedCashierImages() {
        for (cls in aliCashiers) {
            assertTrue(cashierResultVisible(cls,"付款完成"))
            for (body in listOf("","完成","付款中","确认付款","支付密码","请输入验证码","付款码","指纹验证","指紋驗證",
                "支付成功\n退款中","支付成功\n付款时间","交易成功\n支付時間","已取消支付","未支付成功",
                "支付成功\n等待支付","支付成功\n验证身份","支付成功\n收款到账","支付成功\n请确认付款"))
                assertFalse(body,cashierResultVisible(cls,body))
        }
        for (cls in aliCodeWindows+listOf(ALI_SCANNER,"com.alipay.mobile.nebulax.xriver.activity.XRiverActivity","shop.PaymentDetailActivity"))
            assertFalse(cashierResultVisible(cls,"支付成功"))
    }
    @Test fun noSpendWithoutClearResult() {
        for (body in listOf("确认付款\n8.50元","支付成功\n请输入密码\n8.50元","已取消支付\n8.50元","支付成功\n交易时间\n8.50元"))
            assertNull(parseResult(ALI,body,false))
    }
}
