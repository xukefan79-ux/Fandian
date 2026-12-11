package com.fandian.mobile

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import java.time.LocalDate

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MemoryPage(view:MealState,model:MealViewModel,thisMeal:(String)->Unit,back:()->Unit) {
    val memories=view.snapshot.memories.orEmpty()
    val supported=view.guest || view.snapshot.memories!=null
    val writable=supported && !view.busy && !view.needsNetwork
    val day=LocalDate.now(CampusZone)
    var phrase by rememberSaveable { mutableStateOf("") }
    var hint by rememberSaveable { mutableStateOf("") }
    var temporary by rememberSaveable { mutableStateOf(false) }
    var editor by rememberSaveable { mutableStateOf(false) }
    var id by rememberSaveable { mutableStateOf("") }
    var base by rememberSaveable { mutableLongStateOf(0) }
    var detail by rememberSaveable { mutableStateOf("") }
    var kind by rememberSaveable { mutableStateOf(MemoryKind.LIKE) }
    var through by rememberSaveable { mutableStateOf("") }
    var limited by rememberSaveable { mutableStateOf(false) }
    var confirming by rememberSaveable { mutableStateOf(false) }
    var forgetting by rememberSaveable { mutableStateOf(false) }

    fun begin(entry:DietMemory?,value:MemoryContent) {
        id=entry?.id ?: newId()
        base=entry?.revision ?: 0
        detail=value.detail
        kind=value.kind
        through=value.throughDay ?: day.plusDays(6).toString()
        limited=value.throughDay!=null
        hint=""
        editor=true
    }
    fun save() {
        confirming=false
        model.changeMemory(id,base,MemoryContent(kind,detail.trim(),through.takeIf { limited }),kind==MemoryKind.ALLERGY) {
            editor=false;phrase="";hint="";model.notify("饮食记忆已保存")
        }
    }
    val stored=memories.find { it.id==id }
    val proposal=MemoryContent(kind,detail.trim(),through.takeIf { limited })
    val savedRetry=stored?.revision==base+1 && stored.content==proposal
    val stale=(stored?.revision ?: 0)!=base && !savedRetry
    androidx.activity.compose.BackHandler(enabled=editor){ if(!view.busy)editor=false }
    ScreenColumn {
        EditorHeader(if(editor)"核对记忆" else "饮食记忆") { if(!view.busy) { if(editor)editor=false else back() } }
        if(editor) {
            Text("这条记忆属于",style=MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                MemoryKind.values().forEach { option ->
                    FilterChip(kind==option,{
                        kind=option
                        if(kind==MemoryKind.ALLERGY)limited=false
                        if(kind==MemoryKind.GOAL)limited=true
                    },label={Text(option.title)},modifier=Modifier.testTag("kind-"+option.name))
                }
            }
            Field(if(kind==MemoryKind.GOAL)"目标" else "食材或菜品",detail,{detail=it},tag="memory-detail")
            Text("使用期限",style=MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                FilterChip(!limited,{limited=false},label={Text("长期")})
                FilterChip(limited,{limited=true},enabled=kind!=MemoryKind.ALLERGY,label={Text("至指定日期")})
            }
            if(limited) Field("截止日期（年-月-日）",through,{through=it},tag="memory-through")
            if(kind==MemoryKind.ALLERGY) QuietText("会在推荐时排除含该关键词或未列配料的菜。菜单信息可能不完整。")
            if(kind==MemoryKind.GOAL) QuietText("有效期内会在今天页提醒你。")
            if(stale) {
                QuietText(stored?.let { "另一端已改为「${it.content.detail}」。核对后可以采用当前草稿。" }
                    ?: "另一端已忘记这条记忆。可以返回列表。")
                if(stored!=null) TextButton({base=stored.revision}) { Text("已核对，继续编辑") }
            }
            val dateOk=!limited || runCatching { !LocalDate.parse(through).isBefore(day) }.getOrDefault(false)
            Button({if(kind==MemoryKind.ALLERGY)confirming=true else save()},
                enabled=writable && !stale && detail.trim().length in 1..80 && dateOk,
                modifier=Modifier.fillMaxWidth().testTag("save-memory")) {Text("确认保存")}
            if(view.needsNetwork)QuietText("联网后可以保存这份草稿。")
        } else {
            QuietText(if(view.guest)"保存在这台设备的游客空间。" else "已确认的记忆随账号同步。")
            if(!supported) {
                QuietText(if(view.needsNetwork)"当前离线，尚未缓存账号的饮食记忆。" else "当前连接的服务尚未提供饮食记忆。")
            } else {
                SectionTitle("想让搭子记住什么")
                Field("例如：我平时喜欢吃番茄",phrase,{phrase=it;hint="";temporary=false},tag="memory-phrase")
                Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    Button({
                        val read=MemoryPhrases.interpret(phrase,day)
                        temporary=read.temporary
                        if(read.proposal!=null)begin(null,read.proposal) else hint=read.message
                    },enabled=writable && phrase.trim().length in 1..100,modifier=Modifier.testTag("read-memory")) {Text("核对这句话")}
                    OutlinedButton({begin(null,MemoryContent(MemoryKind.LIKE,""))},enabled=writable) {Text("手动添加")}
                }
                if(hint.isNotBlank()) QuietText(hint)
                if(temporary && hint.isNotBlank()) TextButton({thisMeal(phrase)},modifier=Modifier.testTag("use-this-meal")) { Text("带到本餐条件") }
            }
            if(supported) SectionTitle("已记住"){
                QuietText("${memories.size} 条")
            }
            if(supported && memories.isEmpty()) QuietText("你确认保存的喜好、忌口和目标会出现在这里。")
            memories.sortedWith(compareByDescending<DietMemory> { it.content.active(day) }.thenBy { it.content.kind }.thenBy { it.content.detail }).forEach { row ->
                val content=row.content
                Surface(Modifier.fillMaxWidth(),shape=MaterialTheme.shapes.large,color=MaterialTheme.colorScheme.surface){
                    Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
                        QuietText(content.kind.title+" · "+(content.throughDay?.let { if(content.active(day))"至 $it" else "已于 $it 到期" } ?: "长期"))
                        Text(content.detail,style=MaterialTheme.typography.titleMedium)
                        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                            TextButton({begin(row,content)},enabled=writable,modifier=Modifier.testTag("edit-memory-"+row.id)){Text("修改")}
                            TextButton({id=row.id;base=row.revision;detail=content.detail;forgetting=true},enabled=writable,
                                modifier=Modifier.testTag("forget-memory-"+row.id)){Text("忘记")}
                        }
                    }
                }
            }
        }
    }
    if(confirming) AlertDialog(onDismissRequest={confirming=false},title={Text("确认登记过敏原？")},
        text={Text("将「${detail.trim()}」长期作为过敏原。请确认是本人需要避开的食材。")},
        confirmButton={TextButton({save()}){Text("确认过敏原")}},dismissButton={TextButton({confirming=false}){Text("返回核对")}})
    if(forgetting) AlertDialog(onDismissRequest={forgetting=false},title={Text("忘记这条饮食记忆？")},
        text={Text("「$detail」将从这个空间移除。")},confirmButton={TextButton({
            forgetting=false;model.changeMemory(id,base,null,false){model.notify("已忘记这条记忆")}
        }){Text("确认忘记")}},dismissButton={TextButton({forgetting=false}){Text("保留")}})
}
