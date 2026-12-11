package com.fandian.mobile

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.Image
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Choices(labels:List<String>,chosen:String,select:(String)->Unit) {
    val c=MaterialTheme.colorScheme
    val grid=labels.size==6 && chosen.isBlank()
    val columns=if(spaciousText() || LocalConfiguration.current.screenWidthDp<352)2 else 3
    FlowRow(Modifier.fillMaxWidth().selectableGroup(),horizontalArrangement=Arrangement.spacedBy(7.dp),
        verticalArrangement=Arrangement.spacedBy(3.dp),maxItemsInEachRow=if(grid)columns else Int.MAX_VALUE) {
        labels.forEach { label ->
            val on=label==chosen
            Box((if(grid)Modifier.weight(1f) else Modifier).clip(RoundedCornerShape(13.dp)).selectable(on,role=Role.RadioButton,onClick={select(label)})
                .heightIn(min=48.dp),contentAlignment=Alignment.Center){
                Row((if(grid)Modifier.fillMaxWidth() else Modifier).clip(RoundedCornerShape(12.dp)).background(if(on)c.primaryContainer else c.surfaceVariant)
                    .padding(horizontal=if(grid)6.dp else 11.dp,vertical=9.dp),verticalAlignment=Alignment.CenterVertically,
                    horizontalArrangement=Arrangement.Center) {
                    if(on) Icon(Icons.Outlined.Check,null,Modifier.padding(end=3.dp).size(15.dp),tint=c.primary)
                    Text(label,style=MaterialTheme.typography.labelLarge,color=if(on)c.primary else c.onSurface)
                }
            }
        }
    }
}

@Composable
private fun CaptureGuide(){
    Box(Modifier.fillMaxWidth().height(230.dp).clip(MaterialTheme.shapes.large)) {
        AssetPhoto("photos/noodles.jpg",Modifier.matchParentSize(),"牛肉面构图示意图")
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(Color.Black.copy(.1f),
            Color.Transparent,Color.Black.copy(.76f)))))
        Icon(Icons.Outlined.CropFree,null,Modifier.size(82.dp).align(Alignment.Center),tint=Color.White)
        Text("拍摄示意",Modifier.align(Alignment.TopEnd).padding(12.dp).clip(RoundedCornerShape(12.dp))
            .background(Color.Black.copy(.64f)).padding(horizontal=9.dp,vertical=5.dp),style=MaterialTheme.typography.labelMedium,color=Color.White)
        Text("让食物和餐具完整入镜",Modifier.align(Alignment.BottomCenter).padding(16.dp),
            style=MaterialTheme.typography.titleMedium,color=Color.White)
    }
}

@Composable
private fun IntakeFooter(kcal:Double?,saving:Boolean,ready:Boolean,error:String,submit:()->Unit){
    val c=MaterialTheme.colorScheme
    Surface(color=c.surface,shadowElevation=6.dp) {
        Column(Modifier.fillMaxWidth().padding(horizontal=18.dp,vertical=10.dp),verticalArrangement=Arrangement.spacedBy(7.dp)){
            if(error.isNotBlank())Text(error,Modifier.semantics { liveRegion=LiveRegionMode.Polite },
                style=MaterialTheme.typography.labelLarge,color=c.error)
            if(spaciousText() && error.isBlank()) Text(kcal?.let { "约 ${it.display()} 千卡" } ?: "暂未估算",
                style=MaterialTheme.typography.labelLarge,color=c.primary)
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
                if(!spaciousText())Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(2.dp)){
                    QuietText("本次摄入")
                    if(kcal==null)Text("暂未估算",style=MaterialTheme.typography.titleMedium)
                    else NumberText("约 ${kcal.display()} 千卡",if(kcal>=10000 || LocalConfiguration.current.screenWidthDp<360)15 else 18,c.primary)
                }
                Button(submit,enabled=ready&&!saving,modifier=Modifier.then(if(spaciousText())Modifier.fillMaxWidth() else Modifier.weight(1.1f))
                    .heightIn(min=52.dp).testTag("quick-save"),contentPadding=PaddingValues(horizontal=10.dp,vertical=10.dp),
                    shape=RoundedCornerShape(16.dp)){
                    Text(if(saving)"正在保存…" else "保存到本机")
                }
            }
        }
    }
}

@Composable
internal fun NutritionPanel(energy:Double?, p:Double?, c:Double?, f:Double?, fiber:Double?, note:String) {
    Surface(color=MaterialTheme.colorScheme.primaryContainer,shape=MaterialTheme.shapes.large,modifier=Modifier.fillMaxWidth()){
        Column(Modifier.padding(18.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Text("本次摄入估算",style=MaterialTheme.typography.labelLarge)
            NumberText(energy?.let { "${it.display()} 千卡" } ?: "热量待补充",26,MaterialTheme.colorScheme.onPrimaryContainer)
            if(p!=null || c!=null || f!=null || fiber!=null) {
                val portions=listOf("蛋白质" to p,"碳水" to c,"脂肪" to f,"膳食纤维" to fiber)
                portions.chunked(if(spaciousText()||LocalConfiguration.current.screenWidthDp<354)2 else 4).forEach { columns ->
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(5.dp)){
                        columns.forEach { (label,v) ->
                            Column(Modifier.weight(1f)){
                                Text(label,style=MaterialTheme.typography.labelMedium)
                                Text(v?.let { "${it.display()} 克" } ?: "—",style=MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }
            }
            QuietText(note)
        }
    }
}

@Composable
fun QuickFoodPage(manualStart:Boolean,saving:Boolean,model:MealViewModel,back:()->Unit,saved:()->Unit) {
    val context=LocalContext.current.applicationContext
    val catalog=remember { FoodAssets.catalog(context) }
    val scope=rememberCoroutineScope()
    val entryId=rememberSaveable { newId() }
    var manual by rememberSaveable { mutableStateOf(manualStart) }
    var photoPath by rememberSaveable { mutableStateOf("") }
    var lastPhoto by rememberSaveable { mutableStateOf("") }
    var tray by rememberSaveable { mutableStateOf(false) }
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var loading by remember { mutableStateOf(false) }
    var guess by remember { mutableStateOf<FoodGuess?>(null) }
    var fail by rememberSaveable { mutableStateOf("") }
    var name by rememberSaveable { mutableStateOf("") }
    var drink by rememberSaveable { mutableStateOf(false) }
    var attempted by rememberSaveable { mutableStateOf(false) }
    var discard by rememberSaveable { mutableStateOf(false) }
    var amount by rememberSaveable { mutableStateOf("") }
    var unitBasis by rememberSaveable { mutableStateOf("") }
    var manualAmount by rememberSaveable { mutableStateOf(false) }
    var milk by rememberSaveable { mutableStateOf("") }
    var sugar by rememberSaveable { mutableStateOf("") }
    var oil by rememberSaveable { mutableStateOf("") }
    var cost by rememberSaveable { mutableStateOf("") }
    var occasion by rememberSaveable { mutableStateOf(nowMeal().title) }
    var override by rememberSaveable { mutableStateOf("") }
    var extra by rememberSaveable { mutableStateOf(false) }
    var provenance by rememberSaveable { mutableStateOf("") }
    var reviewJson by rememberSaveable { mutableStateOf("") }
    var weighed by rememberSaveable { mutableStateOf(false) }
    var calibration by remember { mutableStateOf<Int?>(null) }
    var plate by remember { mutableStateOf<PlateReading?>(null) }
    var edits by rememberSaveable { mutableIntStateOf(0) }
    val review=remember(reviewJson){ VisionReview.parse(reviewJson) }
    val matched=catalog.match(name)?.takeIf { it.drink==drink }
    val fromReview=review?.takeIf { it.name==name.trim() && it.drink==drink && !manual }
    val unit=if(drink) "毫升" else "克"
    fun clearAdditions(){
        unitBasis=""; milk=""; sugar=""; oil=""; override=""; provenance=""; reviewJson=""; weighed=false; calibration=null
    }
    fun pick(food:FoodRef,retainPortion:Boolean=false) {
        val sameKind=drink==food.drink
        clearAdditions()
        drink=food.drink
        name=food.name
        if(!retainPortion || !manualAmount || !sameKind) {
            amount=food.portion.toString()
            manualAmount=false
        }
        edits++
    }
    fun chooseAmount(value:String) {
        amount=value
        unitBasis=""
        weighed=false
        manualAmount=true
        edits++
    }

    LaunchedEffect(photoPath,manual){
        if(photoPath.isBlank() || manual) { loading=false; return@LaunchedEffect }
        val before=edits
        loading=true
        val captured=withContext(Dispatchers.IO){ PhotoFiles.read(context,photoPath) }
        bitmap=captured
        if(captured==null){ fail="照片读取失败，请重拍或手动记录。"; loading=false; return@LaunchedEffect }
        plate=withContext(Dispatchers.Default){ FoodVision.readPlate(captured) }
        val result=try {
            withContext(Dispatchers.Default) { DeviceVision(context).use { it.classify(captured) } }
        } catch(e:CancellationException) { throw e }
        catch(_:Exception) { null }
        catch(_:LinkageError) { null }
        guess=result
        if(result==null) fail="本机识别暂不可用。可以直接输入名称和份量。"
        if(lastPhoto!=photoPath && edits==before && result!=null && !result.uncertain && name.isBlank()) {
            pick(result.choices.first())
            provenance="本机识别"
        }
        lastPhoto=photoPath
        loading=false
    }

    LaunchedEffect(plate,matched,fromReview,manual) {
        calibration=null
        val current=plate
        val item=matched
        if(current!=null && item!=null && !manual && !drink && fromReview==null) {
            val value=calibratedGrams(current,item,catalog,model.view.value.deviceMeals)
            calibration=value
            if(!manualAmount && value!=null) amount=value.toString()
        }
    }

    val qty=amount.toIntOrNull()?.takeIf { it in 1..5000 }
    val baseMilk=if(fromReview==null && drink) ((matched?.milkShare ?: 0.0)*(qty ?: 0)).roundToInt() else 0
    val milkMl=if(drink && fromReview==null) milk.ifBlank { baseMilk.toString() }.toIntOrNull() else 0
    val sugarG=if(drink) sugar.ifBlank { "0" }.toIntOrNull() else 0
    val oilG=if(drink) 0 else oil.ifBlank { "0" }.toIntOrNull()
    val validExtras=milkMl!=null && milkMl in 0..(qty?:0) && sugarG!=null && sugarG in 0..250 && oilG!=null && oilG in 0..200
    val reference=if(qty!=null && validExtras) {
        when {
            fromReview!=null -> fromReview.at(qty) + catalog.match("白糖")!!.at(sugarG!!.toDouble()) +
                catalog.match("食用油")!!.at(oilG!!.toDouble())
            matched!=null -> catalog.estimate(matched,qty,milkMl!!,sugarG!!,oilG!!)
            else -> null
        }
    } else null
    val labelKcal=override.toDoubleOrNull()?.takeIf { it.isFinite() && it in 0.0..50000.0 }
    val kcal=if(override.isNotBlank()) labelKcal else reference?.kcal
    val source=when {
        override.isNotBlank() -> "热量按整份填写" + if(reference!=null) "，营养素另按食物估算" else ""
        fromReview!=null -> "OpenAI 看图估算，按确认份量换算"
        matched!=null -> "按${matched.name}的参考成分换算 · USDA ${matched.fdc}"
        else -> "本机食物库没有匹配项，可填整份热量或先记名称和份量。"
    }
    val error=when {
        name.isBlank() -> "请填写名称或选择一种食物。"
        qty==null -> "请输入 1 到 5000 之间的整数$unit。"
        !validExtras -> if(drink) "奶量不能超过总容量，加糖量应在 0 到 250 克之间。" else "用油量应在 0 到 200 克之间。"
        override.isNotBlank() && labelKcal==null -> "请检查热量，单位为千卡。"
        cost.isNotBlank() && yuan(cost)==null -> "金额请填 0 到 999 元，最多两位小数。"
        !manual && photoPath.isNotBlank() && bitmap==null -> "请重新拍照或切换到手动记录。"
        else -> ""
    }
    val c=MaterialTheme.colorScheme
    val canWeigh=unitBasis.isBlank() && !manual && !drink && matched!=null && fromReview==null && plate!=null && manualAmount && qty!=null
    val photoOnly=!manual && photoPath.isBlank()
    val dirty=name.isNotBlank() || amount.isNotBlank() || cost.isNotBlank() || photoPath.isNotBlank() || override.isNotBlank()
    fun close(){ if(!saving){if(dirty)discard=true else back()} }
    if(tray && bitmap != null) {
        TrayMealPage(bitmap!!, catalog, model, entryId, occasion, cost, {tray=false}, saved)
        return
    }
    BackHandler { close() }
    if(discard)AlertDialog(onDismissRequest={discard=false},title={Text("放弃这条记录？")},
        text={Text("本次填写的内容尚未保存。")},confirmButton={TextButton({discard=false;back()}){
            Text("放弃记录",color=c.error)}},dismissButton={TextButton({discard=false}){Text("继续填写")}})
    val keyboardUp=WindowInsets.ime.getBottom(androidx.compose.ui.platform.LocalDensity.current)>0
    Column(Modifier.fillMaxSize(),horizontalAlignment=Alignment.CenterHorizontally) {
      if(!keyboardUp || LocalConfiguration.current.screenHeightDp>=620) {
        Row(Modifier.widthIn(max=580.dp).fillMaxWidth().padding(horizontal=12.dp),verticalAlignment=Alignment.CenterVertically) {
            IconButton({close()}){Icon(Icons.AutoMirrored.Outlined.ArrowBack,"返回")}
            Text("记一餐",Modifier.weight(1f).semantics{heading()},style=MaterialTheme.typography.headlineMedium)
            Capsule("仅本机")
        }
      }
      Box(Modifier.fillMaxWidth().weight(1f)){
       ScreenColumn {
        SwitchBar(listOf("拍照识别","手动记录"),if(manual)1 else 0,Modifier.fillMaxWidth(),tag={"entry-mode-$it"}) { index ->
            if(!saving && manual!=(index==1)) {
                manual=index==1
                if(manual && reviewJson.isNotBlank()) { reviewJson=""; provenance="" }
                fail=""
                attempted=false
            }
        }
        if(!manual) {
            val preview=bitmap
            if(preview==null) {
                CaptureGuide()
            } else Image(preview.asImageBitmap(),"本次餐食照片",Modifier.fillMaxWidth().height(172.dp)
                .clip(MaterialTheme.shapes.large),contentScale=ContentScale.Crop)
            PhotoActions({fail=it}) { image ->
                scope.launch {
                    loading=true
                    val path=runCatching { withContext(Dispatchers.IO){ PhotoFiles.persistDraft(context,image) } }.getOrNull()
                    if(path==null){fail="暂时无法保存这张照片，请重新拍摄。";loading=false}
                    else {
                        if(photoPath.isNotBlank()) {
                            clearAdditions()
                            name="";amount="";manualAmount=false
                        }
                        fail="";guess=null;plate=null;bitmap=image;photoPath=path
                    }
                }
            }
            if(loading){
                LinearProgressIndicator(Modifier.fillMaxWidth())
                QuietText("正在手机上识别…")
            }
            if(bitmap!=null && !loading) OutlinedButton({tray=true},Modifier.fillMaxWidth().testTag("scan-tray")) {
                Text("识别照片里的多种食物")
            }
            guess?.let { g ->
                if(kcal!=null && qty!=null && name.isNotBlank()){
                    Text("$name  ·  $qty $unit  ·  约 ${kcal.display()} 千卡",style=MaterialTheme.typography.titleMedium,
                        color=MaterialTheme.colorScheme.primary)
                }
                QuietText(when {
                    g.uncertain -> "这张图不太确定，请点选或填写名称。"
                    fromReview!=null -> "已采用 OpenAI 估算，也可改选本机候选项。"
                    calibration!=null && !manualAmount -> "本机识别结果 · 已比对你称过的参考照"
                    manualAmount -> "本机识别结果 · 已按填写的份量换算"
                    else -> "本机识别结果 · 按参考份量试算，请核对"
                })
                Choices(g.choices.map { it.name },matched?.name.orEmpty()){ label ->
                    pick(g.choices.first { it.name==label },true)
                    provenance="本机识别后确认"
                }
            }
            if(fail.isNotEmpty()) Text(fail,color=MaterialTheme.colorScheme.error)
            if(preview==null && !loading) {
                Panel {
                    Text("拍照小提示",style=MaterialTheme.typography.titleMedium)
                    Muted("一次拍一份食物或一杯饮料。尽量从上方拍摄，避开反光和遮挡。")
                    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(7.dp)) {
                        Icon(Icons.Outlined.Lock,null,Modifier.size(16.dp),tint=c.primary)
                        QuietText("默认在手机上识别，不会自动上传照片。")
                    }
                }
            }
            if(preview!=null && !loading) key(photoPath) {
                if(!model.view.value.guest) VisionReviewAction(preview) { result ->
                    clearAdditions()
                    reviewJson=result.json()
                    name=result.name;drink=result.drink;amount=result.amount.toString();manualAmount=false
                    provenance="OpenAI 复核";edits++
                }
            }
        }
        if(!photoOnly) {
        Panel {
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            if(!spaciousText())Text(if(drink)"喝了什么" else "吃了什么",style=MaterialTheme.typography.titleMedium,modifier=Modifier.weight(1f))
            listOf(false,true).forEach { isDrink ->
                FilterChip(drink==isDrink,{
                    if(drink!=isDrink){
                        drink=isDrink;clearAdditions();edits++
                        if(catalog.match(name)!=null)name=""
                        amount="";manualAmount=false
                    }
                },label={Text(if(isDrink) "饮品" else "食物")},modifier=Modifier.heightIn(min=48.dp))
            }
        }
        Field(if(drink)"饮品名称" else "食物名称",name,{ input ->
            if(input.length<=60){
                val old=catalog.match(name)
                val item=catalog.match(input)
                if(item!=old || fromReview!=null) clearAdditions()
                name=input; edits++
                if(item!=null) {
                    if(!manualAmount || drink!=item.drink) { amount=item.portion.toString();manualAmount=false }
                    drink=item.drink
                } else if(old!=null && !manualAmount) amount=""
            }
        },tag="quick-name")
        val suggestions=if(name.isBlank()) (if(drink) listOf("纯牛奶","拿铁","奶茶","豆浆","美式咖啡","白水")
            else listOf("米饭","鸡蛋","面条","鸡胸肉","苹果","水饺")).mapNotNull(catalog::match)
            else catalog.suggestions(name,drink)
        if(suggestions.isNotEmpty() && (matched==null || suggestions.size>1)) {
            Choices(suggestions.map { it.name },matched?.name.orEmpty()){ label -> pick(suggestions.first { it.name==label },true) }
        }
        }
        if(name.isNotBlank() || amount.isNotBlank()) {
        Panel {
        Text(if(drink)"喝了多少" else "吃了多少",style=MaterialTheme.typography.titleMedium)
        Field(if(drink)"容量（毫升）" else "份量（克）",amount,{chooseAmount(it)},tag="quick-amount",keyboard=KeyboardType.Number)
        PortionUnits(unit,whole=false){ converted->chooseAmount(converted.total.toString());unitBasis=converted.basis }
        if(unitBasis.isNotBlank())QuietText(unitBasis)
        val presets=if(drink)listOf(250,330,500) else listOf(100,150,200)
        Choices(presets.map { "$it$unit" },"$amount$unit"){ chooseAmount(it.removeSuffix(unit)) }
        if(fromReview!=null) {
            QuietText("看图估计约 ${fromReview.amount} $unit。${fromReview.note}")
        } else if(matched!=null){
            QuietText((calibration?.let { "对比近期实称照估计约 $it 克，请核对餐具和份量。" }
                ?: "参考份量 ${matched.portion} $unit，请按实际吃下的量修改。") +
                if(drink) "液体按每毫升约 1 克换算。" else "")
            when(matched.name){
                "奶茶","拿铁" -> QuietText("默认牛奶占 ${(matched.milkShare*100).roundToInt()}%，未计额外糖和小料。")
                "面条","米粉" -> QuietText("按熟主食估算，浇头和汤料可另记。")
                "水饺" -> QuietText("采用冷冻猪肉饺参考值，馅料和煮制方式会影响结果。")
                else -> Unit
            }
        }
        if(canWeigh) {
            Row(Modifier.fillMaxWidth().toggleable(weighed,role=Role.Checkbox,onValueChange={weighed=it})
                .heightIn(min=48.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
                Checkbox(weighed,null)
                Text("这是秤上净重，留作同款餐具的参考",style=MaterialTheme.typography.bodyMedium)
            }
        }
        if(matched!=null || fromReview!=null){
            if(drink) {
                if(fromReview==null && matched?.name!="纯牛奶")
                    Field("其中牛奶（毫升，默认 $baseMilk）",milk,{milk=it},tag="quick-milk",keyboard=KeyboardType.Number)
                Field(if(fromReview==null)"额外加糖（克）" else "估算之外再加糖（克）",sugar,{sugar=it},tag="quick-sugar",keyboard=KeyboardType.Number)
            } else {
                Field("额外用油（克，可不填）",oil,{oil=it},tag="quick-oil",keyboard=KeyboardType.Number)
            }
        }
        }
        if(reference!=null || qty!=null) NutritionPanel(kcal,reference?.protein,reference?.carbs,reference?.fat,reference?.fiber,source)
        Panel {
        if(matched==null && fromReview==null) QuietText("食物库里暂无匹配项。可以填写包装上的整份热量，也可以只记份量。")
        if(reference==null || extra) Field("整份热量（千卡，选填）",override,{override=it},tag="quick-kcal",keyboard=KeyboardType.Decimal)
        if(reference!=null) TextButton({extra=!extra}){
            Text(if(extra)"收起热量填写" else if(override.isNotBlank())"已用包装热量 · 修改" else "按包装标签填写热量")
        }
        Text("餐次与花费",style=MaterialTheme.typography.titleMedium)
        val mealNames=listOf("早餐","午餐","晚餐","加餐")
        SwitchBar(mealNames,mealNames.indexOf(occasion),Modifier.fillMaxWidth()){ occasion=mealNames[it] }
        Field("实付（元，选填）",cost,{cost=it},tag="quick-price",keyboard=KeyboardType.Decimal)
        }
        QuietText("仅存这台手机，计入日记和推荐，换机后不会自动同步。")
        } else if(manual) {
            val recent by model.view.collectAsState()
            val previous=recent.deviceMeals.filter { it.drink==drink && it.parts.isNullOrEmpty() }.distinctBy { it.name }.take(4)
            if(previous.isNotEmpty()) {
                SectionTitle("最近记录")
                Surface(color=c.surface,shape=MaterialTheme.shapes.large){
                    Column {
                        previous.forEach { row ->
                            ListAction(if(drink)Icons.Outlined.LocalCafe else Icons.Outlined.Restaurant,"${row.name} · ${row.amountText}",
                                "使用上次的名称和份量",Modifier.testTag("reuse-${row.id}")) {
                                clearAdditions();name=row.name;amount=row.amount.toString();manualAmount=true;edits++
                            }
                        }
                    }
                }
            } else Muted("输入任意名称也能记录。没有匹配项时，可按包装填写整份热量。")
        }
        }
        Spacer(Modifier.height(10.dp))
       }
      }
      if(!photoOnly && (name.isNotBlank() || amount.isNotBlank())){
        val picture=if(manual)null else bitmap
        IntakeFooter(kcal,saving,!loading || manual,if(attempted)error else "") {
            attempted=true
            if(error.isNotBlank())return@IntakeFooter
            val notes=buildList {
                if(unitBasis.isNotBlank())add(unitBasis)
                if(provenance.isNotBlank()) add(provenance)
                if(fromReview!=null) add(fromReview.note)
                if(canWeigh && weighed) add("本人实称参考")
                else if(calibration!=null && !manualAmount) add("按本机实称照估量")
                else if(!manualAmount && fromReview==null && matched!=null) add("使用参考份量")
                if((milkMl?:0)>0 && matched!=null) add("含牛奶 $milkMl 毫升")
                if((sugarG?:0)>0 && reference!=null) add("额外加糖 $sugarG 克")
                if((oilG?:0)>0 && reference!=null) add("额外用油 $oilG 克")
            }.joinToString(" · ")
            model.saveLocal(DeviceMeal(entryId,System.currentTimeMillis(),name.trim(),checkNotNull(qty),drink,occasion,
                yuan(cost),kcal,reference?.protein,reference?.carbs,reference?.fat,reference?.fiber,source,notes,picture!=null,if(canWeigh && weighed)plate else null),picture,saved)
        }
      }
    }
}

@Composable
fun LocalDetailPage(meal:DeviceMeal?,model:MealViewModel,back:()->Unit) {
    ScreenColumn {
        val view by model.view.collectAsState()
        val synced=view.snapshot.syncedDiary.orEmpty().firstOrNull { it.id==meal?.id }
        EditorHeader(if(synced==null)"本机记录" else "已同步记录",back)
        if(meal==null){QuietText("暂时没有读到这条记录。");return@ScreenColumn}
        Text(meal.name,style=MaterialTheme.typography.headlineMedium)
        QuietText(listOfNotNull(meal.occasion,meal.amountText,meal.priceCents?.let(::price)).joinToString(" · "))
        if(meal.photo) {
            var photo by remember(meal.id){mutableStateOf<Bitmap?>(null)}
            var loading by remember(meal.id){mutableStateOf(true)}
            LaunchedEffect(meal.id){ photo=runCatching { model.devicePhoto(meal.id) }.getOrNull();loading=false }
            val image=photo
            if(image!=null)Image(image.asImageBitmap(),"本机记录照片",Modifier.fillMaxWidth().heightIn(max=370.dp)
                .clip(MaterialTheme.shapes.large),contentScale=ContentScale.Fit)
            else if(loading) LinearProgressIndicator(Modifier.fillMaxWidth()) else QuietText("照片暂时无法打开。")
        }
        NutritionPanel(meal.kcal,meal.protein,meal.carbs,meal.fat,meal.fiber,meal.source)
        meal.parts.orEmpty().forEach { QuietText(it.description + if(it.eatenPercent<100) " · 食用了 ${it.eatenPercent}%" else "") }
        if(meal.supplements.isNotBlank()) QuietText(meal.supplements)
        DiarySyncControls(meal,synced,view,model)
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun DiarySyncControls(meal:DeviceMeal,synced:SyncedEntry?,view:MealState,model:MealViewModel) {
    var confirm by rememberSaveable(meal.id) { mutableStateOf(false) }
    var correcting by rememberSaveable(meal.id) { mutableStateOf(false) }
    var energy by rememberSaveable(meal.id) { mutableStateOf("") }
    var base by rememberSaveable(meal.id) { mutableLongStateOf(0L) }
    val allowed=view.snapshot.syncedDiary!=null
    if(synced==null) {
        QuietText(if(allowed)"当前仅在本机。同步后，同账号其他设备可查看份量与营养。"
            else if(view.guest)"保存在本机游客日记中。" else "仅在本机。当前服务未提供饮食日记同步。")
        if(allowed) OutlinedButton({confirm=true},Modifier.fillMaxWidth().heightIn(min=50.dp)
            .testTag("sync-entry"),enabled=!view.offline && !view.busy){Text("同步到账号")}
    } else {
        QuietText("已同步 · 版本 ${synced.revision}。同一条餐食只计入一次。")
        TextButton({base=synced.revision;energy=synced.food.kcal?.display().orEmpty();correcting=true},
            enabled=!view.offline && !view.busy,modifier=Modifier.testTag("edit-synced-kcal")){Text("修正整份热量")}
    }
    if(confirm) AlertDialog(onDismissRequest={confirm=false},title={Text("同步这条餐食？")},
        text={Text(if(meal.parts.isNullOrEmpty())"将餐名、用餐时间、实际份量、金额、营养和备注保存到当前账号。照片留在手机。"
            else "将这一餐的各项名称、份量、食用比例、标签热量和整餐合计保存到当前账号。照片与实称参考留在手机。")},
        confirmButton={TextButton({confirm=false;model.syncDiary(meal.id,DiaryChange(0,meal.forSync()))}){Text("确认同步")}},
        dismissButton={TextButton({confirm=false}){Text("取消")}})
    if(correcting && synced!=null) {
        val value=energy.toDoubleOrNull()?.takeIf{it.isFinite() && it in 0.0..50000.0}
        val changed=synced.revision!=base
        AlertDialog(onDismissRequest={if(!view.busy)correcting=false},title={Text(if(changed)"同一餐在另一端有修改" else "修正整份热量")},text={
            Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
                if(changed) QuietText("另一端当前为 "+(synced.food.kcal?.let { it.display()+" 千卡" } ?: "未填热量")+"。下方保留了你刚输入的值。")
                else QuietText("仅修改这份餐食的热量，其他营养素保留原值。")
                Field("整份热量（千卡）",energy,{energy=it},tag="sync-kcal",keyboard=KeyboardType.Decimal)
            }
        },confirmButton={TextButton({model.syncDiary(meal.id,DiaryChange(if(changed)synced.revision else base,
            synced.food.copy(kcal=value))){correcting=false}},enabled=!view.busy && !view.offline && value!=null && energy.matches(Regex("[0-9]+(\\.[0-9]{1,3})?"))){Text(if(changed)"采用我的修正" else "保存修正")}},
            dismissButton={TextButton({correcting=false},enabled=!view.busy){Text(if(changed)"保留另一端的值" else "取消")}})
    }
}
