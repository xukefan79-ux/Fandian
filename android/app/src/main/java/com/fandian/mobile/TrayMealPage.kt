package com.fandian.mobile

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.clickable
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.launch
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.google.gson.Gson
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private data class TrayRow(val key:String, val region:FoodRegion?, val part:MealPart,
    val choices:List<String>, val basis:String, val uncertain:Boolean,val reading:PlateReading?,val framing:String?,val weighed:Boolean=false,val converted:Boolean=false)

@Composable
internal fun TrayMealPage(image:Bitmap, catalog:FoodCatalog, model:MealViewModel, entryId:String,
                          initialOccasion:String, initialPrice:String, back:()->Unit, saved:()->Unit) {
    val context=LocalContext.current.applicationContext
    val gson=remember { Gson() }
    var state by rememberSaveable(entryId) { mutableStateOf("") }
    val rows=remember(state) { if(state.isEmpty()) emptyList() else gson.fromJson(state,Array<TrayRow>::class.java).toList() }
    fun replace(list:List<TrayRow>) { state=gson.toJson(list) }
    var scanError by remember { mutableStateOf(false) }
    var scanning by remember { mutableStateOf(false) }
    val scope=rememberCoroutineScope()
    var pickingSpot by rememberSaveable { mutableStateOf(false) }
    var spotting by remember { mutableStateOf(false) }
    var pendingSpot by rememberSaveable { mutableStateOf("") }
    var spotMessage by rememberSaveable { mutableStateOf("") }
    var editKey by rememberSaveable { mutableStateOf("") }
    var price by rememberSaveable { mutableStateOf(initialPrice) }
    var occasion by rememberSaveable { mutableStateOf(initialOccasion) }
    var confirmExit by rememberSaveable { mutableStateOf(false) }
    val view by model.view.collectAsState()
    LaunchedEffect(image) {
        if(state.isNotEmpty())return@LaunchedEffect
        scanning=true
        try {
            val found=withContext(Dispatchers.Default) {
                DeviceVision(context).use { it.scanTray(context,image,catalog,model.view.value.deviceMeals) }
            }
            replace(found.map { hit ->
                val food=hit.guess.choices.first()
                TrayRow(newId(),hit.region,MealPart(food.name,hit.calibrated?:food.portion,if(food.drink)"ml" else "g",100),
                    hit.guess.choices.map { it.name },if(hit.calibrated!=null)"同盘实称参考" else "常见份量",hit.guess.uncertain,hit.reading,hit.framing)
            })
        } catch(e:CancellationException){throw e}
        catch(_:Exception){scanError=true;replace(emptyList())}
        catch(_:LinkageError){scanError=true;replace(emptyList())}
        finally { scanning=false }
    }
    val counted=remember(rows) { rows.filterNot { it.uncertain } }
    val totals=remember(counted) { catalog.trayTotals(counted.map { it.part }) }
    val nutrients=totals.macros
    val totalEnergy=totals.kcal
    fun leave() { if(!view.savingLocal) { if(rows.isEmpty())back() else confirmExit=true } }
    BackHandler { if(pickingSpot)pickingSpot=false else leave() }
    fun identifySpot(x:Float,y:Float) {
        if(spotting || !pickingSpot)return
        pickingSpot=false
        spotting=true
        spotMessage=""
        scope.launch {
            try {
                val side=minOf(image.width,image.height)*.36f
                val w=side/image.width
                val h=side/image.height
                val left=(x-w/2).coerceIn(0f,1-w)
                val top=(y-h/2).coerceIn(0f,1-h)
                val box=FoodRegion(left,top,left+w,top+h)
                val (guess,reading)=withContext(Dispatchers.Default) {
                    val crop=box.crop(image)
                    try { DeviceVision(context).use { it.classify(crop) } to FoodVision.readPlate(crop) }
                    finally { if(crop!==image)crop.recycle() }
                }
                val food=guess.choices.firstOrNull()?.takeUnless { guess.background }
                val measured=food?.let { calibratedGrams(reading,it,catalog,model.view.value.deviceMeals,"point") }
                val part=MealPart(food?.name.orEmpty(),measured?:food?.portion?:100,if(food?.drink==true)"ml" else "g",100)
                pendingSpot=gson.toJson(TrayRow(newId(),box,part,guess.choices.map { it.name },if(measured==null)"点选区域 · 常见份量" else "同区域实称参考",guess.uncertain,reading,"point"))
                editKey="spot"
            } catch(e:CancellationException){throw e}
            catch(_:Exception){spotMessage="这个区域暂时识别失败，可手动添加。"}
            catch(_:LinkageError){spotMessage="本机模型暂时不可用，可手动添加。"}
            finally { spotting=false }
        }
    }
    ScreenColumn {
        EditorHeader("核对整餐",::leave)
        if(!scanning && rows.size<12) TextButton({pickingSpot=!pickingSpot},enabled=!spotting,
            modifier=Modifier.testTag("tray-pick")) {
            Text(if(pickingSpot)"取消选点" else "点图补识别")
        }
        if(pickingSpot)QuietText("轻点照片中漏识别的食物中心。")
        if(spotting)LinearProgressIndicator(Modifier.fillMaxWidth())
        if(spotMessage.isNotBlank())QuietText(spotMessage)
        BoxWithConstraints(Modifier.fillMaxWidth(),contentAlignment=androidx.compose.ui.Alignment.Center) {
        val ratio=image.width.toFloat()/image.height
        BoxWithConstraints(Modifier.width(minOf(maxWidth,380.dp*ratio)).height(minOf(380.dp,maxWidth/ratio))
            .testTag("tray-image").pointerInput(pickingSpot) {
                if(pickingSpot)detectTapGestures { identifySpot(it.x/size.width,it.y/size.height) }
            }) {
            Image(image.asImageBitmap(),"整餐照片与候选区域",Modifier.fillMaxSize(),contentScale=ContentScale.FillBounds)
            rows.forEachIndexed { i,row -> row.region?.let { box ->
                Box(Modifier.offset(x=maxWidth*box.left,y=maxHeight*box.top)
                    .size(maxWidth*(box.right-box.left),maxHeight*(box.bottom-box.top)).border(2.dp,Color.White)) {
                    Text(" ${i+1} ",Modifier.background(Color(0xD522342C)).clickable(enabled=!pickingSpot){editKey=row.key}.padding(4.dp),color=Color.White)
                }
            } }
        }
        }
        when {
            scanning -> { LinearProgressIndicator(Modifier.fillMaxWidth());QuietText("正在手机上分区域识别…") }
            scanError -> QuietText("分区域识别未完成，可以手动添加照片里的食物。")
            rows.isEmpty() -> QuietText("没有可确认的候选，请添加照片里的食物。")
            else -> QuietText("按编号核对名称和份量。常见份量可按实物调整，漏识别的食物可手动添加。")
        }
        rows.forEachIndexed { index,row ->
            OutlinedButton({editKey=row.key},Modifier.fillMaxWidth().testTag("tray-item-$index")) {
                Column(Modifier.fillMaxWidth().padding(vertical=5.dp)) {
                    Text("${index+1}   ${row.part.description}",style=MaterialTheme.typography.titleMedium)
                    QuietText(listOfNotNull(if(row.uncertain)"类别待核对" else null,row.basis,"食用 ${row.part.eatenPercent}%").joinToString(" · "))
                }
            }
        }
        if(!scanning && rows.size<12) TextButton({pendingSpot="";editKey="new"},Modifier.testTag("tray-add")) { Text("添加漏识别的食物") }
        if(rows.isNotEmpty()) {
            if(counted.size<rows.size)QuietText("还有 ${rows.size-counted.size} 项类别待核对，点开采用后计入本餐。")
            NutritionPanel(totalEnergy,nutrients?.protein,nutrients?.carbs,nutrients?.fat,nutrients?.fiber,
                if(totals.missingEnergy>0)"已知部分 ${totals.knownEnergy.display()} 千卡，另有 ${totals.missingEnergy} 项热量待补充"
                else "按各项确认的食用比例与参考成分合计")
            val occasions=listOf("早餐","午餐","晚餐","加餐")
            SwitchBar(occasions,occasions.indexOf(occasion)){occasion=occasions[it]}
            Field("整餐实付（元，选填）",price,{price=it},keyboard=KeyboardType.Decimal)
            if(price.isNotBlank() && yuan(price)==null) QuietText("金额请填 0 到 999 元，最多两位小数。")
            Button({
                val parts=counted.map { it.part }
                val weighed=counted.mapNotNull { row -> row.reading?.takeIf { row.weighed && row.part.unit=="g" }
                    ?.let { WeighedItem(row.part.name,row.part.amount,it,row.framing) } }
                val unitNotes=counted.mapIndexedNotNull { i,row ->
                    if(row.converted)"第${i+1}项 ${row.basis}" else null
                }.joinToString("；")
                val meal=DeviceMeal(entryId,System.currentTimeMillis(),parts.take(3).joinToString("、") { it.name }+
                    (if(parts.size>3)"等" else ""),1,false,occasion,yuan(price),totalEnergy,nutrients?.protein,
                    nutrients?.carbs,nutrients?.fat,nutrients?.fiber,"整餐逐项估算",unitNotes,true,parts=parts,weighedItems=weighed)
                model.saveLocal(meal,image,saved)
            },Modifier.fillMaxWidth().heightIn(min=52.dp).testTag("tray-save"),
                enabled=!view.savingLocal && counted.isNotEmpty() && (price.isBlank() || yuan(price)!=null)){
                Text(if(view.savingLocal)"正在保存…" else if(counted.isEmpty())"请先核对食物" else "确认 ${counted.size} 项并记为一餐")
            }
        }
        Spacer(Modifier.height(24.dp))
    }
    if(confirmExit) AlertDialog(onDismissRequest={confirmExit=false},title={Text("返回单项记录？")},
        text={Text("已调整的整餐项目将放弃。")},confirmButton={TextButton({confirmExit=false;back()}){Text("返回单项")}},
        dismissButton={TextButton({confirmExit=false}){Text("继续核对")}})
    if(editKey.isNotEmpty()) key(editKey) {
        val existing=rows.firstOrNull { it.key==editKey }
        val current=existing ?: if(editKey=="spot" && pendingSpot.isNotBlank()) gson.fromJson(pendingSpot,TrayRow::class.java) else null
        PartEditor(current,existing!=null,catalog,{editKey=""}, {
            replace(rows.filterNot { it.key==editKey });editKey=""
        }) { newRow ->
            replace(if(existing==null)rows+newRow else rows.map { if(it.key==editKey)newRow else it });editKey=""
        }
    }
}

@Composable
private fun PartEditor(row:TrayRow?, existing:Boolean, catalog:FoodCatalog, close:()->Unit, remove:()->Unit, save:(TrayRow)->Unit) {
    var name by rememberSaveable { mutableStateOf(row?.part?.name.orEmpty()) }
    var amount by rememberSaveable { mutableStateOf(row?.part?.amount?.toString().orEmpty()) }
    var percent by rememberSaveable { mutableIntStateOf(row?.part?.eatenPercent?:100) }
    val food=catalog.match(name)
    var unit by rememberSaveable { mutableStateOf(row?.part?.unit ?: "g") }
    var label by rememberSaveable { mutableStateOf(row?.part?.labelKcal?.display().orEmpty()) }
    var weighed by rememberSaveable { mutableStateOf(row?.weighed==true) }
    var basis by rememberSaveable { mutableStateOf(row?.basis.orEmpty()) }
    var convertedAmount by rememberSaveable { mutableStateOf(row?.converted==true) }
    fun changed(){ weighed=false;convertedAmount=false;basis="已手动核对" }
    val selectedUnit=food?.let { if(it.drink)"ml" else "g" } ?: unit
    val labelValue=label.toDoubleOrNull()?.takeIf { it.isFinite() && it in 0.0..50000.0 && (label.trim().toBigDecimalOrNull()?.stripTrailingZeros()?.scale() ?: 4)<=3 }
    val qty=amount.toIntOrNull()
    fun choose(selected:FoodRef) {
        if(food?.fdc==selected.fdc) { name=selected.name;return }
        changed();name=selected.name;amount=selected.portion.toString();label="";basis="常见份量"
    }
    AlertDialog(onDismissRequest=close,title={Text(if(row==null)"添加食物" else "校正这项食物")},
        text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(6.dp)) {
            Field("食物或饮品名称",name,{changed();name=it.take(80)},tag="part-name")
            val choices=if(row!=null && row.part.name==name) row.choices.mapNotNull(catalog::match)
                else catalog.foods.filter { name.isNotBlank() && (it.name.contains(name,true)||it.aliases.any { alias->alias.contains(name,true) }) }.take(3)
            choices.forEach { ref -> AssistChip({choose(ref)},label={Text(ref.name)}) }
            if(name.isNotBlank() && food==null) {
                QuietText("食物库暂无此项，可以按包装填写热量，或先记录份量。")
                SwitchBar(listOf("食物","饮品"),if(unit=="ml")1 else 0){changed();unit=if(it==1)"ml" else "g"}
            }
            if(food==null || label.isNotBlank())Field("整份热量（千卡，选填）",label,{label=it},tag="part-label",keyboard=KeyboardType.Decimal)
            Field(if(selectedUnit=="ml")"整杯容量（毫升）" else "整份重量（克）",amount,{changed();amount=it},tag="part-amount",keyboard=KeyboardType.Number)
            PortionUnits(if(selectedUnit=="ml")"毫升" else "克",whole=true){ converted->
                weighed=false;convertedAmount=true;amount=converted.total.toString();basis=converted.basis
            }
            if(basis.isNotBlank())QuietText(basis)
            if(row?.reading!=null && selectedUnit=="g" && !convertedAmount) Row(verticalAlignment=androidx.compose.ui.Alignment.CenterVertically) {
                Checkbox(weighed,{weighed=it;if(!it && basis=="本人实称")basis="已手动核对"},modifier=Modifier.testTag("part-weighed"))
                Text("整份重量已经用秤称过",style=MaterialTheme.typography.bodyMedium)
            }
            Text("实际食用 $percent%")
            Slider(percent.toFloat(),{percent=it.roundToInt()},valueRange=1f..100f,modifier=Modifier.testTag("part-ratio"))
            if(existing)TextButton(remove){Text("移出本餐")}
        }},confirmButton={TextButton({
            val part=MealPart(food?.name ?: name.trim(),checkNotNull(qty),selectedUnit,percent,labelValue)
            save(TrayRow(row?.key?:newId(),row?.region,part,row?.choices.orEmpty(),if(weighed && selectedUnit=="g")"本人实称" else basis.ifBlank { "已手动核对" },false,row?.reading,row?.framing,weighed && selectedUnit=="g",convertedAmount))
        },enabled=name.isNotBlank() && qty in 1..5000 && (label.isBlank() || labelValue!=null),modifier=Modifier.testTag("part-apply")){Text("采用")}},
        dismissButton={TextButton(close){Text("取消")}})
}
