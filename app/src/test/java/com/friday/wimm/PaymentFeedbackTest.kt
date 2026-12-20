package com.friday.wimm

import com.friday.wimm.data.model.Transaction
import org.junit.Assert.*
import org.junit.Test

class PaymentFeedbackTest {
    private val payment=Transaction(source="微信",amount=600,merchant="春风小吃",dataSource="页面")

    @Test fun paymentShowsPlatformAndExactCents() {
        assertEquals("微信 已记账 ¥6.00\n春风小吃",payment.paymentFeedback())
        assertEquals("支付宝 已记账 ¥0.01\n街角便利店",payment.copy(source="支付宝",amount=1,
            merchant="街角便利店",dataSource="通知").paymentFeedback())
    }
    @Test fun merchantCanArriveLater() {
        assertEquals("微信 已记账 ¥6.00\n商家未识别",payment.copy(merchant="  ").paymentFeedback())
        assertEquals("微信 已记账 ¥6.00\n春风 小吃",payment.copy(merchant=" 春风\n小吃 ",dataSource="页面+通知").paymentFeedback())
    }
    @Test fun onlyAutomaticExpenses() {
        assertNull(payment.copy(type="income").paymentFeedback())
        assertNull(payment.copy(source="手记").paymentFeedback())
        assertNull(payment.copy(dataSource="截图").paymentFeedback())
        assertNull(payment.copy(dataSource="手动").paymentFeedback())
    }
}
