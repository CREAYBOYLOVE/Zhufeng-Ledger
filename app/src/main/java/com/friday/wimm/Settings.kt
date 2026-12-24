package com.friday.wimm

import android.content.ComponentName
import android.content.Intent
import android.app.NotificationManager
import android.net.Uri
import android.os.*
import android.provider.Settings
import android.service.notification.NotificationListenerService
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import com.friday.wimm.data.model.Transaction
import com.friday.wimm.service.Guard
import com.friday.wimm.service.PaymentAccessibilityService
import com.friday.wimm.service.PaymentNotificationListener

internal fun listenerStatus(connected:Boolean,enabled:Boolean)=when {
    connected -> "已连接"
    enabled -> "已授权，待连接"
    else -> "去开启"
}

@Composable private fun Setting(name:String,status:String,action:()->Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick=action).padding(vertical=17.dp),verticalAlignment=Alignment.CenterVertically) {
        Text(name,Modifier.weight(1f),fontSize=15.sp)
        Text(status,color=if(status=="去开启" || status=="已授权，待连接") red else blue,fontSize=13.sp)
        Icon(Icons.Rounded.ChevronRight,null,tint=muted,modifier=Modifier.size(21.dp))
    }
}

@Composable fun MainActivity.SettingsPage(rows:List<Transaction>,load:()->Unit,export:()->Unit) {
    val notify by app.notifications.collectAsState()
    val page by app.pages.collectAsState()
    val service by app.guard.collectAsState()
    val listener=remember { ComponentName(this,PaymentNotificationListener::class.java) }
    val notifyEnabled=remember(resumed,notify) {
        notify || getSystemService(NotificationManager::class.java).isNotificationListenerAccessGranted(listener)
    }
    val pageEnabled=remember(resumed,page) {
        val target=ComponentName(this,PaymentAccessibilityService::class.java)
        page || runCatching {
            Settings.Secure.getString(contentResolver,Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
                .orEmpty().split(':').any { ComponentName.unflattenFromString(it)==target }
        }.getOrDefault(false)
    }
    LaunchedEffect(resumed,notifyEnabled) {
        if (notifyEnabled && !notify) runCatching { NotificationListenerService.requestRebind(listener) }
    }
    val permission = rememberLauncherForActivityResult(RequestPermission()) { if(!it) toast("请在系统设置允许常驻通知") }
    val unrestricted = remember(resumed) { getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName) }
    val visible = remember(resumed,service) {
        val manager = getSystemService(NotificationManager::class.java)
        manager.areNotificationsEnabled() && manager.getNotificationChannel("monitor")?.importance != NotificationManager.IMPORTANCE_NONE
    }
    val details = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:$packageName"))
    fun open(intent:Intent) {
        runCatching { startActivity(intent) }.onFailure { startActivity(details) }
    }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom=26.dp),verticalArrangement=Arrangement.spacedBy(14.dp)) {
        Text("设置",Modifier.padding(top=18.dp),fontWeight=FontWeight.Bold,fontSize=23.sp)
        Column(Modifier.fillMaxWidth().background(Color.White,round).padding(17.dp,16.dp)) {
            Text("自动记账",fontWeight=FontWeight.Bold,fontSize=18.sp)
            Text("系统授权范围较广。仅处理微信、支付宝的支付通知和支付页面，不代付，数据留在本机。关闭下方两项系统授权即可停止识别。",
                color=muted,fontSize=13.sp,lineHeight=20.sp,modifier=Modifier.padding(top=8.dp))
            Setting("通知使用权",listenerStatus(notify,notifyEnabled)) {
                val list=Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                if (Build.VERSION.SDK_INT>=30) {
                    val direct=Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                        .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,listener.flattenToString())
                    runCatching { startActivity(direct) }.onFailure { open(list) }
                } else open(list)
            }
            Setting("无障碍 · 支付成功页",listenerStatus(page,pageEnabled)) {open(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))}
            if (!notify || !page) {
                if (!notify) Text(if (notifyEnabled) "已请求系统重新连接支付通知。" else "在「通知使用权」中选择逐风记账并允许读取通知。仅允许发送通知还不够。",color=muted,fontSize=13.sp)
                if (!page) Text(if (pageEnabled) "无障碍已开启，等候系统连接。若持续未连接，可在系统设置中重新开启逐风服务。" else "进入无障碍的「已下载的应用」或「已安装的服务」，选择逐风记账并开启。",color=muted,fontSize=13.sp)
                if (Build.VERSION.SDK_INT>=33 && (!notifyEnabled || !pageEnabled)) {
                    Text("若系统提示设置受限，请先确认安装来源可信。可在应用信息右上角菜单查看「允许受限制的设置」，再返回授权。",color=muted,fontSize=13.sp)
                    OutlinedButton({ open(details) }) { Text("查看逐风应用信息") }
                }
            }
            if (Build.VERSION.SDK_INT>=34) {
                var images by remember { mutableStateOf(app.prefs.getBoolean("qrImages",false)) }
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Text("微信支付 · 本机图像识别",Modifier.weight(1f),fontSize=15.sp)
                    Switch(images,{ on ->
                        images=on
                        app.receiptUntil=0
                        app.prefs.edit().putBoolean("qrImages",on).apply()
                    })
                }
                Text("支持扫码、网页收银台和商家扫付款码。出示付款码时只识别跳转后的结果窗口。图像仅在本机内存中处理。",color=muted,fontSize=13.sp)
                var aliImages by remember { mutableStateOf(app.prefs.getBoolean("aliImages",false)) }
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Text("支付宝 · 本机图像识别",Modifier.weight(1f),fontSize=15.sp)
                    Switch(aliImages,{ on ->
                        aliImages=on
                        app.prefs.edit().putBoolean("aliImages",on).apply()
                    })
                }
                Text("支持付款码、碰一下、扫一扫和其他应用调起的支付宝付款结果。收银台原页显示成功但金额不清时，短时识别该窗口。跳过出码、相机和验证页，图像仅在本机内存中处理。",color=muted,fontSize=13.sp)
                if (images && page) {
                    OutlinedButton({
                        app.receiptUntil=SystemClock.elapsedRealtime()+30000
                        toast("请在 30 秒内切回已打开的微信付款详情")
                    },Modifier.fillMaxWidth()) { Text("补记一笔微信付款") }
                    Text("漏记时先在微信打开付款详情，切回此处点补记，再切回微信。仅读取下一个微信网页窗口，按原时间查重。",color=muted,fontSize=13.sp)
                }
            }
            HorizontalDivider(color=paper)
            Row(verticalAlignment=Alignment.CenterVertically) {
                Text("常驻后台",Modifier.weight(1f),fontSize=15.sp)
                Switch(service,{ on->
                    app.prefs.edit().putBoolean("guard",on).apply()
                    if(on) {
                        if(Build.VERSION.SDK_INT>=33) permission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                        startGuard()
                    } else stopService(Intent(this@SettingsPage,Guard::class.java))
                })
            }
            if (service) {
                if (!visible) Setting("常驻通知","已关闭，前往开启") {
                    open(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,packageName))
                }
                OutlinedButton({finishAndRemoveTask()},Modifier.fillMaxWidth()) { Text("收起到后台") }
                Text("移除最近任务卡片，保留记账服务。可在常驻通知中查看两项连接状态。",color=muted,fontSize=13.sp,lineHeight=20.sp)
            }
            Setting("电池优化",if(unrestricted) "已豁免" else "检查设置") {open(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))}
            Setting("应用信息","后台自启动与省电策略") {open(details)}
            Text("小米手机建议开启后台自启动，将省电策略设为无限制，在最近任务中锁定逐风记账。通知隐藏或成功页不可读取时，可能需要手动补记。",
                color=muted,fontSize=13.sp,lineHeight=20.sp)
        }
        Column(Modifier.fillMaxWidth().background(Color.White,round).padding(17.dp)) {
            Text("本地账本  ·  ${rows.size} 笔",fontWeight=FontWeight.Bold,fontSize=18.sp)
            if(rows.isNotEmpty()) {
                Text(rows.last().day+" 至 "+rows.first().day,color=muted,fontSize=13.sp)
                Text("支出  "+show(rows.total(false))+"     收入  "+show(rows.total(true)),fontSize=14.sp,modifier=Modifier.padding(vertical=8.dp))
            }
            Setting("导入小乖记账","XLSX · 跳过重复",load)
            Setting("导出全部账单","CSV",export)
            Text("卸载或清除数据前请先导出。导出文件含个人流水，请妥善保存。",color=muted,fontSize=13.sp)
        }
        Column(Modifier.fillMaxWidth().background(Color.White,round).padding(17.dp)) {
            val recent by app.diagnostics.collectAsState()
            Text("自动记账诊断",fontWeight=FontWeight.Bold,fontSize=18.sp)
            Text("付款时持续检查。未确认入账会提醒核对，请勿重复付款。仅本机保留最近 10 条状态，不保存页面内容。",color=muted,fontSize=13.sp,modifier=Modifier.padding(vertical=8.dp))
            Text(recent.ifBlank { "暂无识别记录" },fontSize=13.sp,lineHeight=22.sp)
        }
        Text("逐风记账  ${packageManager.getPackageInfo(packageName,0).versionName}   ·   无需登录\n基于 Friday / WhereIsMyMoney 修改 · Apache 2.0",color=muted,fontSize=12.sp)
    }
}
