package com.fandian.mobile

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.DirectionsWalk
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate

private fun Dish.sample():String?=when {
    name.contains("番茄") && name.contains("蛋") -> "photos/tomato_egg.jpg"
    name.contains("鸡腿") -> "photos/chicken.jpg"
    name.contains("饺") -> "photos/dumplings.jpg"
    kind==FoodGroup.NOODLES || name.contains("牛肉面") -> "photos/noodles.jpg"
    kind==FoodGroup.RICE || name.contains("米饭") -> "photos/rice_large.jpg"
    else -> null
}

@Composable
fun DishPicture(dish:Dish?,realPhoto:String,modifier:Modifier) {
    val sample=if(realPhoto.isBlank())dish?.sample() else null
    val path=realPhoto.ifBlank {sample.orEmpty()}
    Box(modifier.clip(RoundedCornerShape(15.dp)),contentAlignment=Alignment.BottomStart) {
        AssetPhoto(path,Modifier.matchParentSize(),if(sample!=null)"菜品示意图" else if(path.isNotBlank()) "餐品参考照片" else null)
        if(sample!=null) Text("示意",Modifier.padding(5.dp).clip(RoundedCornerShape(6.dp))
            .background(Color(0xBB16231C)).padding(horizontal=5.dp,vertical=1.dp),style=MaterialTheme.typography.labelMedium,color=Color.White)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TodayPage(view:MealState,mode:(Mode)->Unit,initialMealPhrase:String,clearMealPhrase:()->Unit,showProfile:()->Unit,open:(Long)->Unit,
              add:()->Unit,openDirectory:()->Unit,history:()->Unit,quick:(Boolean)->Unit,
              chatProfile:()->Unit,preferences:()->Unit,photoFor:(Dish)->String,detail:(JournalLine)->Unit) {
    val data=view.snapshot
    val chosen=view.mode ?: Mode.DINE_IN
    val stats=view.combinedStats(7)
    val period by produceState(LocalDate.now(CampusZone) to nowMeal()) {
        while (true) {
            value=LocalDate.now(CampusZone) to nowMeal()
            kotlinx.coroutines.delay(30000)
        }
    }
    val mealType=period.second
    val sessionKey="${view.session?.userId}/${period.first}/${mealType.name}/${chosen.name}"
    var conditions by key(sessionKey) { rememberSaveable { mutableStateOf(arrayListOf<MealCondition>()) } }
    var inputOpen by key(sessionKey) { rememberSaveable { mutableStateOf(false) } }
    var cheaper by rememberSaveable(sessionKey){mutableStateOf(false)}
    var faster by rememberSaveable(sessionKey){mutableStateOf(false)}
    var settingsOpen by rememberSaveable { mutableStateOf(false) }
    var mealTarget by rememberSaveable(sessionKey){mutableStateOf("")}
    var targetDraft by rememberSaveable{mutableStateOf("")}
    var selected by rememberSaveable(sessionKey,cheaper,faster,mealTarget,conditions){mutableLongStateOf(-1L)}
    if(inputOpen || initialMealPhrase.isNotEmpty()) MealConditionEditor(chosen,{inputOpen=false;clearMealPhrase()},{ additions ->
        conditions=MealConditions.merge(conditions,additions)
        if(additions.any { it.type==ConditionType.BUDGET }) cheaper=false
        if(additions.any { it.type==ConditionType.WALK || it.type==ConditionType.DELIVERY }) faster=false
        inputOpen=false
        clearMealPhrase()
    },initialText=initialMealPhrase)
    val memories=data.memories.orEmpty().map { it.content }.filter { it.active(period.first) }
    val avoid=memories.filter { it.kind==MemoryKind.ALLERGY || it.kind==MemoryKind.AVOID }.map { it.detail }
    val settings=MealConditions.apply(data.settings.copy(avoid=(data.settings.avoid+avoid).distinct()),conditions)
    val effective=settings.copy(
        budgetCents=if(cheaper)minOf(settings.budgetCents.takeIf{it>0}?:1500,1500) else settings.budgetCents,
        walkMinutes=if(faster)minOf(settings.walkMinutes,5) else settings.walkMinutes,
        deliveryMinutes=if(faster)minOf(settings.deliveryMinutes,30) else settings.deliveryMinutes)
    val suggestions=remember(data.shops,effective,data.history,stats?.targets,chosen,mealTarget,view.deviceMeals,memories) {
        Recommendation.options(data.shops,chosen,effective,data.history,stats,mealTarget.toIntOrNull(),view.deviceMeals,memories) }
    val index=suggestions.indexOfFirst { it.dish.id==selected }.coerceAtLeast(0)
    if(settingsOpen) AlertDialog(onDismissRequest={settingsOpen=false},title={Text("本餐热量参考")},
        text={Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
            QuietText("仅用于这顿的排序。留空时，有每日参考则按三餐均分。")
            Field("千卡（选填）",targetDraft,{targetDraft=it},keyboard=androidx.compose.ui.text.input.KeyboardType.Number)
        }},confirmButton={TextButton({mealTarget=targetDraft;settingsOpen=false},
            enabled=targetDraft.isBlank() || targetDraft.toIntOrNull() in 1..5000){Text("应用到这顿")}},
        dismissButton={TextButton({settingsOpen=false}){Text("取消")}})
    val c=MaterialTheme.colorScheme
    ScreenColumn {
        HomeBar(history)
        QuickActions(quick)
        Column(verticalArrangement=Arrangement.spacedBy(9.dp)) {
            if(spaciousText()) {
                SectionTitle("这顿吃什么")
                ModeChooser(chosen,mode)
            } else Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                Text("这顿吃什么",Modifier.weight(1f),style=MaterialTheme.typography.titleLarge)
                ModeChooser(chosen,mode,Modifier.width(144.dp))
            }
            FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                FilterChip(cheaper,{cheaper=!cheaper},label={Text("15 元内")},modifier=Modifier.testTag("temp-budget"))
                FilterChip(faster,{faster=!faster},label={Text(if(chosen==Mode.DINE_IN)"步行 5 分钟内" else "30 分钟内送达")})
                AssistChip({inputOpen=true},label={Text("加条件")},leadingIcon={Icon(Icons.Outlined.Add,null,Modifier.size(16.dp))},
                    modifier=Modifier.testTag("condition-open"))
            }
            if(conditions.isNotEmpty()) FlowRow(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                conditions.forEach { item ->
                    InputChip(selected=true,onClick={conditions=ArrayList(conditions-item)},label={Text(item.label)},
                        trailingIcon={Icon(Icons.Outlined.Close,"移除此条件",Modifier.size(15.dp))},
                        modifier=Modifier.testTag("condition-${item.type}-${item.value}"))
                }
            }
            val showIdeas=view.guest && data.shops.none { it.mode==chosen } && !cheaper && !faster &&
                conditions.none { it.type in setOf(ConditionType.BUDGET,ConditionType.WALK,ConditionType.DELIVERY) }
            val allergy=memories.any { it.kind==MemoryKind.ALLERGY }
            if(allergy) QuietText("已按登记的过敏原筛选文字，并跳过未列配料的菜。点餐前请向店家核对配料和交叉接触情况。")
            val goals=memories.filter { it.kind==MemoryKind.GOAL }
            if(goals.isNotEmpty()) QuietText("当前目标 · "+goals.joinToString("、"){it.detail})
            if(showIdeas && !allergy) GuestIdeas(mealType,effective,memories.filter { it.kind==MemoryKind.LIKE }.map { it.detail },add)
            else if(suggestions.isEmpty()){
                val noShops=data.shops.none{it.mode==chosen}
                EmptyCard(if(noShops)"还没有${chosen.title}店铺" else "暂时没有符合条件的菜",
                    when {
                        noShops && view.needsNetwork -> "联网后可以添加店铺，现在可以直接记一餐。"
                        noShops && chosen==Mode.DELIVERY -> "可添加常点的外卖店，填上价格、起送价和配送时间。"
                        noShops -> "把常去的食堂档口和招牌菜加进来。"
                        conditions.isNotEmpty() -> "可以点掉上方的条件，再看看还有哪些菜。"
                        else -> "试试放宽预算和时间，或查看全部店铺。"
                    },if(noShops && !view.needsNetwork)"添加店铺" else if(noShops)"手动记录" else if(conditions.isNotEmpty())"撤回这顿的文字条件" else "调整条件",
                    if(noShops && !view.needsNetwork)add else if(noShops)({quick(true)}) else if(conditions.isNotEmpty())({conditions=arrayListOf()}) else preferences)
            }
            suggestions.getOrNull(index)?.let { primary ->
                SectionTitle("${mealType.title}首选") {
                    if(suggestions.size>1) TextButton({selected=suggestions[(index+1)%suggestions.size].dish.id},
                        modifier=Modifier.testTag("another-meal")){Text("换一个")}
                }
                androidx.compose.animation.Crossfade(primary, animationSpec=androidx.compose.animation.core.tween(180),
                    label="推荐切换"){ item -> SuggestedStore(item,photoFor(item.dish)){open(item.shop.id)} }
                val others=suggestions.indices.filter { it!=index }.take(2)
                if(others.isNotEmpty()) {
                    Text("备选",style=MaterialTheme.typography.labelLarge)
                    others.forEach { n ->
                        val option=suggestions[n]
                        ListAction(Icons.Outlined.Restaurant,option.dish.name,
                            "${option.shop.name} · ${price(option.shop.cost(option.dish))}",
                            modifier=Modifier.testTag("alternative-${option.dish.id}")){selected=option.dish.id}
                    }
                }
            }
            TextButton({targetDraft=mealTarget;settingsOpen=true}) {
                Text(mealTarget.toIntOrNull()?.let {"本餐参考 $it 千卡"} ?: "设置本餐热量参考")
            }
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                TextButton(preferences,modifier=Modifier.weight(1f),contentPadding=PaddingValues(horizontal=4.dp)){
                    Icon(Icons.Outlined.Tune,null,Modifier.size(17.dp))
                    Spacer(Modifier.width(6.dp))
                    val budget=if(effective.budgetCents==0)"预算不限" else "${price(effective.budgetCents)} 以内"
                    val time=if(chosen==Mode.DINE_IN)"步行 ${effective.walkMinutes} 分钟" else "${effective.deliveryMinutes} 分钟送达"
                    Text("$budget · $time",Modifier.weight(1f),style=MaterialTheme.typography.labelMedium)
                }
                TextButton(openDirectory,contentPadding=PaddingValues(horizontal=5.dp)){
                    Text("全部店铺")
                    Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight,null,Modifier.size(17.dp))
                }
            }
        }
        if(data.settings.person==null) ListAction(Icons.Outlined.Forum,"和搭子建立营养档案","告诉我你的身高、体重和日常活动",Modifier.testTag("welcome-profile-chat"),action=chatProfile)
        DailyOverview(stats,showProfile,history)
        val today=LocalDate.now(CampusZone)
        val recent=remember(view.deviceMeals,data,today){ timeline(view,today,1) }
        if(recent.isNotEmpty()) {
            SectionTitle("今天吃过") { TextButton(history){Text("查看日记")} }
            Surface(Modifier.fillMaxWidth(),shape=MaterialTheme.shapes.large,color=c.surface) {
                Column {
                    recent.take(3).forEach { item -> DiaryRow(item, action={detail(item)}, compact=true) }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
fun ModeChooser(chosen:Mode?,change:(Mode)->Unit,modifier:Modifier=Modifier.fillMaxWidth()) {
    SwitchBar(Mode.values().map { it.title },(chosen ?: Mode.DINE_IN).ordinal,modifier,
        tag={ "mode-${Mode.values()[it].name}" }) { change(Mode.values()[it]) }
}

private fun Shop.travel():String=if(mode==Mode.DINE_IN)"步行 ${walkMinutes ?: "—"} 分钟"
    else "约 ${deliveryMinutes ?: "—"} 分钟 · 配送 ${price(deliveryCents ?: 0)}"

@Composable
private fun SuggestedStore(item:Discovery,photo:String,open:()->Unit) {
    val dish=item.dish
    val shop=item.shop
    val c=MaterialTheme.colorScheme
    Surface(onClick=open,modifier=Modifier.fillMaxWidth().testTag("recommended-${shop.id}"),
        color=c.surface,shape=MaterialTheme.shapes.large) {
        Row(Modifier.padding(13.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(14.dp)) {
            if(!spaciousText()) DishPicture(dish,photo,Modifier.size(94.dp))
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(5.dp)) {
                Text(dish.name,style=MaterialTheme.typography.titleMedium.copy(fontSize=17.sp))
                QuietText(shop.name+" · "+(dish.menuSource?.spec ?: dish.standardGrams?.let{"标准份 ${it} 克"} ?: "份量待核实"))
                dish.menuSource?.let { QuietText(it.observation) }
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                    Icon(if(shop.mode==Mode.DINE_IN)Icons.AutoMirrored.Outlined.DirectionsWalk else Icons.Outlined.DeliveryDining,
                        null,Modifier.size(16.dp),tint=c.onSurfaceVariant)
                    QuietText(shop.travel()+" · "+item.reason)
                }
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(9.dp)) {
                    NumberText(price(shop.cost(dish)),19,c.primary)
                    val kcal=dish.kcal?.let { "${it.display()} 千卡" }
                    QuietText(kcal ?: if(item.visited)"最近吃过" else "热量待补充",Modifier.weight(1f))
                    Chevron()
                }
            }
        }
    }
}

@Composable
fun DirectoryPage(view:MealState,mode:(Mode)->Unit,open:(Long)->Unit,add:()->Unit,preferences:()->Unit,
                  query:String,search:(String)->Unit,photoFor:(Dish)->String) {
    val chosen=view.mode ?: Mode.DINE_IN
    val shops=view.snapshot.shops.filter { it.mode==chosen }
    val term=query.trim()
    val matched=shops.filter { it.name.contains(term,true) || it.address.contains(term,true) ||
        it.dishes.any { dish -> dish.name.contains(term,true) } }.sortedByDescending { it.open }
    val c=MaterialTheme.colorScheme
    ScreenColumn {
        PageHeading("找吃的"){
            TextButton(add,enabled=!view.needsNetwork,modifier=Modifier.testTag("add-shop")){
                Icon(Icons.Outlined.Add,null,Modifier.size(19.dp));Text("添加店铺")
            }
        }
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(9.dp)) {
            OutlinedTextField(query,search,Modifier.weight(1f).testTag("store-search"),singleLine=true,
                leadingIcon={ Icon(Icons.Outlined.Search,null) },placeholder={Text("搜索店铺或菜品")},
                trailingIcon=if(query.isNotBlank())({ IconButton({search("")}) {Icon(Icons.Outlined.Close,"清空搜索")} }) else null,
                label={ Text("搜索店名或餐品") },shape=MaterialTheme.shapes.medium,
                colors=OutlinedTextFieldDefaults.colors(unfocusedBorderColor=c.outline,unfocusedContainerColor=c.surface))
            FilledTonalIconButton(preferences,modifier=Modifier.size(50.dp)){
                Icon(Icons.Outlined.Tune,"推荐条件")
            }
        }
        ModeChooser(chosen,mode)
        SectionTitle(if(term.isEmpty())"我的店铺" else "搜索结果"){ QuietText("${matched.size} 家") }
        if(matched.isEmpty()){
            EmptyCard(if(term.isEmpty()) "还没有${chosen.title}店铺" else "没有找到“$term”",
                when {
                    term.isNotEmpty() -> "换个关键词，或试试另一种就餐方式。"
                    view.needsNetwork -> "联网后可以添加店铺。"
                    chosen==Mode.DELIVERY -> "暂时无法自动读取美团菜单，可以手动添加常点的外卖店。"
                    else -> "添加一家常去的店，记下菜价和步行时间。"
                },if(term.isNotEmpty())"清空搜索" else if(!view.needsNetwork)"添加第一家店" else null,
                if(term.isNotEmpty())({search("")}) else add)
        }
        matched.forEach { shop ->
            val dishes=shop.dishes.sortedByDescending { term.isNotEmpty() && it.name.contains(term,true) }
            val main=dishes.firstOrNull()
            Surface(onClick={open(shop.id)},modifier=Modifier.fillMaxWidth().testTag("shop-${shop.id}"),
                color=c.surface,shape=MaterialTheme.shapes.large) {
                Column(Modifier.padding(15.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(5.dp)) {
                            Text(shop.name,style=MaterialTheme.typography.titleLarge)
                            QuietText("${shop.travel()} · ${shop.dishes.size} 道菜")
                        }
                        if(!shop.open)Capsule("休息中",true)
                        Chevron()
                    }
                    if(main!=null){
                        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
                            if(!spaciousText()) DishPicture(main,photoFor(main),Modifier.size(70.dp))
                            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(6.dp)){
                                dishes.take(2).forEach { dish ->
                                    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                                        Text(dish.name,Modifier.weight(1f),style=MaterialTheme.typography.bodyMedium)
                                        Text(price(dish.priceCents),style=MaterialTheme.typography.labelLarge,color=c.primary)
                                    }
                                }
                            }
                        }
                    }else QuietText("打开店铺，添加第一道菜")
                }
            }
        }
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
fun ShopPage(shop: Shop,busy: Boolean,offline: Boolean,guest:Boolean,back:()->Unit,edit:()->Unit,add:()->Unit,delete:()->Unit,
             select:(Dish)->Unit,calibrate:(Dish)->Unit,compare:(Dish)->Unit,importMenu:()->Unit,photoFor:(Dish)->String) {
    var confirm by rememberSaveable { mutableStateOf(false) }
    ScreenColumn {
        EditorHeader(shop.name,back)
        Capsule(if(shop.mode==Mode.DINE_IN)"堂食 · 店铺菜单" else "外卖 · 店铺菜单")
        Text(shop.address,style=MaterialTheme.typography.bodyMedium)
        Text(if (shop.mode==Mode.DINE_IN) "堂食 · 步行约 ${shop.walkMinutes} 分钟" else
            "外卖 · ${shop.platform.orEmpty().ifBlank { "手动录入" }} · 配送 ${price(shop.deliveryCents?:0)} · ${price(shop.minimumCents?:0)} 起送",
            style=MaterialTheme.typography.labelLarge,color=MaterialTheme.colorScheme.primary)
        if (shop.exclusions.isNotBlank()) QuietText("忌口备注  ${shop.exclusions}")
        SectionTitle("常点的菜"){ TextButton(onClick=add,enabled=!offline&&!busy){ Text("添加餐品") } }
        OutlinedButton(importMenu,enabled=!busy,modifier=Modifier.fillMaxWidth().testTag("import-menu")){Text("导入菜单")}
        if (shop.dishes.isEmpty()) EmptyCard("菜单待补充","录入真实菜名与价格后，店铺会参与推荐。")
        QuietText(if(guest)"从这份菜单记录的餐食和照片会保存在本机。" else "从菜单拍照记餐会上传记录和照片。仅保存在手机可用首页的拍照识别。")
        shop.dishes.forEach { dish ->
            Card(
                colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surface),shape=MaterialTheme.shapes.large,
                border=null
            ) {
                Column(Modifier.fillMaxWidth().padding(14.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(11.dp)) {
                        if(!spaciousText())DishPicture(dish,photoFor(dish),Modifier.size(70.dp))
                        Column(Modifier.weight(1f)) {
                            Text(dish.name,style=MaterialTheme.typography.titleMedium)
                            QuietText("${dish.kind.title} · ${dish.kcal?.let { "约 ${it.display()} 千卡 / 标准份" } ?: "热量待补充"}")
                        }
                        Text(price(dish.priceCents),fontWeight=FontWeight.SemiBold,color=MaterialTheme.colorScheme.primary)
                    }
                    dish.menuSource?.let { QuietText(it.display) }
                    TextButton({compare(dish)},modifier=Modifier.testTag("compare-${dish.id}")){Text("比较同款到手价")}
                    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                        Button({select(dish)},modifier=Modifier.weight(1f).heightIn(min=48.dp).testTag("choose-dish-${dish.id}"),
                            contentPadding=PaddingValues(horizontal=8.dp,vertical=10.dp)) { Text("拍照记餐") }
                        TextButton({calibrate(dish)},modifier=Modifier.weight(1f).heightIn(min=48.dp),
                            contentPadding=PaddingValues(horizontal=8.dp,vertical=10.dp)) { Text("实称校准") }
                    }
                }
            }
        }
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            OutlinedButton(edit,enabled=!offline&&!busy) { Text("编辑店铺") }
            TextButton({confirm=true},enabled=!offline&&!busy) { Text("移除店铺",color=MaterialTheme.colorScheme.error) }
        }
        Spacer(Modifier.height(14.dp))
    }
    if (confirm) AlertDialog(onDismissRequest={confirm=false},title={Text("移除这家店？")},
        text={Text("店铺将从你的菜单和推荐移除，已记录的用餐历史会保留。")},
        confirmButton={TextButton({confirm=false;delete()}){Text("移除")}},
        dismissButton={TextButton({confirm=false}){Text("取消")}})
}
