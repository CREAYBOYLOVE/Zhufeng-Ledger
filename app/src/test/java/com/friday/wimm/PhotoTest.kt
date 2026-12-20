package com.friday.wimm

import com.friday.wimm.data.model.Transaction
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class PhotoTest {
    private val day=LocalDate.of(2025,12,20)
    private val wx=listOf(BillLine("2025/12",40,220,450),BillLine("支出¥700.00 收入¥100.00",440,950,452),
        BillLine("街角便利店",195,490,600),BillLine("-12.30",817,954,601),BillLine("12/20 13:10",205,399,667))
    private val ali=listOf(BillLine("2025年12月▼",25,315,410),BillLine("支出 289.10 收入 0.00",403,951,410),
        BillLine("春风饭店",177,290,544),BillLine("-4.05",838,933,545),BillLine("餐飲美食",177,300,612),
        BillLine("今天 13:02",177,326,676))
    private val a=parseBillPhoto(wx,day,"one").single()
    private val b=parseBillPhoto(ali,day,"two").single()
    @Test fun wxFields() {
        assertEquals("微信",a.source)
        assertEquals("街角便利店",a.merchant)
        assertEquals(1230L,a.amount)
        assertEquals("2025-12-20 13:10:00",a.timestamp)
    }
    @Test fun alipayFields() {
        assertEquals("支付宝",b.source)
        assertEquals("餐饮",b.category)
        assertEquals(405L,b.amount)
        assertEquals("2025-12-20 13:02:00",b.timestamp)
        assertTrue(parseBillPhoto(ali,null,"two").isEmpty())
        assertTrue(parseBillPhoto(ali,day.plusMonths(1),"two").isEmpty())
    }
    @Test fun mergedAndRefundOverlay() {
        val lines=ali+listOf(BillLine("影城 -32.90",180,934,820),BillLine("昨天 10:22",182,379,950),
            BillLine("退款到账",120,260,1110),BillLine("¥ 2000.00",123,293,1170),BillLine("12-17 18:57",666,874,1170))
        val items=parseBillPhoto(lines,day,"ab")
        assertEquals(2,items.size)
        assertEquals(3290L,items.last().amount)
        assertEquals("2025-12-19",items.last().day)
    }
    @Test fun merchantBoxIncludesLogo() {
        val lines = ali + listOf(BillLine("城市食品有限公司",62,650,811),BillLine("-61.25",814,930,815),
            BillLine("餐飲美食",177,301,884),BillLine("* 12:55",231,325,945),
            BillLine("自动转入",178,455,1087),BillLine("0.10",858,933,1088),BillLine("4R 11:43",177,324,1219),
            BillLine("影城 -32.90",182,933,1359),BillLine("今天 09:40",177,332,1489))
        val rows = parseBillPhoto(lines,day,"image")
        assertEquals(listOf(405L,6125L,3290L),rows.map { it.amount })
        assertEquals("2025-12-20 12:55:00",rows[1].timestamp)
    }
    @Test fun signedIncome() {
        val t=parseBillPhoto(wx.map { if(it.text=="-12.30") it.copy(text="+1,200.01") else it },day,"income").single()
        assertTrue(t.income)
        assertEquals(120001L,t.amount)
    }
    @Test fun rejectIncomplete() {
        assertTrue(parseBillPhoto(wx.dropLast(1),day,"crop").isEmpty())
        for(price in listOf("-3290","12.30","-0.00","-32.9")) {
            assertTrue(parseBillPhoto(wx.map { if(it.text=="-12.30") it.copy(text=price) else it },day,"crop").isEmpty())
        }
        assertTrue(parseBillPhoto(wx.map { if(it.text=="街角便利店") it.copy(text="余额宝-自动转入") else it },day,"x").isEmpty())
    }
    @Test fun overlap() {
        val crop=a.copy(transactionNo="different-image",merchant="街角便民店")
        assertEquals(listOf(a,b),newPhotoRows(listOf(a,b,crop,a,b),emptyList()))
        assertTrue(newPhotoRows(listOf(a,b),listOf(crop,b)).isEmpty())
        assertTrue(newPhotoRows(listOf(a),listOf(a.copy(amount=198L))).isEmpty())
    }
    @Test fun oldAndLive() {
        val old=Transaction(amount=a.amount,source="小乖",timestamp=a.day+" 00:00:00")
        val live=b.copy(timestamp=b.day+" 13:02:34",dataSource="通知",transactionNo="notice")
        assertEquals(emptyList<Transaction>(),newPhotoRows(listOf(a,b),listOf(old,live)))
        assertTrue(photoDuplicate(b,live))
        assertFalse(photoDuplicate(a,b.copy(amount=a.amount)))
        assertFalse(photoDuplicate(a,a.copy(transactionNo="another",timestamp=a.day+" 13:11:00")))
    }
}
