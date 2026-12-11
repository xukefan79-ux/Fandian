package com.fandian.mobile

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.google.gson.Gson
import kotlinx.coroutines.*
import java.time.LocalDate
import java.util.UUID

@Composable
fun MenuImportPage(shop:Shop,view:MealState,model:MealViewModel,back:()->Unit,done:()->Unit) {
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    val gson=remember { Gson() }
    var sourceText by remember { mutableStateOf("") }
    var encoded by rememberSaveable(shop.id) { mutableStateOf("") }
    var origin by rememberSaveable(shop.id) { mutableStateOf(MenuOrigin.TEXT_MENU.name) }
    var date by rememberSaveable(shop.id) { mutableStateOf("") }
    var version by rememberSaveable(shop.id) { mutableLongStateOf(shop.updatedAt) }
    val importId=rememberSaveable(shop.id) { newId() }
    var skipped by rememberSaveable { mutableIntStateOf(0) }
    var editing by rememberSaveable { mutableIntStateOf(-1) }
    var reading by remember { mutableStateOf(false) }
    var feedback by rememberSaveable { mutableStateOf("") }
    var leaving by remember { mutableStateOf(false) }
    var attempted by rememberSaveable { mutableStateOf(false) }
    val rows=remember(encoded) {
        if(encoded.isEmpty()) emptyList() else gson.fromJson(encoded,Array<MenuDraftRow>::class.java).toList()
    }
    fun preview(text:String,source:MenuOrigin) {
        val parsed=MenuDraft.parse(text)
        if(parsed.rows.isEmpty()) {
            feedback="没有读到带单价的菜品。可修改文字后再识别，或逐项填写。"
            return
        }
        encoded=gson.toJson(parsed.rows);skipped=parsed.otherLines;origin=source.name
        sourceText="";version=shop.updatedAt;attempted=false;feedback=""
    }
    val picture=rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if(uri!=null)scope.launch {
            reading=true
            try { preview(withContext(Dispatchers.IO) { MenuOcr.readImage(context,uri) },MenuOrigin.SCREENSHOT) }
            catch(e:CancellationException){throw e}
            catch(_:Exception){feedback="图片文字读取失败。可以重新选择，或粘贴菜单文字。"}
            catch(_:LinkageError){feedback="本机文字识别暂不可用，可以粘贴菜单文字。"}
            finally { reading=false }
        }
    }
    val textFile=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if(uri!=null)scope.launch {
            reading=true
            try {
                val text=withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)!!.bufferedReader(Charsets.UTF_8).use { reader ->
                        val result=StringBuilder()
                        val buffer=CharArray(2048)
                        while(true) {
                            val n=reader.read(buffer)
                            if(n<0) break
                            require(result.length+n<=24000)
                            result.append(buffer,0,n)
                        }
                        result.toString().removePrefix("\uFEFF")
                    }
                }
                preview(text,MenuOrigin.TEXT_MENU)
            } catch(e:CancellationException){throw e}
            catch(_:Exception){feedback="请使用 UTF-8 文本菜单，每次最多 24000 个字符。"}
            finally { reading=false }
        }
    }
    fun leave() { if(!view.busy) { if(rows.isEmpty() && sourceText.isBlank())back() else leaving=true } }
    BackHandler { leave() }
    ScreenColumn {
        EditorHeader(if(encoded.isEmpty())"导入菜单" else "核对菜单",::leave)
        QuietText(shop.name+" · "+shop.mode.title)
        if(encoded.isEmpty()) {
            QuietText("每行放一道菜和单价，可附规格。菜单截图在本机提取文字。")
            OutlinedTextField(sourceText,{sourceText=it.take(24000)},label={Text("粘贴菜单文字")},
                placeholder={Text("番茄鸡蛋面 300克 12.50元")},minLines=3,maxLines=7,
                modifier=Modifier.fillMaxWidth().testTag("menu-paste"))
            Button({preview(sourceText,MenuOrigin.TEXT_MENU)},enabled=sourceText.isNotBlank() && !reading,
                modifier=Modifier.fillMaxWidth().testTag("menu-preview")){Text("预览菜品")}
            OutlinedButton({picture.launch("image/*")},enabled=!reading,modifier=Modifier.fillMaxWidth().testTag("menu-picture")){
                Text("从菜单截图识别")
            }
            TextButton({textFile.launch(arrayOf("text/*","application/csv"))},enabled=!reading){Text("从文本文件读取")}
            TextButton({encoded="[]";editing=0;feedback=""},enabled=!reading){Text("逐项填写")}
            if(reading){LinearProgressIndicator(Modifier.fillMaxWidth());QuietText("正在本机读取菜单…")}
        } else {
            MenuChoice("来源",MenuOrigin.values().associate { it.name to it.title },origin,!view.busy){origin=it}
            Field("看到菜单的日期（年-月-日）",date,{date=it},tag="menu-date")
            TextButton({date=LocalDate.now(CampusZone).toString()},enabled=!view.busy,modifier=Modifier.testTag("menu-today")){
                Text("今天刚看到")
            }
            if(date.isNotBlank() && !MenuDraft.validDate(date))QuietText("请核对日期，如 2026-12-11，可填写今天或更早的日期。")
            if(skipped>0)QuietText("有 ${skipped} 行未加入，请核对菜品是否齐全。")
            SectionTitle("待确认 · ${rows.size} 项")
            rows.forEachIndexed { i,row ->
                val current=shop.dishes.firstOrNull { it.name==row.name && (it.menuSource?.spec ?: it.standardGrams?.let { g->"${g}克" } ?: "规格未注明")==row.spec }
                OutlinedButton({editing=i},enabled=!view.busy,modifier=Modifier.fillMaxWidth().testTag("menu-row-$i")) {
                    Column(Modifier.fillMaxWidth().padding(vertical=6.dp)) {
                        Text(row.name+" · "+row.spec,style=MaterialTheme.typography.titleMedium)
                        QuietText(row.kind.title+" · "+(yuan(row.price)?.let(::price) ?: "待填单价")+
                            (current?.let {" · 原菜单 "+price(it.priceCents)} ?: " · 新规格"))
                    }
                }
            }
            if(rows.size<50) TextButton({editing=rows.size},enabled=!view.busy){Text("补一项")}
            val items=rows.mapNotNull { it.itemOrNull() }
            val same=items.distinctBy { it.name to it.spec }.size!=items.size
            if(same) QuietText("有同名同规格的项目，请点开调整。")
            if(version!=shop.updatedAt) {
                QuietText("另一端更新了菜单。请核对上方的原菜单价格。")
                TextButton({version=shop.updatedAt;attempted=false},enabled=!view.busy){Text("已核对最新菜单")}
            }
            if(view.needsNetwork)QuietText("草稿保留在本页，联网后可确认。")
            Button({
                val request=MenuRequest(version,origin,date,items)
                val key=UUID.nameUUIDFromBytes((importId+gson.toJson(request)).toByteArray(Charsets.UTF_8)).toString()
                attempted=true
                model.importMenu(shop.id,key,request,done)
            },enabled=!view.needsNetwork && !view.busy && items.isNotEmpty() && items.size==rows.size && !same &&
                MenuDraft.validDate(date) && (version==shop.updatedAt || attempted),
                modifier=Modifier.fillMaxWidth().heightIn(min=52.dp).testTag("menu-confirm")){
                Text(if(view.busy)"正在保存…" else "确认并保存 ${rows.size} 项")
            }
        }
        if(feedback.isNotBlank())QuietText(feedback)
        Spacer(Modifier.height(24.dp))
    }
    if(editing>=0) key(editing) {
        val index=editing
        val existing=rows.getOrNull(index)
        MenuRowEditor(existing,{editing=-1},{
            encoded=gson.toJson(rows.filterIndexed { i,_->i!=index });editing=-1
        }) { replacement ->
            encoded=gson.toJson(if(existing==null)rows+replacement else rows.mapIndexed { i,old ->if(i==index)replacement else old })
            editing=-1
        }
    }
    if(leaving)AlertDialog(onDismissRequest={leaving=false},title={Text("离开菜单草稿？")},text={Text("这份草稿尚未保存到店铺。")},
        confirmButton={TextButton(back){Text("离开草稿")}},dismissButton={TextButton({leaving=false}){Text("继续核对")}})
}

@Composable
private fun MenuChoice(label:String,choices:Map<String,String>,current:String,enabled:Boolean=true,choose:(String)->Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedButton({open=true},enabled=enabled){Text("$label · ${choices[current].orEmpty()}")}
        DropdownMenu(open,{open=false}) {
            choices.forEach { (value,title)->DropdownMenuItem({Text(title)},{choose(value);open=false}) }
        }
    }
}

@Composable
private fun MenuRowEditor(existing:MenuDraftRow?,back:()->Unit,remove:()->Unit,apply:(MenuDraftRow)->Unit) {
    var name by rememberSaveable { mutableStateOf(existing?.name.orEmpty()) }
    var spec by rememberSaveable { mutableStateOf(existing?.spec ?: "规格未注明") }
    var kind by rememberSaveable { mutableStateOf(existing?.kind ?: FoodGroup.SIDE) }
    var price by rememberSaveable { mutableStateOf(existing?.price.orEmpty()) }
    val draft=MenuDraftRow(name,spec,kind,price)
    AlertDialog(onDismissRequest=back,title={Text("核对菜品")},text={
        Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Field("菜名",name,{name=it.take(80)},tag="menu-name")
            Field("规格",spec,{spec=it.take(60)},tag="menu-spec")
            Field("商品单价（元）",price,{price=it},tag="menu-price",keyboard=KeyboardType.Decimal)
            MenuChoice("分类",FoodGroup.values().associate { it.name to it.title },kind.name){kind=FoodGroup.valueOf(it)}
            if(existing!=null)TextButton(remove){Text("移出本次导入")}
        }
    },confirmButton={TextButton({apply(draft)},enabled=draft.itemOrNull()!=null,modifier=Modifier.testTag("menu-apply")){Text("采用")}},
        dismissButton={TextButton(back){Text("取消")}})
}
