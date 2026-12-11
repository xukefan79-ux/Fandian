package com.fandian.mobile

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

private val stamp=DateTimeFormatter.ofPattern("HH:mm").withZone(CampusZone)
private val day=DateTimeFormatter.ofPattern("M月d日  EEEE",Locale.CHINA)
private val longTime=DateTimeFormatter.ofPattern("M月d日 HH:mm").withZone(CampusZone)

data class JournalLine(
    val key:String,val time:Long,val title:String,val occasion:String,val source:String,val portion:String,
    val cost:Int?,val energy:Double?,val store:String?,val cloudId:Long?=null,val localId:String?=null
)

fun timeline(view:MealState,now:LocalDate,days:Int):List<JournalLine>{
    val dates=now.minusDays(days-1L)..now
    val cloud=view.snapshot.history.filter { it.eatenAt.localDate() in dates }.map {
        JournalLine("history-${it.id}",it.eatenAt,it.dishName,it.mealType.title,it.mode.title,
            "${it.grams} 克",it.totalCents,it.kcal,it.storeName,cloudId=it.id)
    }
    val synced=view.snapshot.syncedDiary.orEmpty().mapTo(hashSetOf()) { it.id }
    val here=view.diaryMeals().filter { it.eatenAt.localDate() in dates }.map {
        JournalLine("local-${it.id}",it.eatenAt,it.name,it.occasion,if(it.id in synced)"已同步" else "仅本机",it.amountText,
            it.priceCents,it.kcal,null,localId=it.id)
    }
    return (cloud+here).sortedByDescending { it.time }
}

@Composable
fun DiaryRow(row:JournalLine,action:()->Unit,compact:Boolean=false){
    val c=MaterialTheme.colorScheme
    val icon=when(row.occasion){
        "早餐"->Icons.Outlined.WbTwilight
        "午餐"->Icons.Outlined.WbSunny
        "晚餐"->Icons.Outlined.DarkMode
        else->Icons.Outlined.LocalCafe
    }
    val warm=row.occasion in listOf("早餐","午餐")
    val large=spaciousText()
    Row(Modifier.fillMaxWidth().clickable(role=Role.Button,onClick=action)
        .testTag(if(compact)"today-${row.key}" else row.key).padding(horizontal=14.dp,vertical=14.dp),
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(11.dp)){
        if(!large)Box(Modifier.size(43.dp).clip(RoundedCornerShape(14.dp)).background(if(warm)c.secondaryContainer else c.primaryContainer),
            contentAlignment=Alignment.Center){Icon(icon,null,Modifier.size(22.dp),tint=if(warm)c.secondary else c.primary)}
        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(4.dp)){
            QuietText("${row.occasion}  ${stamp.format(Instant.ofEpochMilli(row.time))}  ·  ${row.source}")
            Text(row.title,style=MaterialTheme.typography.titleMedium)
            val energy=row.energy?.let { "约 ${it.roundToInt()} 千卡" } ?: "热量未填"
            QuietText("${row.portion} · $energy"+if(large && row.cost!=null)" · ${price(row.cost)}" else "")
            if(!compact && row.store!=null) QuietText(row.store)
        }
        if(!large && row.cost!=null)NumberText(price(row.cost),16,c.primary)
        Chevron()
    }
}

@Composable
fun HistoryPage(view:MealState,refresh:()->Unit,openPhoto:(Long)->Unit,newEntry:()->Unit,openLocal:(String)->Unit) {
    var days by rememberSaveable {mutableIntStateOf(7)}
    var type by rememberSaveable {mutableIntStateOf(0)}
    val now=LocalDate.now(CampusZone)
    val all=remember(view.snapshot,view.deviceMeals,now,days){timeline(view,now,days)}
    val entries=all.filter { type==0 || if(type==1)it.source=="仅本机" else it.source!="仅本机" }
    val groups=entries.groupBy { it.time.localDate() }
    val sourceName=listOf("全部","仅本机","云端")[type]
    val expenses=entries.mapNotNull { it.cost }
    val intake=entries.mapNotNull { it.energy }
    val stats=view.combinedStats(days,now)
    val c=MaterialTheme.colorScheme
    val listState=androidx.compose.foundation.lazy.rememberLazyListState()
    Box(Modifier.fillMaxSize(),contentAlignment=Alignment.TopCenter){
        LazyColumn(Modifier.widthIn(max=580.dp).fillMaxSize(),state=listState,contentPadding=PaddingValues(horizontal=18.dp,vertical=4.dp),
            verticalArrangement=Arrangement.spacedBy(10.dp)){
            item("heading") {
                PageHeading("用餐日记") {
                    if(!view.guest) IconButton(refresh){Icon(Icons.Outlined.Refresh,"刷新历史")}
                    FilledTonalIconButton(newEntry,modifier=Modifier.size(48.dp).testTag("diary-add")){
                        Icon(Icons.Outlined.Add,"新增记录")
                    }
                }
            }
            item("range"){
                SwitchBar(listOf("近 7 天","近 30 天"),if(days==7)0 else 1,Modifier.fillMaxWidth(),
                    tag={ if(it==0)"days7" else "days30" }){ days=if(it==0)7 else 30 }
            }
            item("summary"){
                Column(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(c.primaryContainer)
                    .padding(17.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
                    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
                        Column(Modifier.weight(1f)){
                            Text(if(type==0)"近 $days 天支出" else "$sourceName · 支出",style=MaterialTheme.typography.labelLarge,color=c.onPrimaryContainer)
                            NumberText(if(expenses.isEmpty())"—" else price(expenses.sum()),24,c.onPrimaryContainer)
                        }
                        Column(Modifier.weight(1f)){
                            Text("已记录能量",style=MaterialTheme.typography.labelLarge,color=c.onPrimaryContainer)
                            NumberText(if(intake.isEmpty())"—" else "${intake.sum().roundToInt()} 千卡",22,c.onPrimaryContainer)
                        }
                    }
                    HorizontalDivider(color=c.onPrimaryContainer.copy(.15f))
                    val remaining=when {
                        stats==null || !stats.budgetSet -> "今日预算未设"
                        stats.todayRemainingBudgetCents<0 -> "今日超出 ${price(-stats.todayRemainingBudgetCents)}"
                        else -> "今日剩余 ${price(stats.todayRemainingBudgetCents)}"
                    }
                    Text(if(type==0)"本周支出 ${stats?.week?.spendCents?.let(::price) ?: "—"}    ·    $remaining" else "统计近 $days 天的${sourceName}记录",
                        style=MaterialTheme.typography.labelLarge,color=c.onPrimaryContainer)
                    val omitted=entries.size-intake.size
                    val unpriced=entries.size-expenses.size
                    if(omitted>0 || unpriced>0) QuietText(buildList{
                        if(omitted>0)add("$omitted 条未填热量")
                        if(unpriced>0)add("$unpriced 条未填金额")
                    }.joinToString(" · ")+"，合计只含已填数据")
                }
            }
            item("filters"){
                Column(verticalArrangement=Arrangement.spacedBy(5.dp)){
                    SectionTitle("餐食明细"){QuietText("${entries.size} 条")}
                    if(!view.guest) SwitchBar(listOf("全部","仅本机","云端"),type,Modifier.fillMaxWidth(),tag={"source-$it"}){type=it}
                }
            }
            if(entries.isEmpty())item("empty") {
                EmptyCard(if(all.isEmpty())"这段时间还没记餐" else "未找到这类记录",
                    if(all.isEmpty())"从今天的第一餐开始，拍照或手动输入都可以。" else "切回全部来源，看看其他餐食。",
                    if(all.isEmpty())"记一餐" else "查看全部",if(all.isEmpty())newEntry else ({type=0}))
            }
            groups.forEach { (date,rows) ->
                item("date-$date") {
                    Row(Modifier.fillMaxWidth().padding(top=7.dp),verticalAlignment=Alignment.CenterVertically,
                        horizontalArrangement=Arrangement.spacedBy(8.dp)){
                        val label=when(date){now->"今天";now.minusDays(1)->"昨天";else->date.format(day)}
                        Text(label,Modifier.weight(1f),style=MaterialTheme.typography.titleMedium)
                        val known=rows.filter { it.energy!=null }
                        QuietText(if(known.isEmpty())"${rows.size} 条" else
                            "${rows.size} 条 · ${if(known.size<rows.size)"已知 " else ""}${known.sumOf { it.energy!! }.roundToInt()} 千卡")
                    }
                }
                items(rows.size,key={rows[it].key}) { index ->
                    val row=rows[index]
                    Surface(shape=RoundedCornerShape(19.dp),color=c.surface){
                        DiaryRow(row,action={row.localId?.let(openLocal) ?: row.cloudId?.let(openPhoto)})
                    }
                }
            }
            item("end"){Spacer(Modifier.height(20.dp))}
        }
    }
}

@Composable
fun HistoryPhotoPage(id:Long,model:MealViewModel,back:()->Unit){
    var loading by remember(id){mutableStateOf(true)}
    var photo by remember(id){mutableStateOf<Bitmap?>(null)}
    val view by model.view.collectAsState()
    val meal=view.snapshot.history.firstOrNull { it.id==id }
    LaunchedEffect(id){photo=model.mealPhoto(id);loading=false}
    ScreenColumn {
        EditorHeader("餐食详情",back)
        if(meal!=null) {
            Text(meal.dishName,style=MaterialTheme.typography.headlineMedium)
            Muted("${meal.storeName} · ${meal.mode.title}")
            QuietText("${longTime.format(Instant.ofEpochMilli(meal.eatenAt))} · ${meal.mealType.title} · 云端日记")
        }
        val current=photo
        if(current==null){
            if(loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            else EmptyCard("暂时无法查看照片","联网后再打开这条记录，可以从服务端加载。")
        }else Image(current.asImageBitmap(),"服务端用餐记录照片",
            Modifier.fillMaxWidth().heightIn(max=290.dp).clip(MaterialTheme.shapes.large),contentScale=ContentScale.Fit)
        if(meal!=null){
            NutritionPanel(meal.kcal,meal.protein,meal.carbs,meal.fat,meal.fiber,
                "${meal.grams} 克 · 实付 ${price(meal.totalCents)}"+if(meal.mode==Mode.DELIVERY)"，含配送费 ${price(meal.deliveryCents)}" else "")
        }
        Spacer(Modifier.height(20.dp))
    }
}
