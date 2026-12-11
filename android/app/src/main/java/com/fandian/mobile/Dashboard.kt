package com.fandian.mobile

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

private val dayPattern=DateTimeFormatter.ofPattern("M月d日  EEEE",Locale.SIMPLIFIED_CHINESE)
private val shortDay=DateTimeFormatter.ofPattern("M/d",Locale.SIMPLIFIED_CHINESE)
private val forest=Color(0xFF104732)
private val leaf=Color(0xFF226548)
private val citrus=Color(0xFFDAF79A)
private val peach=Color(0xFFFFC58D)
private val mint=Color(0xFF9DE4CE)
private val pale=Color(0xFFD7E9DD)

@Composable
fun HomeBar(history:()->Unit) {
    Row(Modifier.fillMaxWidth().padding(top=5.dp).heightIn(min=48.dp),verticalAlignment=Alignment.CenterVertically) {
        Image(painterResource(R.drawable.ic_fandian),null,Modifier.size(34.dp).clip(RoundedCornerShape(11.dp)))
        Spacer(Modifier.width(9.dp))
        Text("这顿吃啥",Modifier.weight(1f).semantics { heading() },style=MaterialTheme.typography.titleLarge)
        TextButton(history,contentPadding=PaddingValues(horizontal=3.dp)){
            Icon(Icons.Outlined.CalendarToday,null,Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(LocalDate.now(CampusZone).format(if(spaciousText())shortDay else dayPattern),style=MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun EnergyDial(ratio:Float?) {
    Box(Modifier.size(if(LocalConfiguration.current.screenWidthDp<360)78.dp else 102.dp).clearAndSetSemantics {
        contentDescription=ratio?.let { "已达全天能量参考的 ${(it*100).roundToInt()}%" } ?: "还未设置摄入目标"
    },contentAlignment=Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val width=if(size.width<90.dp.toPx())7.dp.toPx() else 9.dp.toPx()
            val origin=Offset(width/2,width/2)
            val bounds=Size(size.width-width,size.height-width)
            val line=Stroke(width,cap=StrokeCap.Round)
            drawArc(Color.White.copy(alpha=.17f),-90f,360f,false,origin,bounds,style=line)
            if(ratio!=null && ratio>0f) {
                drawArc(citrus,-90f,360f*ratio.coerceIn(0f,1f),false,origin,bounds,style=line)
            }
        }
        Column(horizontalAlignment=Alignment.CenterHorizontally){
            Icon(Icons.Outlined.LocalFireDepartment,null,Modifier.size(24.dp),tint=citrus)
            if(ratio!=null) Text("${(ratio*100).roundToInt()}%",style=if(LocalConfiguration.current.screenWidthDp<360 || ratio>9.99f)MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
                fontWeight=FontWeight.Bold,color=Color.White)
        }
    }
}

@Composable
private fun DailyMeasure(label:String,value:String,fraction:Float?,tint:Color,modifier:Modifier) {
    Column(modifier,verticalArrangement=Arrangement.spacedBy(4.dp)){
        Text(label,style=MaterialTheme.typography.labelMedium,color=pale)
        Box(Modifier.heightIn(min=27.dp),contentAlignment=Alignment.CenterStart) {
            Text(value,style=(if(value.length>8 || LocalConfiguration.current.screenWidthDp<360)MaterialTheme.typography.labelLarge
                else MaterialTheme.typography.titleMedium).copy(fontFeatureSettings="tnum"),color=Color.White)
        }
        Box(Modifier.fillMaxWidth().padding(top=4.dp).height(5.dp).clip(CircleShape).background(Color.White.copy(.18f))){
            if(fraction!=null) Box(Modifier.fillMaxHeight().fillMaxWidth(fraction.coerceIn(0f,1f))
                .clip(CircleShape).background(tint))
        }
    }
}

@Composable
fun DailyOverview(stats:Statistics?,profile:()->Unit,history:()->Unit) {
    var details by rememberSaveable { mutableStateOf(false) }
    if(details && stats!=null) TodayDetails(stats,{details=false},{details=false;profile()},{details=false;history()})
    val today=stats?.today
    val target=stats?.targets
    val energy=today?.kcal?.roundToInt()
    val goal=target?.dailyKcal?.takeIf { it>0 }
    val pct=if(goal==null || energy==null) null else energy.toFloat()/goal
    val wideText=spaciousText()
    val unknown=(today?.unknownKcal ?: 0)>0
    val info=when {
        today==null -> "还没有摄入数据"
        goal==null -> "设置每日摄入目标"
        else -> "每日参考  $goal 千卡"
    }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(27.dp))
        .background(Brush.linearGradient(listOf(forest,leaf)))
        .clickable(role=Role.Button,onClickLabel=if(stats==null)"设置营养档案" else "查看摄入明细",onClick={ if(stats==null)profile() else details=true })
        .testTag("today-summary").padding(horizontal=20.dp,vertical=18.dp),
        verticalArrangement=Arrangement.spacedBy(16.dp)) {
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(5.dp)) {
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Text(if(unknown)"今日已知摄入" else "今日摄入",style=MaterialTheme.typography.labelLarge,color=pale)
                    Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight,null,Modifier.size(18.dp),tint=pale)
                }
                Row(verticalAlignment=Alignment.Bottom,horizontalArrangement=Arrangement.spacedBy(7.dp)){
                    NumberText(energy?.let { String.format(Locale.CHINA,"%,d",it) } ?: "—",
                        if(wideText)24 else if((energy ?: 0)>9999 || LocalConfiguration.current.screenWidthDp<360)30 else 40,Color.White)
                    Text("千卡",Modifier.padding(bottom=5.dp),color=pale,style=MaterialTheme.typography.labelLarge)
                }
                Text(info,color=pale,style=MaterialTheme.typography.bodyMedium)
            }
            if(!wideText) EnergyDial(pct)
        }
        if(wideText && pct!=null)Text("达到参考值的 ${(pct*100).roundToInt()}%",color=citrus)
        HorizontalDivider(color=Color.White.copy(alpha=.19f))
        val budget=(stats?.todayRemainingBudgetCents ?: 0)+(today?.spendCents ?: 0)
        val over=stats?.budgetSet==true && stats.todayRemainingBudgetCents<0
        val values=listOf(
            Triple("蛋白质",today?.let { "${it.protein.display()} 克" } ?: "—",
                target?.proteinG?.takeIf { it>0 }?.let { (today?.protein ?: 0.0).toFloat()/it }),
            Triple("膳食纤维",today?.let { "${it.fiber.display()} 克" } ?: "—",
                target?.fiberG?.takeIf { it>0 }?.let { (today?.fiber ?: 0.0).toFloat()/it }),
            Triple("今日支出",today?.let { price(it.spendCents) } ?: "—",
                budget.takeIf { it>0 }?.let { (today?.spendCents ?: 0).toFloat()/it })
        )
        val colors=listOf(citrus,mint,peach)
        if(!wideText) Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(17.dp)) {
            values.forEachIndexed { i,(label,value,fraction) -> DailyMeasure(label,value,fraction,colors[i],Modifier.weight(1f)) }
        } else values.forEach { (label,value,_) ->
            Text("$label   $value",style=MaterialTheme.typography.bodyMedium,color=Color.White)
        }
        if(over || unknown || (today?.unknownProtein ?: 0)>0 || (today?.unknownFiber ?: 0)>0){
            val note=buildList {
                if(over) add("超出今日预算 ${price(-stats!!.todayRemainingBudgetCents)}")
                if(unknown || (today?.unknownProtein ?: 0)>0 || (today?.unknownFiber ?: 0)>0) add("仅合计已知营养值")
            }.joinToString("  ·  ")
            Text(note,color=pale,style=MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun IntakeLine(label:String,value:String,target:String?,fraction:Float?){
    val c=MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(9.dp)){
        if(spaciousText()) {
            Text(label,style=MaterialTheme.typography.titleMedium)
            Text(value+(if(target==null)"" else " / $target"))
        } else Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
            Text(label,style=MaterialTheme.typography.titleMedium)
            Text(value+(if(target==null)"" else " / $target"),Modifier.weight(1f),color=c.primary,
                textAlign=androidx.compose.ui.text.style.TextAlign.End,style=MaterialTheme.typography.bodyLarge)
        }
        if(fraction!=null) LinearProgressIndicator(progress={fraction.coerceIn(0f,1f)},
            modifier=Modifier.fillMaxWidth().height(7.dp).clip(CircleShape),color=c.primary,trackColor=c.primaryContainer)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TodayDetails(stats:Statistics,close:()->Unit,profile:()->Unit,history:()->Unit){
    val range=stats.today
    val targets=stats.targets
    val budget=range.spendCents+stats.todayRemainingBudgetCents
    fun ratio(v:Double,max:Int?)=max?.takeIf { it>0 }?.let {v.toFloat()/it}
    ModalBottomSheet(onDismissRequest=close,containerColor=MaterialTheme.colorScheme.surface,
        sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal=22.dp)
            .padding(bottom=22.dp),verticalArrangement=Arrangement.spacedBy(18.dp)){
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                Text("今日明细",Modifier.weight(1f).semantics{ heading() },style=MaterialTheme.typography.headlineMedium)
                IconButton(close){ Icon(Icons.Outlined.Close,"关闭明细") }
            }
            Muted(if(targets==null)"填写营养档案后可以对照每日参考值。" else "已记录 ${range.mealCount} 条 · 当前摄入 / 每日参考")
            IntakeLine("热量","${range.kcal.roundToInt()} 千卡",targets?.let {"${it.dailyKcal} 千卡"},ratio(range.kcal,targets?.dailyKcal))
            IntakeLine("蛋白质","${range.protein.display()} 克",targets?.let {"${it.proteinG} 克"},ratio(range.protein,targets?.proteinG))
            IntakeLine("膳食纤维","${range.fiber.display()} 克",targets?.let {"${it.fiberG} 克"},ratio(range.fiber,targets?.fiberG))
            HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant)
            IntakeLine("今日支出",price(range.spendCents),if(stats.budgetSet) price(budget) else null,
                if(stats.budgetSet)ratio(range.spendCents.toDouble(),budget)else null)
            val missed=buildList {
                if(range.unknownKcal>0)add("${range.unknownKcal} 条未填热量")
                if(range.unknownProtein>0)add("${range.unknownProtein} 条缺少蛋白质")
                if(range.unknownFiber>0)add("${range.unknownFiber} 条缺少膳食纤维")
            }
            QuietText(if(missed.isEmpty())"营养值为估算，支出仅合计已填写的金额。" else missed.joinToString("，")+"。仅合计已知数据。")
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp)){
                OutlinedButton(profile,Modifier.weight(1f).heightIn(min=50.dp),contentPadding=PaddingValues(8.dp)){Text("营养档案")}
                Button(history,Modifier.weight(1f).heightIn(min=50.dp).testTag("summary-diary"),contentPadding=PaddingValues(8.dp)){Text("查看日记")}
            }
        }
    }
}

@Composable
private fun QuickTile(title:String,icon:ImageVector,warm:Boolean,modifier:Modifier,onClick:()->Unit) {
    val c=MaterialTheme.colorScheme
    Surface(onClick=onClick,modifier=modifier,shape=RoundedCornerShape(19.dp),
        color=if(warm)c.secondaryContainer else c.primaryContainer) {
        Row(Modifier.heightIn(min=68.dp).padding(horizontal=13.dp,vertical=10.dp),verticalAlignment=Alignment.CenterVertically,
            horizontalArrangement=Arrangement.Center) {
            Icon(icon,null,Modifier.size(25.dp),tint=if(warm)c.secondary else c.primary)
            Spacer(Modifier.width(9.dp))
            Text(title,style=MaterialTheme.typography.titleMedium,color=if(warm)c.onSecondaryContainer else c.onPrimaryContainer)
        }
    }
}

@Composable
fun QuickActions(quick:(Boolean)->Unit) {
    if(spaciousText()){
        QuickTile("拍照识别",Icons.Outlined.CenterFocusStrong,false,Modifier.fillMaxWidth().testTag("quick-camera")){ quick(false) }
        QuickTile("手动记录",Icons.Outlined.EditNote,true,Modifier.fillMaxWidth().testTag("quick-manual")){ quick(true) }
    } else Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(12.dp)){
        QuickTile("拍照识别",Icons.Outlined.CenterFocusStrong,false,Modifier.weight(1f).testTag("quick-camera")){quick(false)}
        QuickTile("手动记录",Icons.Outlined.EditNote,true,Modifier.weight(1f).testTag("quick-manual")){quick(true)}
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddMealSheet(guest:Boolean,close:()->Unit,quick:(Boolean)->Unit,menu:()->Unit){
    val c=MaterialTheme.colorScheme
    ModalBottomSheet(onDismissRequest=close,containerColor=c.surface,
        sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal=16.dp).padding(bottom=24.dp)) {
            Text("记一餐",Modifier.padding(start=12.dp,bottom=10.dp).semantics{heading()},style=MaterialTheme.typography.headlineMedium)
            ListAction(Icons.Outlined.CameraAlt,"拍照识别","拍食物或饮品，确认份量后存到本机",Modifier.testTag("sheet-camera")){quick(false)}
            ListAction(Icons.Outlined.EditNote,"手动记录","不需要照片，直接填名称和份量",Modifier.testTag("sheet-manual"),true){quick(true)}
            ListAction(Icons.Outlined.Storefront,"从店铺菜单选",if(guest)"选择菜品，拍照后存入本机日记" else "选择菜品，拍照后存入云端日记",Modifier.testTag("sheet-shop")){menu()}
            TextButton(close,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){ Text("取消") }
        }
    }
}
