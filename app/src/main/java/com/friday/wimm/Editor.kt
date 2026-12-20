package com.friday.wimm

import android.app.DatePickerDialog
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.*
import com.friday.wimm.data.model.*
import java.time.LocalDate

@Composable fun Editor(t:Transaction,all:List<Transaction>,close:()->Unit,save:(Transaction)->Unit,remove:()->Unit) {
    val ctx = LocalContext.current
    var income by remember { mutableStateOf(t.income) }
    var amount by remember { mutableStateOf(if(t.amount==0L) "" else money(t.amount)) }
    var merchant by remember { mutableStateOf(t.merchant) }
    var category by remember { mutableStateOf(t.category) }
    var note by remember { mutableStateOf(t.note) }
    var date by remember { mutableStateOf(LocalDate.parse(t.day)) }
    var confirm by remember { mutableStateOf(false) }
    val cents = amount.toBigDecimalOrNull()?.movePointRight(2)?.toLong() ?: 0
    if (confirm) {
        AlertDialog({confirm=false},title={Text("删除这笔账单？")},text={Text("删除后无法撤销。")},
            confirmButton={TextButton(remove){Text("确认删除",color=red)}},dismissButton={TextButton({confirm=false}){Text("取消")}})
        return
    }
    AlertDialog(close,title={ Text(if(t.id==0L) "记一笔" else "账单详情") },text={
        Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(9.dp)) {
            Toggle(listOf("支出","收入"),income){ income=it }
            OutlinedTextField(amount,{ if(it.matches(Regex("""\d{0,10}(\.\d{0,2})?"""))) amount=it },
                label={Text("金额（元）")},singleLine=true,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal))
            OutlinedTextField(merchant,{merchant=it},label={Text("商家或对方")},singleLine=true)
            OutlinedTextField(category,{category=it},label={Text("分类")},singleLine=true)
            Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                val popular = all.filter { it.income==income }.groupingBy { it.category }.eachCount().entries.sortedByDescending { it.value }.map { it.key }
                (popular + if(income) listOf("工资","红包","收款","其他") else listOf("餐饮","交通","购物","日用品","其他")).distinct().forEach {
                    SuggestionChip({ category=it },label={Text(it)})
                }
            }
            OutlinedTextField(note,{note=it},label={Text("备注")},maxLines=4)
            TextButton({
                DatePickerDialog(ctx,{_,y,m,d->date=LocalDate.of(y,m+1,d)},date.year,date.monthValue-1,date.dayOfMonth).show()
            }) { Text("账单日期   $date   "+t.timestamp.takeLast(8)) }
            if(t.id>0) {
                Text(t.source+" · "+t.dataSource+"\n记账时间  "+t.created,color=muted,fontSize=13.sp)
                TextButton({confirm=true}) { Text("删除账单",color=red) }
            }
        }
    },confirmButton={
        Button({save(t.copy(amount=cents,type=if(income) "income" else "expense",category=category.trim(),merchant=merchant.trim(),
            note=note,timestamp=date.toString()+t.timestamp.drop(10)))},enabled=cents>0 && category.isNotBlank()) { Text("保存") }
    },dismissButton={ TextButton(close){ Text("取消") } })
}
