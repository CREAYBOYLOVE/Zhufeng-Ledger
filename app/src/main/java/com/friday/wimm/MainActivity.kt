// WhereIsMyMoney personal edition, modified activity and navigation. Apache-2.0.
package com.friday.wimm

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.*
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.friday.wimm.data.model.*
import com.friday.wimm.service.Guard
import kotlinx.coroutines.*
import java.time.*
import java.time.format.DateTimeFormatter

val blue = Color(0xff164fc9)
val ink = Color(0xff11254c)
val muted = Color(0xff586a8c)
val red = Color(0xffcf2146)
val ice = Color(0xffe5efff)
val rose = Color(0xffffe9ef)
val paper = Color(0xfff3f6fd)
val round = RoundedCornerShape(21.dp)
val palette = listOf(blue,Color(0xfffa405e),Color(0xff48a3fb),Color(0xff981f4b),Color(0xff718df6),Color(0xffff94a0),Color(0xff213a77),Color(0xffafbcdf))
fun List<Transaction>.total(income: Boolean) = sumOf { if (it.counted && it.income == income) it.amount else 0L }
fun String.pretty() = replace(Regex("(?<=\\d)(?=(\\d{3})+\\.)"),",")
fun show(cents: Long) = money(cents).pretty()
fun String.weekday() = "周" + "一二三四五六日"[LocalDate.parse(this).dayOfWeek.value - 1]

class MainActivity : ComponentActivity() {
    val app get() = application as MyApplication
    var resumed by mutableIntStateOf(0)
    override fun onResume() {
        super.onResume()
        resumed++
        if (app.prefs.getBoolean("guard",false)) {
            val manager = getSystemService(android.app.NotificationManager::class.java)
            if (!app.guard.value || (manager.areNotificationsEnabled() &&
                    manager.activeNotifications.none { it.id==Guard.STATUS_ID })) startGuard()
        }
    }
    fun startGuard() {
        runCatching { startForegroundService(Intent(this,Guard::class.java)) }
            .onFailure { toast("启动失败，请检查后台权限") }
    }
    fun toast(message: String) = Toast.makeText(this,message,Toast.LENGTH_LONG).show()
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(primary=blue, onSurface=ink, surface=Color.White,
                onSurfaceVariant=muted, surfaceContainerHigh=Color.White, background=paper, secondaryContainer=ice, onSecondaryContainer=blue)) {
                Ledger()
            }
        }
    }
    fun change(block: () -> Unit) {
        app.worker.launch {
            try { block(); app.refresh() }
            catch (_: Exception) { withContext(Dispatchers.Main) { toast("未保存，请检查文件格式或可用空间") } }
        }
    }
    @Composable fun Ledger() {
        val all by app.rows.collectAsState()
        val error by app.error.collectAsState()
        var tab by rememberSaveable { mutableIntStateOf(0) }
        var annual by rememberSaveable { mutableStateOf(false) }
        var chartIncome by rememberSaveable { mutableStateOf(false) }
        var month by rememberSaveable { mutableStateOf(YearMonth.now()) }
        var editing by remember { mutableStateOf<Transaction?>(null) }
        val yearly = tab == 1 && annual
        val period = if (yearly) month.year.toString() else month.toString()
        val rows = remember(all,period) { all.filter { it.timestamp.startsWith(period) } }
        val import = rememberLauncherForActivityResult(OpenDocument()) { uri ->
            if (uri != null) change {
                val records = readXiaoguai(requireNotNull(contentResolver.openInputStream(uri)))
                val count = app.db.insertTransactions(records)
                runOnUiThread { toast("已导入 $count 笔，跳过重复 ${records.size-count} 笔") }
            }
        }
        val export = rememberLauncherForActivityResult(CreateDocument("text/csv")) { uri ->
            if (uri != null) change {
                val data = app.db.getAllTransactions()
                exportCsv(requireNotNull(contentResolver.openOutputStream(uri,"wt")),data)
                runOnUiThread { toast("已导出 ${data.size} 笔") }
            }
        }
        BackHandler(tab != 0) { tab = 0 }
        Scaffold(containerColor=paper,bottomBar={
            NavigationBar(containerColor=Color.White, tonalElevation=0.dp) {
                listOf("明细","图表","记一笔","设置").forEachIndexed { i, label ->
                    val icon = listOf(Icons.Rounded.ReceiptLong,Icons.Rounded.BarChart,Icons.Rounded.Add,Icons.Rounded.Tune)[i]
                    NavigationBarItem(selected=tab==i, onClick={
                        if (i == 2) editing = Transaction(amount=0) else tab=i
                    }, icon={
                        if (i==2) Box(Modifier.background(red,CircleShape).padding(6.dp)) { Icon(icon,null,tint=Color.White) }
                        else Icon(icon,null)
                    }, label={Text(label,fontSize=12.sp)})
                }
            }
        }) { inner ->
            Column(Modifier.padding(inner).fillMaxSize().padding(horizontal=17.dp)) {
                if (error.isNotEmpty()) Text(error,color=red)
                if (tab==3) SettingsPage(all, { import.launch(arrayOf("*/*")) }, { export.launch("逐风账单-${LocalDate.now()}.csv") })
                else {
                    Row(Modifier.fillMaxWidth().height(66.dp),verticalAlignment=Alignment.CenterVertically) {
                        if(tab==0) {
                            Image(painterResource(R.drawable.wind),null,Modifier.size(30.dp).clip(RoundedCornerShape(9.dp)))
                            Spacer(Modifier.width(9.dp))
                        }
                        Text(if(tab==0) getString(R.string.app_name) else "收支图表",fontWeight=FontWeight.Bold,fontSize=23.sp,color=ink)
                        Spacer(Modifier.weight(1f))
                        if (tab==1) Toggle(listOf("月视图","年视图"),annual) { annual=it }
                        else {
                            val a by app.notifications.collectAsState()
                            val b by app.pages.collectAsState()
                            Text(if(a&&b) "●  双通道已连接" else if(a||b) "●  单通道已连接" else "○  设置自动记账",
                                Modifier.background(if(a||b) ice else rose,CircleShape)
                                    .clickable { tab=3 }.padding(horizontal=12.dp,vertical=7.dp),
                                color=if(a||b) blue else red,fontSize=12.sp)
                        }
                    }
                    Row(Modifier.fillMaxWidth().padding(bottom=10.dp),verticalAlignment=Alignment.CenterVertically) {
                        IconButton({month=month.minusMonths(if(yearly) 12 else 1)},Modifier.size(36.dp)) { Icon(Icons.Rounded.ChevronLeft,"上一期") }
                        Text(if(yearly) "${month.year} 年" else "${month.year} 年 ${month.monthValue} 月",
                            Modifier.clickable { month=YearMonth.now() }.padding(6.dp),fontSize=16.sp,fontWeight=FontWeight.SemiBold)
                        IconButton({month=month.plusMonths(if(yearly) 12 else 1)},Modifier.size(36.dp)) { Icon(Icons.Rounded.ChevronRight,"下一期") }
                        Spacer(Modifier.weight(1f))
                        Text("${rows.size} 笔",color=muted,fontSize=14.sp)
                        if(tab==0) PhotoImport(all) { selected ->
                            change {
                                val fresh = newPhotoRows(selected,app.db.getAllTransactions())
                                val count = app.db.insertTransactions(fresh)
                                runOnUiThread {
                                    fresh.maxOfOrNull { it.day }?.let { month=YearMonth.parse(it.take(7)) }
                                    toast("已记入 $count 笔" + if(count<selected.size) "，跳过重复 ${selected.size-count} 笔" else "")
                                }
                            }
                        }
                    }
                    key(period,tab) {
                        if (tab==0) Details(rows) { editing=it }
                        else Charts(rows,month,annual,chartIncome) { chartIncome=it }
                    }
                }
            }
        }
        editing?.let { t ->
            Editor(t,all,{editing=null},{ changed ->
                editing=null
                change { app.db.save(changed) }
                month=YearMonth.parse(changed.timestamp.take(7))
                tab=0
            },{ editing=null; change { app.db.deleteTransaction(t.id) } })
        }
    }
}

@Composable fun Toggle(options: List<String>, second: Boolean, select: (Boolean)->Unit) {
    Row(Modifier.background(ice,CircleShape).padding(3.dp)) {
        options.forEachIndexed { i,s ->
            val selected = (i==1)==second
            Text(s,Modifier.background(if(!selected) Color.Transparent else if(s=="支出") red else blue,CircleShape)
                .clickable { select(i==1) }.padding(horizontal=14.dp,vertical=8.dp),
                color=if(selected) Color.White else muted,fontWeight=FontWeight.Medium,fontSize=13.sp)
        }
    }
}

@Composable fun Overview(rows: List<Transaction>, year: Boolean=false, income: Boolean=false) {
    val out=rows.total(false)
    val inc=rows.total(true)
    Box(Modifier.fillMaxWidth().clip(round).background(Brush.linearGradient(listOf(Color(0xff0c2054),Color(0xff184bc1))))) {
        Canvas(Modifier.matchParentSize()) {
            val w = size.width
            val h = size.height
            // Folded wings repeat the launcher mark at the right edge of the card.
            fun wing(color: Color, x: Float, y: Float, end: Float, bottom: Float) {
                drawPath(Path().apply {
                    moveTo(w*x,h*y)
                    lineTo(w,h*end)
                    lineTo(w,h*bottom)
                    close()
                },color)
            }
            wing(Color(0xff225bea),.44f,1f,.16f,1f)
            wing(Color(0xff3c87fa),.59f,.83f,.17f,.33f)
            wing(Color(0xff9ecbff),.65f,.67f,.12f,.17f)
            wing(Color(0xffff3454),.58f,.28f,-.18f,.12f)
            wing(Color(0xffb91546),.58f,.28f,.12f,.37f)
            wing(Color(0xff5eafff),.71f,.92f,.45f,.55f)
        }
        Column(Modifier.padding(21.dp)) {
            Text((if(year) "全年" else "本月")+(if(income) "收入（元）" else "支出（元）"),fontSize=14.sp,color=ice)
            Text("¥ " + show(if(income) inc else out),Modifier.padding(top=4.dp,bottom=17.dp),color=Color.White,fontWeight=FontWeight.Bold,fontSize=34.sp)
            Row {
                listOf((if(income) "支出" else "收入") to (if(income) out else inc), "结余" to inc-out).forEach { (label,value) ->
                    Column(Modifier.weight(1f)) {
                        Text(label,color=ice,fontSize=12.sp)
                        Text(show(value),color=Color.White,fontWeight=FontWeight.SemiBold,fontSize=18.sp)
                    }
                }
            }
        }
    }
}

@Composable fun Details(rows: List<Transaction>, edit:(Transaction)->Unit) {
    val days = remember(rows) { rows.groupBy { it.day } }
    LazyColumn(contentPadding=PaddingValues(bottom=22.dp)) {
        item { Overview(rows) }
        if (rows.isEmpty()) item { Text("本月暂无记录，点击下方「记一笔」添加",Modifier.padding(vertical=36.dp),color=muted) }
        days.forEach { (day,items) ->
            item {
                Row(Modifier.fillMaxWidth().padding(top=21.dp,bottom=10.dp),verticalAlignment=Alignment.CenterVertically) {
                    Text(day.takeLast(2)+" 日  "+day.weekday(),fontWeight=FontWeight.Bold,color=ink,fontSize=15.sp)
                    Spacer(Modifier.weight(1f))
                    Text("收 "+show(items.total(true))+"    支 "+show(items.total(false)),fontSize=12.sp,color=muted)
                }
            }
            itemsIndexed(items,key={_,t->t.id}) { i,t ->
                val shape = RoundedCornerShape(if(i==0) 18.dp else 0.dp,if(i==0) 18.dp else 0.dp,
                    if(i==items.lastIndex) 18.dp else 0.dp,if(i==items.lastIndex) 18.dp else 0.dp)
                Row(Modifier.fillMaxWidth().background(Color.White,shape).clickable { edit(t) }.padding(15.dp,12.dp),
                    verticalAlignment=Alignment.CenterVertically) {
                    val icon = when(t.category) {
                        "交通","汽车" -> Icons.Rounded.DirectionsBus
                        "餐饮","零食","饮品","水果" -> Icons.Rounded.Restaurant
                        "住房","酒店" -> Icons.Rounded.Home
                        "购物","日用品","服饰" -> Icons.Rounded.ShoppingBag
                        "数码","通讯" -> Icons.Rounded.PhoneAndroid
                        "办公" -> Icons.Rounded.Work
                        else -> if(t.income) Icons.Rounded.Savings else Icons.Rounded.Payments
                    }
                    Icon(icon,null,Modifier.size(41.dp).background(if(t.income) ice else rose,CircleShape).padding(10.dp),
                        tint=if(t.income) blue else red)
                    Column(Modifier.weight(1f).padding(horizontal=12.dp)) {
                        Text(t.merchant.ifBlank { t.category },fontSize=16.sp,fontWeight=FontWeight.SemiBold,maxLines=1,overflow=TextOverflow.Ellipsis)
                        Text(listOf(if(t.merchant.isNotBlank()) t.category else "",t.note,t.source,if(!t.counted) "不计统计" else "")
                            .filter { it.isNotBlank() }.joinToString(" · "),color=muted,fontSize=12.sp,maxLines=1,overflow=TextOverflow.Ellipsis)
                    }
                    Text((if(t.income) "+" else "−")+show(t.amount),fontSize=17.sp,color=if(t.income) blue else red,fontWeight=FontWeight.SemiBold)
                }
            }
        }
    }
}
