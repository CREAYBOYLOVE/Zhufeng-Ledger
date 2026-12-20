package com.friday.wimm

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import com.friday.wimm.data.model.Transaction
import java.time.*

@Composable fun Charts(rows: List<Transaction>, month: YearMonth, annual: Boolean, income: Boolean, onIncome: (Boolean)->Unit) {
    var selected by remember(income) { mutableIntStateOf(-1) }
    val data = rows.filter { it.income==income && it.counted }
    val label = if(income) "收入" else "支出"
    val unit = if(annual) "月" else "日"
    val amounts = LongArray(if(annual) 12 else month.lengthOfMonth())
    data.forEach { t -> val d=LocalDate.parse(t.day); amounts[(if(annual) d.monthValue else d.dayOfMonth)-1]+=t.amount }
    val peak = amounts.maxOrNull()!!.coerceAtLeast(1)
    val total = amounts.sum()
    val groups = data.groupBy { it.category }.mapValues { it.value.sumOf { t -> t.amount } }.entries.sortedByDescending { it.value }
    val days = if(annual) LocalDate.now().let { if(month.year==it.year) it.dayOfYear else Year.of(month.year).length() }
        else if(month==YearMonth.now()) LocalDate.now().dayOfMonth else month.lengthOfMonth()
    Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom=28.dp),verticalArrangement=Arrangement.spacedBy(14.dp)) {
        Overview(rows,annual,income)
        Column(Modifier.fillMaxWidth().background(Color.White,round).padding(16.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Text("每"+unit+label,fontWeight=FontWeight.Bold,fontSize=17.sp)
                Spacer(Modifier.weight(1f))
                Toggle(listOf("支出","收入"),income,onIncome)
            }
            Text(if(selected<0) "日均 ¥ "+show((total+days/2)/days)+"    ·    点击柱形查看金额"
                else "${selected+1}"+unit+"   ¥ "+show(amounts[selected]),color=muted,fontSize=12.sp,modifier=Modifier.padding(vertical=10.dp))
            Row(Modifier.fillMaxWidth().height(126.dp)) {
                amounts.forEachIndexed { i,v ->
                    Box(Modifier.weight(1f).fillMaxHeight().clickable { selected=if(selected==i) -1 else i }
                        .padding(horizontal=if(annual) 5.dp else 2.dp).background(paper,CircleShape),contentAlignment=Alignment.BottomCenter) {
                        if(v>0) Box(Modifier.fillMaxWidth().fillMaxHeight((v.toFloat()/peak).coerceAtLeast(.026f))
                            .background(if(selected==i) ink else if(income) blue else Color(0xfff13654),CircleShape))
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(top=6.dp)) {
                if(annual) (1..12).forEach { Text("$it",Modifier.weight(1f),color=muted,fontSize=10.sp,textAlign=androidx.compose.ui.text.style.TextAlign.Center) }
                else {
                    val ticks = listOf(1,5,9,13,17,21,25,amounts.size)
                    ticks.zipWithNext().forEach { (day,next) ->
                        Text("$day",Modifier.weight((next-day).toFloat()),color=muted,fontSize=10.sp)
                    }
                    Text("${amounts.size}",color=muted,fontSize=10.sp)
                }
            }
        }
        Column(Modifier.fillMaxWidth().background(Color.White,round).padding(18.dp)) {
            Text(label+"分类",fontWeight=FontWeight.Bold,fontSize=17.sp)
            if(total==0L) Text("本期暂无"+label,Modifier.padding(top=20.dp),color=muted)
            else {
                Box(Modifier.fillMaxWidth().padding(vertical=26.dp),contentAlignment=Alignment.Center) {
                    Canvas(Modifier.size(142.dp)) {
                        var start = -90f
                        groups.forEachIndexed { i,g ->
                            val sweep = g.value*360f/total
                            drawArc(palette[i%palette.size],start,sweep,false,style=Stroke(18.dp.toPx()))
                            start+=sweep
                        }
                    }
                    Column(horizontalAlignment=Alignment.CenterHorizontally) {
                        Text("${groups.size} 类",fontSize=21.sp,fontWeight=FontWeight.Bold)
                        Text("${data.size} 笔",color=muted,fontSize=13.sp)
                    }
                }
                groups.forEachIndexed { i,g ->
                    Row(Modifier.padding(vertical=9.dp),verticalAlignment=Alignment.CenterVertically) {
                        Box(Modifier.size(10.dp).background(palette[i%palette.size],CircleShape))
                        Text(g.key,Modifier.weight(1f).padding(start=10.dp),fontSize=15.sp)
                        Text("%.1f%%".format(g.value*100.0/total),color=muted,fontSize=13.sp)
                        Text(show(g.value),Modifier.widthIn(min=98.dp),fontWeight=FontWeight.Medium,
                            textAlign=androidx.compose.ui.text.style.TextAlign.End)
                    }
                }
            }
        }
    }
}
