package com.fandian.mobile

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp

@Composable
fun LoginPage(busy: Boolean, offline: Boolean, login: (String,String)->Unit, register: (InviteRegistration)->Unit, guest:()->Unit) {
    var joining by rememberSaveable { mutableStateOf(false) }
    var student by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var invite by remember { mutableStateOf("") }
    fun switchForm() {
        joining = !joining
        password = ""
        invite = ""
    }
    androidx.activity.compose.BackHandler(enabled = joining) { if (!busy) switchForm() }
    ScreenColumn {
        Spacer(Modifier.height(18.dp))
        if (!joining) {
            AssetPhoto("photos/chicken.jpg",Modifier.fillMaxWidth().height(195.dp).clip(MaterialTheme.shapes.extraLarge))
            QuietText("菜品示意图")
            ScreenTitle("这顿吃啥",CAMPUS)
        } else {
            ScreenTitle("受邀加入",CAMPUS)
        }
        Text(if(joining) "用朋友提供的一次性邀请码创建账号。" else "登录后继续你的用餐记录。",
            style=MaterialTheme.typography.bodyMedium)
        Field(if(joining) "账号（3～32 位字母或数字，可含 _ 或 -）" else "学号或账号",
            student,{student=it},tag="student",keyboard=KeyboardType.Ascii)
        OutlinedTextField(password,{password=it},Modifier.fillMaxWidth().testTag("password"),
            label={Text(if(joining) "设置密码（至少 8 个字符）" else "密码")},
            visualTransformation=PasswordVisualTransformation(),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password),
            singleLine=true,shape=MaterialTheme.shapes.medium)
        if (joining) {
            OutlinedTextField(invite, {invite=it.trim()}, Modifier.fillMaxWidth().testTag("invite-code"),
                label={Text("32 位邀请码")}, singleLine=true,shape=MaterialTheme.shapes.medium,
                visualTransformation=PasswordVisualTransformation(),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password))
        }
        val valid = if(joining) student.trim().matches(Regex("[A-Za-z0-9_-]{3,32}")) &&
            password.isNotBlank() && password.length >= 8 && password.toByteArray().size <= 72 &&
            invite.matches(Regex("[0-9a-fA-F]{32}"))
            else student.isNotBlank() && password.isNotBlank()
        Button({
            if(joining) register(InviteRegistration(student.trim(),password,invite.lowercase()))
            else login(student.trim(),password)
        }, modifier=Modifier.fillMaxWidth().heightIn(min=52.dp).testTag("login"), enabled=!busy&&valid) {
            Text(if(joining) {if(busy) "正在创建…" else "创建账号并登录"} else {if(busy) "正在登录…" else "登录"})
        }
        if(!joining) OutlinedButton(guest,enabled=!busy,modifier=Modifier.fillMaxWidth().heightIn(min=50.dp).testTag("enter-guest")) {
            Text("免登录，在本机使用")
        }
        if(inviteTransportAvailable) TextButton({switchForm()},enabled=!busy,modifier=Modifier.fillMaxWidth().testTag("switch-auth")) {
            Text(if(joining) "已有账号，返回登录" else "使用邀请码加入")
        }
        if(offline) QuietText("登录或加入需要连接服务器。")
        Spacer(Modifier.height(14.dp))
    }
}

@Composable
fun EditorHeader(title: String, back: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top=3.dp),verticalAlignment=Alignment.CenterVertically,
        horizontalArrangement=Arrangement.spacedBy(7.dp)){
        IconButton(back,modifier=Modifier.size(48.dp)) { Icon(Icons.AutoMirrored.Outlined.ArrowBack,"返回") }
        Text(title,Modifier.weight(1f).semantics{heading()},style=MaterialTheme.typography.headlineMedium)
    }
}

@Composable
fun Field(label: String,value: String,update:(String)->Unit,modifier: Modifier=Modifier,tag:String=label,
          keyboard: KeyboardType=KeyboardType.Text) {
    OutlinedTextField(value,update,modifier.fillMaxWidth().testTag(tag),label={Text(label)},singleLine=true,
        shape=MaterialTheme.shapes.medium,keyboardOptions=KeyboardOptions(keyboardType=keyboard),
        colors=OutlinedTextFieldDefaults.colors(unfocusedContainerColor=MaterialTheme.colorScheme.surface,
            focusedContainerColor=MaterialTheme.colorScheme.surface,unfocusedBorderColor=MaterialTheme.colorScheme.outline))
}

@Composable
private fun ExtraSection(title:String,open:Boolean,toggle:()->Unit) {
    TextButton(toggle,modifier=Modifier.fillMaxWidth().heightIn(min=52.dp),
        contentPadding=PaddingValues(horizontal=6.dp,vertical=10.dp)) {
        Text(title,Modifier.weight(1f),style=MaterialTheme.typography.titleMedium)
        Text(if(open)"收起" else "展开")
        Icon(if(open)Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown,null)
    }
}

@Composable
fun <T> Options(label:String,choices:List<T>,selected:T,caption:(T)->String,change:(T)->Unit,enabled:Boolean=true) {
    var open by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth()){
        OutlinedButton({open=true},enabled=enabled,shape=MaterialTheme.shapes.medium,
            modifier=Modifier.fillMaxWidth().heightIn(min=52.dp)) {
            Text(label,Modifier.weight(1f))
            Text(caption(selected)); Icon(Icons.Outlined.KeyboardArrowDown,null)
        }
        DropdownMenu(open,{open=false}) {
            choices.forEach { item -> DropdownMenuItem(text={Text(caption(item))},onClick={change(item);open=false}) }
        }
    }
}

@Composable
fun ProfilePage(settings:Settings,targets:Targets?,preferences:Boolean,busy:Boolean,offline:Boolean,guest:Boolean,close:()->Unit,
                chat:()->Unit,save:(Settings)->Unit) {
    val person=settings.person
    var age by rememberSaveable { mutableStateOf(person?.age?.toString().orEmpty()) }
    var height by rememberSaveable { mutableStateOf(person?.heightCm?.display().orEmpty()) }
    var weight by rememberSaveable { mutableStateOf(person?.weightKg?.display().orEmpty()) }
    var sex by rememberSaveable { mutableStateOf(person?.sex ?: EquationSex.FEMALE) }
    var level by rememberSaveable { mutableStateOf(person?.activity ?: ActivityLevel.LOW) }
    var avoid by rememberSaveable { mutableStateOf(settings.avoid.joinToString("、")) }
    var preference by rememberSaveable { mutableStateOf(settings.preference) }
    var budget by rememberSaveable { mutableStateOf(costText(settings.budgetCents)) }
    var daily by rememberSaveable { mutableStateOf(costText(settings.dailyBudgetCents)) }
    var walk by rememberSaveable { mutableStateOf(settings.walkMinutes.toString()) }
    var arrival by rememberSaveable { mutableStateOf(settings.deliveryMinutes.toString()) }
    var delivery by rememberSaveable { mutableStateOf(costText(settings.maxDeliveryCents)) }
    var message by rememberSaveable { mutableStateOf("") }
    ScreenColumn {
        EditorHeader(if(preferences) "推荐条件与预算" else "营养档案",close)
        if(!preferences){
        ListAction(Icons.Outlined.Forum,"和搭子聊聊","用一句话补充或修正资料",Modifier.testTag("start-profile-chat"),action=chat)
        SectionTitle("每日摄入参考")
        if(targets != null) {
            Surface(shape=MaterialTheme.shapes.large,color=MaterialTheme.colorScheme.primaryContainer){
                Column(Modifier.fillMaxWidth().padding(14.dp)){
                    Text("静息能量约 ${targets.restingKcal} 千卡 · 全天约 ${targets.dailyKcal} 千卡",
                        color=MaterialTheme.colorScheme.onPrimaryContainer)
                    QuietText("蛋白质参考 ${targets.proteinG} 克 · 膳食纤维参考 ${targets.fiberG} 克")
                }
            }
        }
        QuietText("适用一般成年人，资料全空时只按用餐条件推荐。")
        Field("年龄（19–100 岁）",age,{age=it},keyboard=KeyboardType.Number)
        Field("身高（cm）",height,{height=it},keyboard=KeyboardType.Decimal)
        Field("体重（kg）",weight,{weight=it},keyboard=KeyboardType.Decimal)
        Options("公式性别参数",EquationSex.values().toList(),sex,{it.title},{sex=it})
        Options("日常活动量",ActivityLevel.values().toList(),level,{it.title},{level=it})
        } else {
        SectionTitle("预算")
        QuietText("单餐预算用于筛选店铺，每日预算用于统计支出。")
        Field("单餐预算（元，0 为不限）",budget,{budget=it},keyboard=KeyboardType.Decimal)
        Field("每日餐饮预算（元，0 为未设置）",daily,{daily=it},keyboard=KeyboardType.Decimal)
        SectionTitle("到店与配送")
        Field("堂食最多步行多少分钟",walk,{walk=it},keyboard=KeyboardType.Number)
        Field("外卖最多等多少分钟",arrival,{arrival=it},keyboard=KeyboardType.Number)
        Field("外卖配送费上限（元）",delivery,{delivery=it},keyboard=KeyboardType.Decimal)
        SectionTitle("口味与忌口")
        Options("餐品偏好",listOf("","饭","面","清淡"),preference,{it.ifBlank{"不限"}},{preference=it})
        Field("忌口（如辣、香菜）",avoid,{avoid=it})
        }
        QuietText(if(guest)"这份档案和偏好仅保存在本机游客空间。" else "设置将同步到课程服务器。连接未加密，请用测试资料。")
        if(message.isNotBlank()) Text(message,color=MaterialTheme.colorScheme.error)
        Button({
            val p=if(preferences) settings.person else if (listOf(age,height,weight).all { it.isBlank() }) null else {
                val candidate=Profile(age.toIntOrNull()?:0,height.toDoubleOrNull()?:0.0,weight.toDoubleOrNull()?:0.0,sex,level)
                if(!candidate.isValid()){message="请检查年龄、身高与体重，或把三项都留空。";return@Button}
                candidate
            }
            if(!preferences){save(settings.copy(person=p));return@Button}
            val b=yuan(budget)
            val d=yuan(daily)
            val w=walk.toIntOrNull()?.takeIf { it in 0..180 }
            val times=arrival.toIntOrNull()?.takeIf { it in 1..240 }
            val fee=yuan(delivery)
            if(b==null||d==null||w==null||times==null||fee==null){message="请检查预算、步行和送达时间。";return@Button}
            message=""
            save(Settings(p,b,d,w,times,fee,preference,avoid.split('、','，',',','；').map(String::trim).filter(String::isNotBlank).distinct()))
        },enabled=!busy&&!offline,modifier=Modifier.fillMaxWidth().heightIn(min=52.dp)){Text("保存设置")}
        if(offline)QuietText("联网后可保存设置。")
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
fun ShopEditor(old:Shop?,initialMode:Mode,busy:Boolean,offline:Boolean,close:()->Unit,onSave:(ShopForm)->Unit) {
    var name by rememberSaveable { mutableStateOf(old?.name.orEmpty()) }
    var mode by rememberSaveable { mutableStateOf(old?.mode?:initialMode) }
    var source by rememberSaveable { mutableStateOf(old?.source?:if(initialMode==Mode.DELIVERY) Source.DELIVERY else Source.OFFLINE) }
    var address by rememberSaveable { mutableStateOf(old?.address?:CAMPUS) }
    var walk by rememberSaveable { mutableStateOf(old?.walkMinutes?.toString().orEmpty()) }
    var arrival by rememberSaveable { mutableStateOf(old?.deliveryMinutes?.toString().orEmpty()) }
    var fee by rememberSaveable { mutableStateOf(old?.deliveryCents?.let(::costText).orEmpty()) }
    var minimum by rememberSaveable { mutableStateOf(old?.minimumCents?.let(::costText).orEmpty()) }
    var budgetMin by rememberSaveable { mutableStateOf(old?.budgetMinCents?.let(::costText).orEmpty()) }
    var budgetMax by rememberSaveable { mutableStateOf(old?.budgetMaxCents?.let(::costText).orEmpty()) }
    var tags by rememberSaveable { mutableStateOf(old?.tags.orEmpty()) }
    var avoid by rememberSaveable { mutableStateOf(old?.exclusions.orEmpty()) }
    var kitchenOpen by rememberSaveable { mutableStateOf(old?.open?:true) }
    var platform by rememberSaveable { mutableStateOf(old?.platform?:"美团外卖") }
    var dishName by rememberSaveable { mutableStateOf("") }
    var dishPrice by rememberSaveable { mutableStateOf("") }
    var kind by rememberSaveable { mutableStateOf(FoodGroup.RICE) }
    var message by rememberSaveable { mutableStateOf("") }
    ScreenColumn {
        var extended by rememberSaveable { mutableStateOf(old!=null) }
        EditorHeader(if(old==null) "添加店铺" else "编辑店铺",close)
        Field("店名",name,{name=it},tag="new-shop-name")
        Options("就餐方式",Mode.values().toList(),mode,{it.title},{ mode=it; source=if(it==Mode.DELIVERY) Source.DELIVERY else Source.OFFLINE },enabled=old==null)
        Options("来源",Source.values().toList(),source,{it.title},{source=it},enabled=old==null)
        if(old==null && mode==Mode.DINE_IN) {
            var canteens by remember { mutableStateOf(false) }
            val links=androidx.compose.ui.platform.LocalUriHandler.current
            Box {
                TextButton({canteens=true},modifier=Modifier.testTag("campus-venues")){Text("选择榆中校区食堂")}
                DropdownMenu(canteens,{canteens=false}) {
                    listOf("留香食府","馨香食府","清香食府").forEach { venue ->
                        DropdownMenuItem({Text(venue)},{address="$CAMPUS · $venue";canteens=false})
                    }
                    DropdownMenuItem({Text("查看校方出处 · 2026-09-01")},{
                        canteens=false
                        runCatching { links.openUri("https://www.xbmu.edu.cn/glxy/info/1631/25801.htm") }
                            .onFailure { message="暂时打不开学校网页，可稍后再试。" }
                    })
                }
            }
        }
        Field("地址或定位文字",address,{address=it})
        if(mode==Mode.DINE_IN) {
            Field("从教学楼步行（分钟）",walk,{walk=it},tag="new-shop-walk",keyboard=KeyboardType.Number)
        } else {
            Field("外卖平台",platform,{platform=it})
            Field("预计送达（分钟）",arrival,{arrival=it},keyboard=KeyboardType.Number)
            Field("配送费（元）",fee,{fee=it},keyboard=KeyboardType.Decimal)
            Field("起送价（元）",minimum,{minimum=it},keyboard=KeyboardType.Decimal)
        }
        if(old==null){
            SectionTitle("常点的菜")
            Field("菜名",dishName,{dishName=it},tag="new-dish-name")
            Field("参考菜价（元）",dishPrice,{dishPrice=it},tag="new-dish-price",keyboard=KeyboardType.Decimal)
            Options("菜品类别",FoodGroup.values().toList(),kind,{it.title},{kind=it})
        }
        ExtraSection("预算、口味与忌口",extended){extended=!extended}
        if(extended) {
        Field("预算下限（元，可空）",budgetMin,{budgetMin=it},keyboard=KeyboardType.Decimal)
        Field("预算上限（元，可空）",budgetMax,{budgetMax=it},keyboard=KeyboardType.Decimal)
        Field("口味标签",tags,{tags=it})
        Field("忌口备注",avoid,{avoid=it})
        }
        Row(Modifier.fillMaxWidth().heightIn(min=48.dp).toggleable(kitchenOpen,role=Role.Switch,onValueChange={kitchenOpen=it}),verticalAlignment=Alignment.CenterVertically){Text("当前营业",Modifier.weight(1f));Switch(kitchenOpen,null)}
        if(message.isNotBlank()) Text(message,color=MaterialTheme.colorScheme.error)
        Button({
            val walkValue=walk.toIntOrNull()?.takeIf { it in 0..180 }
            val timeValue=arrival.toIntOrNull()?.takeIf { it in 1..240 }
            val feeValue=yuan(fee)
            val minimumValue=yuan(minimum)
            val firstDish=yuan(dishPrice)
            if(name.isBlank()||address.isBlank()||mode==Mode.DINE_IN&&walkValue==null||
                mode==Mode.DELIVERY&&(timeValue==null||feeValue==null||minimumValue==null)||
                (dishName.isNotBlank()||dishPrice.isNotBlank())&&(dishName.isBlank()||firstDish==null)||
                (budgetMin.isNotBlank()&&yuan(budgetMin)==null)||(budgetMax.isNotBlank()&&yuan(budgetMax)==null)) {
                if((budgetMin.isNotBlank()&&yuan(budgetMin)==null)||(budgetMax.isNotBlank()&&yuan(budgetMax)==null)) extended=true
                message=when {
                    name.isBlank() -> "请填写店名。"
                    address.isBlank() -> "请填写地址或校内位置。"
                    mode==Mode.DINE_IN && walkValue==null -> "步行时间请填 0 到 180 分钟。"
                    mode==Mode.DELIVERY && (timeValue==null || feeValue==null || minimumValue==null) -> "请检查配送时间、配送费和起送价。"
                    (dishName.isNotBlank() || dishPrice.isNotBlank()) && (dishName.isBlank() || firstDish==null) -> "常点的菜需要同时填写菜名和价格，也可以都留空。"
                    else -> "请检查店铺预算金额。"
                };return@Button
            }
            val dishes=if(firstDish==null) emptyList() else listOf(DishForm(dishName.trim(),kind,firstDish,null,null))
            onSave(ShopForm(name.trim(),mode,source,address.trim(),if(mode==Mode.DINE_IN)walkValue else null,
                if(mode==Mode.DELIVERY)timeValue else null,if(mode==Mode.DELIVERY)feeValue else null,
                if(mode==Mode.DELIVERY)minimumValue else null,yuan(budgetMin),yuan(budgetMax),tags,avoid,kitchenOpen,
                if(mode==Mode.DELIVERY)platform else null,dishes))
        },enabled=!busy&&!offline,modifier=Modifier.fillMaxWidth().heightIn(min=52.dp).testTag("save-shop")){
            Text(if(busy)"正在保存…" else "保存店铺")
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
fun DishEditor(busy:Boolean,offline:Boolean,close:()->Unit,save:(DishForm)->Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var kind by rememberSaveable { mutableStateOf(FoodGroup.RICE) }
    var price by rememberSaveable { mutableStateOf("") }
    var grams by rememberSaveable { mutableStateOf("") }
    var kcal by rememberSaveable { mutableStateOf("") }
    var protein by rememberSaveable { mutableStateOf("") }
    var carbs by rememberSaveable { mutableStateOf("") }
    var fat by rememberSaveable { mutableStateOf("") }
    var fiber by rememberSaveable { mutableStateOf("") }
    var ingredients by rememberSaveable { mutableStateOf("") }
    var tags by rememberSaveable { mutableStateOf("") }
    var available by rememberSaveable { mutableStateOf(true) }
    var message by rememberSaveable { mutableStateOf("") }
    ScreenColumn {
        EditorHeader("添加餐品",close)
        Field("菜名",name,{name=it})
        Options("类别",FoodGroup.values().toList(),kind,{it.title},{kind=it})
        Field("参考价格（元）",price,{price=it},keyboard=KeyboardType.Decimal)
        Field("配料或忌口信息",ingredients,{ingredients=it})
        Field("口味标签",tags,{tags=it})
        var nutritionOpen by rememberSaveable { mutableStateOf(false) }
        ExtraSection("标准份营养资料（选填）",nutritionOpen){nutritionOpen=!nutritionOpen}
        if(nutritionOpen) {
        QuietText("请填写有来源的数据。店铺未提供时，可以留空。")
        Field("克重（克）",grams,{grams=it},keyboard=KeyboardType.Number)
        Field("热量（千卡）",kcal,{kcal=it},keyboard=KeyboardType.Decimal)
        Field("蛋白质（克）",protein,{protein=it},keyboard=KeyboardType.Decimal)
        Field("碳水（克）",carbs,{carbs=it},keyboard=KeyboardType.Decimal)
        Field("脂肪（克）",fat,{fat=it},keyboard=KeyboardType.Decimal)
        Field("膳食纤维（克）",fiber,{fiber=it},keyboard=KeyboardType.Decimal)
        }
        Row(Modifier.fillMaxWidth().heightIn(min=48.dp).toggleable(available,role=Role.Switch,onValueChange={available=it}),verticalAlignment=Alignment.CenterVertically){Text("在售",Modifier.weight(1f));Switch(available,null)}
        if(message.isNotBlank()) Text(message,color=MaterialTheme.colorScheme.error)
        Button({
            val cents=yuan(price)
            val portion=grams.toIntOrNull()?.takeIf{it in 1..3000}
            val nutrition=listOf(kcal,protein,carbs,fat,fiber)
            if(name.isBlank()||cents==null||grams.isNotBlank()&&portion==null||
                nutrition.any{it.isNotBlank()}&&portion==null||
                nutrition.any{it.isNotBlank() && it.toDoubleOrNull()?.let{n->n.isFinite()&&n>=0}!=true}){
                if(grams.isNotBlank() || nutrition.any { it.isNotBlank() }) nutritionOpen=true
                message=if(name.isBlank()||cents==null)"请填写菜名和有效的参考价格。" else "请检查营养数据和标准份克重，克重应在 1 至 3000 克之间。"
                return@Button
            }
            save(DishForm(name.trim(),kind,cents,portion,kcal.toDoubleOrNull(),protein.toDoubleOrNull(),
                carbs.toDoubleOrNull(),fat.toDoubleOrNull(),fiber.toDoubleOrNull(),ingredients,tags,available))
        },enabled=!busy&&!offline,modifier=Modifier.fillMaxWidth().heightIn(min=52.dp)){Text("保存餐品")}
        Spacer(Modifier.height(12.dp))
    }
}
