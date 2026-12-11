package com.fandian.mobile

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.google.gson.Gson
import java.time.LocalDate
import kotlinx.coroutines.launch

private fun recall(phrase:String, view:MealState):String? {
    if(!Regex("记得|记住了|有哪些|有什么|我的.*[吗？?]").containsMatchIn(phrase))return null
    val kinds=when {
        "过敏" in phrase -> setOf(MemoryKind.ALLERGY)
        "忌口" in phrase -> setOf(MemoryKind.AVOID,MemoryKind.ALLERGY)
        "目标" in phrase -> setOf(MemoryKind.GOAL)
        "喜欢" in phrase || "偏好" in phrase -> setOf(MemoryKind.LIKE,MemoryKind.AVOID)
        "记得" in phrase -> MemoryKind.values().toSet()
        else -> return null
    }
    val items=view.snapshot.memories ?: return "当前空间还没有可读取的饮食记忆。"
    val today=LocalDate.now(CampusZone)
    val active=items.map { it.content }.filter { it.kind in kinds && it.active(today) }
    return if(active.isEmpty()) "目前没有已确认且仍有效的这类记忆。" else
        active.joinToString("；",prefix="你确认过：",postfix="。") { it.kind.title+" · "+it.detail }
}

@Composable
internal fun ProfileChatPage(view:MealState,model:MealViewModel,close:()->Unit) {
    val context=LocalContext.current.applicationContext
    val scope=rememberCoroutineScope()
    val focus=LocalFocusManager.current
    val latest=view.snapshot.settings.person
    val gson=remember { Gson() }
    var base by rememberSaveable { mutableStateOf(gson.toJson(latest)) }
    val expected=remember(base){gson.fromJson(base,Profile::class.java)}
    var facts by rememberSaveable { mutableStateOf(ArrayList(ProfileConversation.from(latest))) }
    var messages by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    var input by rememberSaveable { mutableStateOf("") }
    var engine by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var review by rememberSaveable { mutableStateOf(false) }
    var discard by rememberSaveable { mutableStateOf(false) }
    val profile=ProfileConversation.profile(facts)
    val missing=ProfileSlot.values().firstOrNull { slot->facts.none { it.slot==slot } }
    val edited=facts.any { it.quote.isNotBlank() }
    fun leave() {
        if(view.busy)return
        if(review)review=false else if(facts.any { it.quote.isNotBlank() } || input.isNotBlank())discard=true else close()
    }
    BackHandler { leave() }
    if(discard) AlertDialog(onDismissRequest={discard=false},title={Text("离开这次建档？")},
        text={Text("本次对话和未保存的修改会丢失。")},
        dismissButton={TextButton({discard=false}){Text("继续编辑")}},
        confirmButton={TextButton(close){Text("放弃草稿")}})
    val scroll=rememberScrollState()
    LaunchedEffect(messages,review){if(!review && messages.isNotEmpty())scroll.scrollTo(scroll.maxValue)}
    Column(Modifier.fillMaxSize().padding(horizontal=18.dp,vertical=8.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
        EditorHeader(if(review)"核对营养档案" else "和搭子建档") { leave() }
        if(review) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)){
                QuietText(if(view.guest)"确认后保存到本机游客档案。" else "确认后同步五项资料。对话原文留在本机。")
                for(slot in ProfileSlot.values()){
                    val fact=facts.firstOrNull { it.slot==slot } ?: continue
                    Surface(shape=MaterialTheme.shapes.medium,color=MaterialTheme.colorScheme.surfaceContainerLow){
                        Column(Modifier.fillMaxWidth().padding(12.dp)){
                            Text(slot.label+"  ·  "+fact.display(),Modifier.testTag("chat-fact-"+slot.name),style=MaterialTheme.typography.titleMedium)
                            QuietText(if(fact.quote.isBlank())"沿用现有档案" else "你的原话「"+fact.quote+"」")
                        }
                    }
                }
                if(latest!=expected) {
                    Text("另一端修改了档案。最新资料："+ProfileConversation.from(latest).joinToString("、"){it.display()})
                    OutlinedButton({
                        facts=ArrayList(ProfileConversation.from(latest).filter { f->facts.none { it.slot==f.slot && it.quote.isNotBlank() } }+facts.filter { it.quote.isNotBlank() })
                        base=gson.toJson(latest)
                        review=ProfileConversation.profile(facts)!=null
                    }){Text("采用最新档案并重新核对")}
                }
            }
            Button({profile?.let { model.confirmPerson(expected,it){close();model.notify("营养档案已保存")} }},
                Modifier.fillMaxWidth().testTag("chat-confirm"),enabled=profile!=null && latest==expected && !view.busy && !view.needsNetwork){
                Text(if(view.busy)"正在保存…" else if(view.needsNetwork)"账号档案需要联网保存" else "确认保存")
            }
        } else {
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll),verticalArrangement=Arrangement.spacedBy(10.dp)){
                Text(if(latest==null)"说说你的日常" else "今天想更新哪项资料？",style=MaterialTheme.typography.headlineSmall)
                QuietText(if(latest==null)"可以一次告诉我年龄、身高、体重、公式性别参数和活动量，也可以先说一项。" else "只说有变化的部分就好。也可以问我记得哪些饮食偏好。")
                for((index,line) in messages.withIndex()){
                    val mine=index%2==0
                    Surface(modifier=Modifier.align(if(mine)Alignment.End else Alignment.Start).fillMaxWidth(.88f),
                        shape=MaterialTheme.shapes.large,color=if(mine)MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh){
                        Text(line,Modifier.padding(horizontal=14.dp,vertical=10.dp))
                    }
                }
                if(engine.isNotBlank())Text(engine,Modifier.testTag("chat-engine"),style=MaterialTheme.typography.labelSmall)
            }
            if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
            if(profile!=null && edited)Button({focus.clearFocus();review=true},Modifier.fillMaxWidth().testTag("chat-review"),enabled=!busy){Text("核对档案 · 5 项")}
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                OutlinedTextField(input,{input=it.take(320)},Modifier.weight(1f).testTag("chat-input"),label={Text("给搭子留言")},maxLines=3,enabled=!busy)
                Button({
                    val phrase=input.trim()
                    if(phrase.isEmpty() || busy)return@Button
                    focus.clearFocus()
                    val memory=recall(phrase,view)
                    if(memory!=null){
                        messages=ArrayList((messages+listOf(phrase,memory)).takeLast(20));input="";engine=""
                    }else{
                        busy=true
                        scope.launch {
                            try{
                                val quotes=ProfileLanguageModel.extract(context,phrase)
                                val result=ProfileConversation.read(phrase,missing,quotes.orEmpty())
                                val replace=result.facts.map { it.slot }.toSet()+result.ambiguous
                                facts=ArrayList(facts.filter { it.slot !in replace }+result.facts)
                                val next=ProfileSlot.values().firstOrNull { s->facts.none { it.slot==s } }
                                val received=result.facts.joinToString("、"){it.display()}
                                val answer=buildString {
                                    if(received.isNotBlank())append("收到：").append(received).append("。")
                                    if(result.ambiguous.isNotEmpty())append("同一项出现多个数值，请再确认。")
                                    if(received.isBlank() && result.ambiguous.isEmpty())append("这句话里没有可确认的新资料。")
                                    if(received.isBlank() && next==ProfileSlot.AGE)append("此处适用于 19–100 岁的一般成年人。")
                                    append(next?.question ?: "五项资料已齐，可以继续纠正或核对保存。")
                                }
                                messages=ArrayList((messages+listOf(phrase,answer)).takeLast(20))
                                engine=if(quotes!=null)"本机模型已核对原句" else "已按明确数值整理 · 本机模型暂不可用"
                                input=""
                            }finally{busy=false}
                        }
                    }
                },Modifier.testTag("chat-send"),enabled=input.isNotBlank() && !busy){Text(if(busy)"整理中" else "发送")}
            }
        }
    }
}
