package com.friday.wimm

import com.friday.wimm.service.*
import org.junit.Assert.*
import org.junit.Test

class WechatWebTest {
    private val scan="com.tencent.mm.plugin.scanner.ui.BaseScanUI"
    private val web="com.tencent.mm.plugin.webview.ui.tools.MMWebViewUI"
    private val brand="com.tencent.mm.plugin.wallet_index.ui.WalletBrandUI"
    private val lite="com.tencent.mm.plugin.lite.ui.WxaLiteAppTransparentLiteUI"
    private val home="com.tencent.mm.ui.LauncherUI"
    private val bill="全部账单\n春风商店（个体工商户）1\n-12.30\n当前状态\n支付成功\n支付时间\n2025/10/03 15:08:12\n交易单号"

    @Test fun scanWebCheckout() {
        val flow=WechatQr()
        assertFalse(flow.visit(scan,1000))
        assertFalse(flow.visit(web,3000))
        assertFalse(flow.visit(brand,9000))
        assertTrue(flow.visit(lite,9050))
        assertTrue(flow.visit(lite,19000))
        assertNull(parseResult(WX,"确认支付\n春风商店\n¥12.30",false))
        val done=requireNotNull(parseResult(WX,"支付成功\n春风商店\n¥12.30\n完成",false))
        assertEquals(1230L,done.amount)
        assertEquals("春风商店",done.merchant)
        assertFalse(flow.visit(home,24000))
        assertFalse(flow.visit(web,37000))
    }
    @Test fun rapidSwitchCanSkipBrandEvent() {
        val flow=WechatQr()
        assertFalse(flow.visit(scan,1000))
        assertFalse(flow.visit(web,2500))
        assertFalse(flow.visit(web,3000))
        assertTrue(flow.visit(lite,8600))
    }
    @Test fun unrelatedWindowsAndStaleScan() {
        val flow=WechatQr()
        assertFalse(flow.visit(lite,1000))
        assertFalse(flow.visit(web,2100))
        assertFalse(flow.visit(lite,3000))
        flow.visit(scan,7000)
        flow.visit(web,10000)
        assertFalse(flow.visit(lite,120000))
        flow.visit(brand,130000)
        flow.visit(home,130100)
        assertFalse(flow.visit(lite,130200))
    }
    @Test fun mixedLabelsOnMerchantBill() {
        val mixed=bill.replace("全部账单","全部賬單").replace("当前状态","目前状態")
            .replace("支付时间","支付時?")+"\n商家全稱\n春风商店"
        assertNull(parseResult(WX,mixed,false))
        val t=requireNotNull(parseResult(WX,mixed,true))
        assertEquals(1230L,t.amount)
        assertEquals("2025-10-03 15:08:12",t.timestamp)
        assertNull(parseResult(WX,mixed.replace("支付成功","支付失败"),true))
        assertNull(parseResult(WX,mixed+"\n2025/10/03 16:40:02",true))
    }
    @Test fun merchantBillOnlyOnRequest() {
        assertNull(parseResult(WX,bill,false))
        val t=requireNotNull(parseResult(WX,bill,true))
        assertEquals("2025-10-03 15:08:12",t.timestamp)
        assertEquals("春风商店（个体工商户）1",t.merchant)
        assertEquals(1230L,t.amount)
        assertFalse(t.income)
        assertTrue(newPhotoRows(listOf(t),listOf(t)).isEmpty())
        for (bad in listOf(bill.replace("-12.30","+12.30"),bill.replace("支付成功","待支付"),
            bill.replace("支付成功","未支付成功"),bill.replace("15:08:12",""),bill+"\n退款成功",bill+"\n-23.40"))
            assertNull(parseResult(WX,bad,true))
    }
}
