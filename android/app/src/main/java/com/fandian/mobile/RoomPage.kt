package com.fandian.mobile

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.compose.ui.platform.LocalLifecycleOwner
import com.google.gson.Gson
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import retrofit2.HttpException

private fun phaseName(phase:String)=when(phase){
    "COLLECTING"->"收集候选";"VOTING"->"正在投票";"DRAW"->"并列翻签";"DONE"->"已有结果";else->"已过期"
}

private fun roomError(e:Exception)=when (e){
    is HttpException -> when(e.code()){
        401->"登录已失效，请重新登录。"
        404->"未找到房间。请核对房间码，并确认账号服务支持选餐房间。"
        400,403,409->runCatching {com.google.gson.JsonParser.parseString(e.response()?.errorBody()?.string()).asJsonObject.get("message").asString}.getOrNull() ?: "房间状态已更新，请核对后重试。"
        else->"房间服务暂时不可用，请稍后刷新。"
    }
    is java.net.SocketTimeoutException->"连接超时。可刷新查看结果，再决定是否重试。"
    else->"连接中断，请检查网络后刷新。"
}

@Composable
internal fun RoomPage(session:Session,offline:Boolean,api:MealRoomApi,back:()->Unit) {
    val context=LocalContext.current
    val lifecycle=LocalLifecycleOwner.current.lifecycle
    val clipboard=LocalClipboardManager.current
    val gson=remember {Gson()}
    val cache=remember(session.userId){context.getSharedPreferences("meal-rooms-"+BuildConfig.MEALS_URL.hashCode()+"-"+session.userId,Context.MODE_PRIVATE)}
    var list by remember {mutableStateOf(runCatching {gson.fromJson(cache.getString("list","[]"),Array<RoomSummary>::class.java).toList()}.getOrDefault(emptyList()))}
    var selected by rememberSaveable { mutableStateOf("") }
    fun cached(id:String):RoomView?=runCatching {gson.fromJson(cache.getString(id,null),RoomView::class.java)}.getOrNull()
    var room by remember {mutableStateOf(cached(selected))}
    var form by rememberSaveable { mutableStateOf("") }
    var closingBallots by rememberSaveable {mutableIntStateOf(0)}
    var title by rememberSaveable { mutableStateOf("") }
    var invite by rememberSaveable { mutableStateOf("") }
    var requestId by rememberSaveable(title) {mutableStateOf(newId())}
    var detail by rememberSaveable {mutableStateOf("")}
    var busy by remember {mutableStateOf(false)}
    var refresh by remember {mutableIntStateOf(0)}
    var pollingError by remember {mutableStateOf("")}
    val mutex=remember {Mutex()}
    val scope=rememberCoroutineScope()
    fun accept(r:RoomView) {
        selected=r.id;room=r
        val summary=RoomSummary(r.id,r.title,r.phase,r.expiresAt)
        list=(listOf(summary)+list.filter {it.id!=r.id}).sortedByDescending { it.expiresAt }.take(50)
        cache.edit().putString("list",gson.toJson(list)).putString(r.id,gson.toJson(r.copy(joinCode=null))).apply()
    }
    fun open(id:String){selected=id;room=cached(id);detail="";pollingError="";form=""}
    fun leave(){
        if(busy)return
        when {form.isNotEmpty()->form=""
            selected.isNotEmpty()->open("")
            else->back()}
    }
    BackHandler {leave()}
    fun update(message:String="",call:suspend ()->RoomView) {
        if(busy || offline)return
        busy=true
        scope.launch {
            try {
                mutex.withLock {accept(call());detail=message;pollingError="";form=""}
            } catch(e:CancellationException){throw e}
            catch(e:Exception){detail=roomError(e);if(form=="finish")form="";refresh++}
            finally{busy=false}
        }
    }
    LaunchedEffect(selected,offline,refresh){
        val id=selected
        if(offline)return@LaunchedEffect
        do {
            if(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)){
                try {
                    mutex.withLock {
                        if(selected!=id)return@withLock
                        if(id.isEmpty()){
                            list=api.rooms()
                            cache.edit().putString("list",gson.toJson(list)).apply()
                        } else {val latest=api.room(id);if(selected==id)accept(latest)}
                        pollingError=""
                    }
                } catch(e:CancellationException){throw e}
                catch(e:Exception){pollingError=roomError(e)}
            }
            delay(4000)
        } while(id.isNotEmpty() && room?.phase !in setOf("DONE","EXPIRED"))
    }
    val r=room?.takeIf {it.id==selected}
    val canEdit=!busy && !offline
    val shownPhase=r?.let {if(it.phase!="DONE" && System.currentTimeMillis()>=it.expiresAt)"EXPIRED" else it.phase}
    ScreenColumn {
        EditorHeader(r?.title ?: "选餐房间"){leave()}
        if(detail.isNotBlank())QuietText(detail)
        if(pollingError.isNotBlank() && pollingError!=detail)QuietText(pollingError)
        if(offline)QuietText("离线查看上次读取的房间。")
        if(busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if(selected.isEmpty()){
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                Button({form="create";detail=""},Modifier.testTag("room-create"),enabled=canEdit){Text("建房间")}
                OutlinedButton({form="join";detail=""},Modifier.testTag("room-join"),enabled=canEdit){Text("输入房间码")}
            }
            if(form=="create"){
                Field("这顿和谁吃",title,{title=it.take(60)},tag="room-title")
                Button({update{api.newRoom(requestId,RoomName(title.trim())).also {title="";requestId=newId()}}},
                    Modifier.testTag("room-create-confirm"),enabled=canEdit && title.isNotBlank()){Text("创建房间")}
            }
            if(form=="join"){
                Field("房间码",invite,{invite=it.filterNot(Char::isWhitespace).take(16)},tag="room-code")
                Button({update{api.joinRoom(RoomJoin(invite.trim())).also {invite=""}}},Modifier.testTag("room-join-confirm"),
                    enabled=canEdit && invite.length==16){Text("加入房间")}
            }
            SectionTitle("我参与的房间")
            if(list.isEmpty())QuietText("加入或创建后，可以在这里查看投票和结果。")
            list.forEach { item->ListAction(Icons.Outlined.Groups,item.title,phaseName(if(item.phase!="DONE" && item.expiresAt<=System.currentTimeMillis())"EXPIRED" else item.phase),
                Modifier.testTag("room-list-"+item.id),action={if(!busy)open(item.id)}) }
        } else if(r!=null){
            Text(phaseName(shownPhase.orEmpty())+" · "+r.members+" 人",style=MaterialTheme.typography.titleMedium)
            if(shownPhase=="COLLECTING"){
                r.joinCode?.let { code->
                    OutlinedButton({clipboard.setText(AnnotatedString(code));detail="房间码已复制"},Modifier.testTag("room-copy")){
                        Text("复制房间码  "+code.chunked(4).joinToString(" "))
                    }
                }
                RoomNomination(enabled=canEdit,onAdd={item->update("已收录到候选，相同条目只显示一次"){api.nominate(r.id,item)}})
            }
            if(shownPhase=="DONE"){
                val winner=r.choices.firstOrNull {it.id==r.winnerId}
                Surface(color=MaterialTheme.colorScheme.primaryContainer,shape=MaterialTheme.shapes.large){
                    Column(Modifier.fillMaxWidth().padding(18.dp)){
                        Text(if(r.chosenCard==null)"大家选了" else "第 ${r.chosenCard} 签抽中")
                        Text(winner?.dish.orEmpty(),Modifier.testTag("room-winner"),style=MaterialTheme.typography.headlineMedium)
                        Text(winner?.description.orEmpty())
                    }
                }
            }
            if(shownPhase=="DRAW"){
                val tied=r.choices.filter {it.id in r.tiedChoices}
                Text("最高票并列："+tied.joinToString("、"){it.dish},Modifier.testTag("room-tie"))
                QuietText("任选一张签。第一张翻开的签决定全房间的结果。")
                for(group in (1..tied.size).chunked(3))Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    group.forEach { n->FilledTonalButton({update{api.pickCard(r.id,DrawCard(n))}},
                        Modifier.testTag("room-card-$n"),enabled=canEdit){Text("第 $n 签")} }
                }
            }
            SectionTitle(if(shownPhase=="VOTING")"选你想吃的" else "本次候选")
            if(shownPhase=="VOTING")QuietText("${r.ballots} / ${r.members} 人已投票，结束前可以改选。")
            Column(Modifier.selectableGroup()){
                r.choices.forEach { item->
                    val voting=shownPhase=="VOTING"
                    val selectedItem=r.myChoice==item.id
                    val click=if(voting)Modifier.selectable(selected=selectedItem,enabled=canEdit,role=Role.RadioButton){
                        update{api.castVote(r.id,RoomBallot(item.id,r.myChoice))}
                    } else Modifier
                    Row(Modifier.fillMaxWidth().then(click).testTag("room-choice-"+item.id).padding(vertical=10.dp),
                        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
                        if(voting)RadioButton(selected=selectedItem,onClick=null)
                        Column(Modifier.weight(1f)){Text(item.dish);QuietText(item.description)}
                        if(shownPhase!="COLLECTING")Text("${item.votes} 票")
                    }
                    HorizontalDivider()
                }
            }
            if(r.owner && shownPhase=="COLLECTING")Button({update{api.startVoting(r.id)}},Modifier.testTag("room-start"),
                enabled=canEdit && r.members>=2 && r.choices.size>=2){Text("开始投票")}
            if(r.owner && shownPhase=="COLLECTING" && (r.members<2 || r.choices.size<2))QuietText("至少两人和两道候选菜就能开始。")
            if(r.owner && shownPhase=="VOTING")Button({closingBallots=r.ballots;form="finish"},Modifier.testTag("room-close"),enabled=canEdit && r.ballots>0){Text("结束投票")}
            if(form=="finish" && shownPhase=="VOTING")AlertDialog(onDismissRequest={form=""},title={Text("结束这轮投票？")},
                text={Text("已有 ${closingBallots} / ${r.members} 人投票。确定后将按已有票数计票。")},
                confirmButton={TextButton({update{api.finishVoting(r.id,RoomClose(closingBallots,closingBallots<r.members))}},enabled=canEdit){Text("确认结束")}},
                dismissButton={TextButton({form=""}){Text("继续投票")}})
        }
        TextButton({detail="";refresh++},enabled=canEdit,modifier=Modifier.testTag("room-refresh")){Text("刷新")}
    }
}

@Composable
private fun RoomNomination(enabled:Boolean,onAdd:(RoomProposal)->Unit){
    var shop by rememberSaveable {mutableStateOf("")}
    var dish by rememberSaveable {mutableStateOf("")}
    var spec by rememberSaveable {mutableStateOf("")}
    SectionTitle("提一道想吃的菜")
    Field("店铺或窗口",shop,{shop=it.take(80)},tag="room-shop")
    Field("菜名",dish,{dish=it.take(80)},tag="room-dish")
    Field("规格（选填）",spec,{spec=it.take(60)},tag="room-spec")
    OutlinedButton({onAdd(RoomProposal(shop,dish,spec))},Modifier.testTag("room-propose"),
        enabled=enabled && shop.isNotBlank() && dish.isNotBlank()){Text("加入候选")}
}
