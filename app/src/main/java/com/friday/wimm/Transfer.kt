package com.friday.wimm

import android.util.Xml
import com.friday.wimm.data.model.*
import java.io.*
import java.time.LocalDateTime
import java.util.zip.ZipInputStream
import org.xmlpull.v1.XmlPullParser as X

private val columns = listOf("账单日期", "金额", "分类", "支出/收入", "备注", "是否计入统计", "记账日期")

fun readXiaoguai(input: InputStream): List<Transaction> {
    val parts = mutableMapOf<String, ByteArray>()
    ZipInputStream(input.buffered()).use { zip ->
        while (true) {
            val name = zip.nextEntry?.name ?: break
            if (name != "xl/sharedStrings.xml" && name != "xl/worksheets/sheet1.xml") continue
            val out = ByteArrayOutputStream()
            val buf = ByteArray(8192)
            while (true) {
                val n = zip.read(buf)
                if (n < 0) break
                require(out.size() + n <= 16_000_000)
                out.write(buf, 0, n)
            }
            parts[name] = out.toByteArray()
        }
    }
    fun parser(path: String) = Xml.newPullParser().apply {
        setInput(parts.getValue("xl/$path.xml").inputStream(), "UTF-8")
    }
    val strings = mutableListOf<String>()
    val s = parser("sharedStrings")
    while (s.next() != X.END_DOCUMENT) {
        if (s.eventType == X.START_TAG && s.name == "si") strings.add("")
        if (s.eventType == X.START_TAG && s.name == "t") strings[strings.lastIndex] += s.nextText()
    }
    val rows = mutableListOf<Transaction>()
    val seen = hashMapOf<String, Int>()
    val p = parser("worksheets/sheet1")
    var row = MutableList(7) { "" }
    var column = 0
    var shared = false
    var header = true
    while (p.next() != X.END_DOCUMENT) {
        if (p.eventType == X.START_TAG) when (p.name) {
            "row" -> row = MutableList(7) { "" }
            "c" -> {
                column = p.getAttributeValue(null,"r").first() - 'A'
                shared = p.getAttributeValue(null,"t") == "s"
            }
            "v" -> {
                val value = p.nextText()
                row[column] = if (shared) strings[value.toInt()] else value
            }
        }
        if (p.eventType != X.END_TAG || p.name != "row" || row.all { it.isEmpty() }) continue
        if (header) {
            require(row == columns)
            header = false
            continue
        }
        LocalDateTime.parse(row[0], stamp)
        LocalDateTime.parse(row[6], stamp)
        val cents = row[1].toBigDecimal().movePointRight(2).longValueExact()
        require(row[3] in listOf("支出","收入") && row[5] in listOf("是","否"))
        require(cents in -999999999999L..999999999999L && (cents == 0L || (cents < 0) == (row[3] == "支出")))
        val key = java.security.MessageDigest.getInstance("SHA-256")
            .digest(row.joinToString("\u0000").toByteArray()).joinToString("") { "%02x".format(it) }
        val seq = seen.getOrDefault(key,0) + 1
        seen[key] = seq
        rows.add(Transaction(amount = kotlin.math.abs(cents), category = row[2], timestamp = row[0],
            type = if (row[3] == "收入") "income" else "expense", note = row[4], counted = row[5]=="是",
            created = row[6], source = "小乖", dataSource = "导入", transactionNo = "xg-$key-$seq"))
    }
    require(rows.isNotEmpty())
    return rows
}

fun exportCsv(output: OutputStream, rows: List<Transaction>) {
    output.bufferedWriter().use { w ->
        w.write("\uFEFF")
        fun writeRow(values: List<String>) {
            w.write(values.mapIndexed { i, v ->
                val text = if (i != 1 && v.trimStart().firstOrNull() in listOf('=', '+', '-', '@')) "'$v" else v
                "\"" + text.replace("\"", "\"\"") + "\""
            }.joinToString(",") + "\r\n")
        }
        writeRow(columns + listOf("商家","渠道","来源"))
        rows.forEach { writeRow(it.fields()) }
    }
}
