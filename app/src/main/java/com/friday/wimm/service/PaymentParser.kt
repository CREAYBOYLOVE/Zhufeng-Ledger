// Adapted from Friday's WhereIsMyMoney recognition rules (Apache-2.0).
package com.friday.wimm.service

import com.friday.wimm.data.model.*
import java.time.Duration
import java.time.LocalDateTime

const val WX = "com.tencent.mm"
const val ALI = "com.eg.android.AlipayGphone"
val packages = setOf(WX, ALI)
private val outgoing = Regex("支付成功|付款成功|支付已完成|已成功支付|成功付款|成功支付|扣款成功|扣费成功|转账成功|(?:已向|你向|您向).{1,45}?(?:支付|付款|转账)|已支付|已付款|支付凭证|消费成功")
private val incoming = Regex("收款到账|收款成功|成功收款|已收款|收钱到账|收款已到账|已到账|到账成功|退款成功|退款到账|收款码到账|收钱成功")
private val ignore = Regex("账单详情|交易详情|历史账单|支付失败|付款失败|未(?:支付|付款|转账|收款|到账)|未成功|待确认|已取消|待付款|待支付|确认支付|等待支付|请输入密码|验证码|支付中|处理中|退款申请|退款中|发起退款|交易关闭|付款码不要|支付提醒设置")
private const val number = """(\d{1,9}(?:\.\d{1,2})?)(?![\d.])"""
private val amounts = listOf(
    Regex("""(?:实付(?:金额)?|实际支付|到账金额|收款金额|退款金额|付款金额|支付金额|扣款金额)[：:\s¥￥-]*$number(?=元|[\s，,。；;]|$)"""),
    Regex("""[¥￥]\s*$number|(?<![\d.])$number\s*元"""),
    Regex("""(?:支付成功|付款成功|已支付|已付款|成功支付|已到账|收款到账|收款成功|退款成功|扣款成功|转账成功)[：:\s]*(\d{1,9}\.\d{1,2})(?=\s|$)""")
)
private val secondaryAmount = Regex("""(?:可用余额|账户余额|余额[：:]|已优惠|优惠券|立减|原价|广告)[^，,。\n；;]*""")
internal val splitPrice=Regex("""(?<=\d)\s*\.\s*(?=\d{2}(?:元|\s|$))""")
internal val amountLabel=Regex("""(订单|商品|支付|付款|实付|优惠|扣款)金[颜額]""")
private val actualPaid = Regex("""(?:实付款?|实际(?:支付|付款|扣款)|优惠后(?:支付|付款)?)(?:金额)?[：:\s¥￥]*$number(?=元|[\s，,。；;）)]|$)""")
private val expenseAmounts = listOf(actualPaid) + amounts
// Remove only the labelled price, even when the next field shares the same line.
internal val priceBreakdown = Regex(
    """(?:订单原价|原价|订单金额|订单总额|商品金额|商品总额|应付金额|优惠前金额|""" +
    """(?:支付宝随机|随机|微信支付|微信|商家|商户|银行|支付|已|共|总)?(?:优惠券|优惠合计|优惠|立减金|立减|满减|代金券|折扣|券)|""" +
    """红包抵扣|抵扣|减免|满\s*\d+(?:\.\d+)?元?\s*减)(?:抵扣)?(?:金额)?[：:\s¥￥−－-]*$number[ \t]*元?"""
)
private val notShop=Regex("其他|未知|未知商家|商家未识别|未识别|商家|商户|商家名称|收款方|完成|实付|实付金额|花呗|蚂蚁森林|现金红包|付款方式|支付方式|支付成功|付款成功|[\\s*＊—-]+|[¥￥]?[0-9.,]+元?")
private val names = listOf(
    Regex("""(?:商户全称|商户名称|商家名称|商户简称|收款方|收款商家|收款人|付款人|交易对方|商家|商户|付款给|支付给|转账给)[：:\s]+([^，,。\n|；;¥￥]{1,64})"""),
    Regex("""(?:向|在|给)\s*([^\n，,。]{1,45}?)\s*(?:成功)?(?:支付|付款|消费|转账|付钱)"""),
    Regex("""(?:付款给|支付给|转账给)\s*([^，,。\n|；;¥￥]{1,50})""")
)
private val categories = mapOf("交通" to "地铁|公交|滴滴|出行|铁路|停车|打车|车票",
    "饮品" to "咖啡|茶饮|奶茶|蜜雪|瑞幸|茶百道", "餐饮" to "餐|面馆|饭|小吃|食堂|外卖|汉堡|肯德基|麦当劳|烧烤|火锅|快餐",
    "购物" to "超市|便利店|商店|京东|淘宝|拼多多|商城", "医疗" to "医院|药房|药店", "通讯" to "话费|电信|移动通信|联通")

fun shopCategory(merchant:String) = categories.entries.firstOrNull { Regex(it.value).containsMatchIn(merchant) }?.key ?: "其他"

fun parsePayment(pkg: String, title: String, body: String, page: Boolean = false): Transaction? {
    if (pkg !in packages) return null
    if (!page && pkg == WX && !Regex("^(微信支付|微信收款助手|微信收款商业版|微信|服务通知|微信支付凭证)$").matches(title)) return null
    if (!page && pkg == ALI && !Regex("支付宝|支付成功|支付完成|付款成功|付款完成|消费成功|收钱到账|收款|扣款|到账|支付凭证|交易提醒|退款成功").containsMatchIn(title)) return null
    val content=when {
        pkg==WX && !page -> body.replace("支付完成","支付成功")
        pkg!=ALI -> body
        page -> alipayPageText(body) ?: return null
        else -> alipayPrices(body).replace("支付完成","支付成功").replace("付款完成","付款成功")
    }
    val heading=if (pkg==ALI) title.replace("支付完成","支付成功").replace("付款完成","付款成功") else title
    val text = "$heading\n$content".trim().replace(Regex("""(?<=\d)[,，](?=\d{3}(?:\D|$))"""), "")
    if (ignore.containsMatchIn(text)) return null
    val income = incoming.containsMatchIn(text)
    if (!income && !outgoing.containsMatchIn(text)) return null
    if (income && outgoing.containsMatchIn(text) && !text.contains("退款")) return null
    val detail = if (income) text else priceBreakdown.replace(text, "\n")
    val usable = secondaryAmount.replace(detail, "")
    val rules = if (income) amounts else expenseAmounts
    val candidates = rules.asSequence().map { re ->
        re.findAll(usable).map { m ->
            m.groupValues.drop(1).first { it.isNotBlank() }.toBigDecimal().movePointRight(2).longValueExact()
        }.distinct().toList()
    }.firstOrNull { it.isNotEmpty() } ?: return null
    val cents = candidates.singleOrNull() ?: return null
    if (cents <= 0) return null
    val shopText = if (income) text else actualPaid.replace(detail, "\n")
    val explicit = names.firstNotNullOfOrNull { it.find(shopText)?.groupValues?.get(1) }
        ?.substringBefore("  ")?.replace(Regex("""\s+(?:付款方式|支付方式|金额|订单号|商品|实付|交易时间|\d+\.\d+元).*"""),"")?.trim()
    val recipient = if (page && pkg==ALI) Regex("""(?m)^付给[：: \t]*([^\n¥￥]{1,45})$""").find(text)?.groupValues?.get(1) else null
    val candidate = explicit ?: recipient ?: if (page) shopText.lines().take(10).map { it.trim() }.firstOrNull {
        it.length in 2..38 && !notShop.matches(it) && it.contains(Regex("[一-龥a-zA-Z]")) &&
            !Regex("支付|成功|付款|完成|返回|零钱|银行|信用卡|余额|优惠|积分|到账|订单|转账|领取|收款|详情|推荐|广告|[¥￥：:]|元$|立即|服务|更多|查看").containsMatchIn(it)
    }.orEmpty() else ""
    val merchant=if (!income && (candidate.isBlank() || notShop.matches(candidate))) "其他" else candidate
    val category = when {
        text.contains("退款") -> "退款"
        text.contains("转账") -> "转账"
        income -> "收款"
        else -> shopCategory(merchant)
    }
    return Transaction(amount = cents, merchant = merchant, category = category, source = if (pkg == WX) "微信" else "支付宝",
        type = if (income) "income" else "expense", dataSource = if (page) "页面" else "通知")
}

fun pageKey(pkg: String, t: Transaction) = "$pkg/${t.type}/${t.amount}/${t.merchant}"

fun samePayment(a: Transaction, b: Transaction): Boolean {
    if (a.type != b.type || a.source != b.source || a.amount != b.amount) return false
    if (a.dataSource !in listOf("通知","页面","页面+通知")) return false
    if (a.transactionNo != null && b.transactionNo != null &&
        a.transactionNo.substringBeforeLast('-') != b.transactionNo.substringBeforeLast('-')) return false
    val delta = kotlin.math.abs(Duration.between(LocalDateTime.parse(a.created, stamp), LocalDateTime.parse(b.created, stamp)).seconds)
    val compatible = a.unknownMerchant || b.unknownMerchant || a.merchant.contains(b.merchant) || b.merchant.contains(a.merchant)
    return compatible && delta <= if (a.dataSource.contains(b.dataSource)) 3 else 50
}
