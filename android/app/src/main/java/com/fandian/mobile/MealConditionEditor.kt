package com.fandian.mobile

import android.Manifest
import android.content.pm.PackageManager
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
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.*
import java.util.concurrent.atomic.AtomicBoolean

@Composable
internal fun MealConditionEditor(mode: Mode, close: () -> Unit, apply: (List<MealCondition>) -> Unit,
                                 initialText:String="",audioInput: () -> MealAudioInput = MealVoice::microphone) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scope = rememberCoroutineScope()
    var draft by rememberSaveable { mutableStateOf(initialText) }
    var message by rememberSaveable { mutableStateOf("") }
    var recording by remember { mutableStateOf(false) }
    var job by remember { mutableStateOf<Job?>(null) }
    val finish = remember { AtomicBoolean(false) }
    val reading = remember(draft,mode) { MealConditions.read(draft,mode) }
    fun start() {
        if (job!=null || !lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) return
        message="正在准备离线语音…"
        finish.set(false)
        job=scope.launch {
            try {
                val spoken=MealVoice.transcribe(context.applicationContext,audioInput,finish::get) {
                    withContext(Dispatchers.Main) { recording=true;message="正在听，最长 15 秒。说完点完成。" }
                }
                if (spoken.isBlank()) message="没有听清。可以重说，或直接打字。"
                else { draft=listOf(draft,spoken).filter(String::isNotBlank).joinToString("，").take(200);message="可以修改听到的文字。" }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { message="语音暂时不可用，可以重试或打字。" }
            catch (_: LinkageError) { message="此设备无法加载离线语音，可以打字。" }
            finally { recording=false;job=null }
        }
    }
    val requestMic=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) start() else message="未获麦克风权限，仍可打字。需要语音时可在应用权限中开启。"
    }
    DisposableEffect(lifecycle) {
        val observer=LifecycleEventObserver { _,event ->
            if (event==Lifecycle.Event.ON_STOP && job!=null) {
                job?.cancel();message="录音已中断，可以重说或继续打字。"
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer);job?.cancel() }
    }
    AlertDialog(onDismissRequest=close,title={Text("这顿想怎么吃？")},text={
        Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            QuietText(if(mode==Mode.DINE_IN)"例如「想吃面，15 元内，步行 5 分钟」" else "例如「想吃饭，20 元内，30 分钟送达」")
            OutlinedTextField(draft,{draft=it.take(200)},enabled=job==null,label={Text("这顿的条件")},
                modifier=Modifier.fillMaxWidth().testTag("condition-text"),minLines=2,maxLines=4)
            TextButton({
                if(recording) finish.set(true)
                else if(ContextCompat.checkSelfPermission(context,Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED) start()
                else requestMic.launch(Manifest.permission.RECORD_AUDIO)
            },enabled=recording || job==null,modifier=Modifier.testTag("condition-voice")) {
                Text(if(recording)"完成录音" else "用语音说")
            }
            if(message.isNotBlank()) QuietText(message)
            if(reading.items.isNotEmpty()) Text(reading.items.joinToString(" · "){it.label},style=MaterialTheme.typography.titleSmall)
            if(reading.unrecognized.isNotEmpty()) QuietText("待改写："+reading.unrecognized.joinToString("、"))
            if(reading.items.any { it.type==ConditionType.AVOID }) QuietText("按菜名和已有配料信息排除。涉及过敏请向店家核实。")
        }
    },confirmButton={TextButton({apply(reading.items)},enabled=reading.items.isNotEmpty() && reading.unrecognized.isEmpty() && job==null,
        modifier=Modifier.testTag("condition-apply")){Text("应用到这顿")}},
        dismissButton={TextButton(close){Text("取消")}})
}
