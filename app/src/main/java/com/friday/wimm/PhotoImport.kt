package com.friday.wimm

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.OpenMultipleDocuments
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ImageSearch
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.friday.wimm.data.model.Transaction
import kotlinx.coroutines.*

@Composable fun MainActivity.PhotoImport(existing:List<Transaction>, save:(List<Transaction>)->Unit) {
    val scope = rememberCoroutineScope()
    var reading by remember { mutableStateOf(false) }
    var found by remember { mutableStateOf<List<Transaction>?>(null) }
    var missed by remember { mutableIntStateOf(0) }
    val picker = rememberLauncherForActivityResult(OpenMultipleDocuments()) { images ->
        if(images.isNotEmpty()) scope.launch {
            reading = true
            missed = 0
            try {
                val bills = mutableListOf<Transaction>()
                for(uri in images) {
                    val items = withContext(Dispatchers.IO) {
                        runCatching { contentResolver.readBill(uri) }.getOrDefault(emptyList())
                    }
                    if(items.isEmpty()) missed++ else bills.addAll(items)
                }
                found = bills
            } finally { reading=false }
        }
    }
    Spacer(Modifier.width(10.dp))
    Row(Modifier.background(blue,CircleShape).clickable(enabled=!reading) { picker.launch(arrayOf("image/*")) }
        .padding(horizontal=12.dp,vertical=9.dp),verticalAlignment=Alignment.CenterVertically) {
        Icon(Icons.Rounded.ImageSearch,null,Modifier.size(17.dp),tint=Color.White)
        Text("  识别账单",fontSize=13.sp,color=Color.White,fontWeight=FontWeight.Medium)
    }
    if(reading) AlertDialog(onDismissRequest={},confirmButton={},text={
        Row(verticalAlignment=Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(24.dp),strokeWidth=3.dp)
            Text("   正在本机识别并查重…")
        }
    })
    found?.let { bills ->
        val rows = remember(bills,existing) { newPhotoRows(bills,existing) }
        var chosen by remember(rows) { mutableStateOf(rows.toSet()) }
        val skipped = bills.size-rows.size
        AlertDialog(onDismissRequest={found=null},title={Text("账单识别",fontWeight=FontWeight.Bold)},
            text={
                Column {
                    Text("新账单 ${rows.size} 笔  ·  跳过疑似重复 $skipped 笔",color=blue,fontSize=14.sp)
                    if(missed>0) Text("${missed} 张未读到完整账单，请保留月份、商家、时间及带正负号的金额。",color=red,fontSize=13.sp)
                    if(rows.isNotEmpty()) {
                        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                            Text("勾选要记入的账单",color=muted,fontSize=13.sp,modifier=Modifier.weight(1f))
                            TextButton({chosen=if(chosen.size==rows.size) emptySet() else rows.toSet()}) {
                                Text(if(chosen.size==rows.size) "全不选" else "全选")
                            }
                        }
                        LazyColumn(Modifier.heightIn(max=365.dp)) {
                            items(rows) { t ->
                                val checked=t in chosen
                                Row(Modifier.fillMaxWidth().clickable {chosen=if(checked) chosen-t else chosen+t}
                                    .padding(vertical=10.dp),verticalAlignment=Alignment.CenterVertically) {
                                    Checkbox(checked,null,Modifier.padding(end=10.dp))
                                    Column(Modifier.weight(1f)) {
                                        Row(verticalAlignment=Alignment.CenterVertically) {
                                            Text(t.merchant,Modifier.weight(1f),fontWeight=FontWeight.SemiBold,color=ink,
                                                fontSize=15.sp,maxLines=2,overflow=TextOverflow.Ellipsis)
                                            Text((if(t.income) "+" else "−")+show(t.amount),color=if(t.income) blue else red,fontWeight=FontWeight.Bold)
                                        }
                                        Text(t.source+" · "+t.timestamp.take(16)+" · "+t.category,fontSize=11.sp,color=muted)
                                    }
                                }
                                HorizontalDivider(color=paper)
                            }
                        }
                        Text("已排除不完整行。请留意相对日期与商家名称，记入后可点明细修改。",fontSize=12.sp,color=muted,lineHeight=17.sp,modifier=Modifier.padding(top=8.dp))
                    } else if(skipped>0) Text("已识别的账单均与现有记录重复，未新增。",Modifier.padding(top=10.dp))
                }
            },confirmButton={
                if(rows.isNotEmpty()) Button({found=null;save(chosen.toList())},enabled=chosen.isNotEmpty()) {
                    Text("记入 ${chosen.size} 笔")
                } else TextButton({found=null}) { Text("知道了") }
            },dismissButton={if(rows.isNotEmpty()) TextButton({found=null}) { Text("取消") }})
    }
}
