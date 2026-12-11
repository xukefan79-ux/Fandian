package com.fandian.mobile

import android.content.Context
import android.graphics.Bitmap
import android.util.Base64
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.google.gson.Gson
import com.google.gson.JsonParser
import kotlinx.coroutines.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.Proxy
import java.util.concurrent.TimeUnit
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

data class VisionReview(val name:String,val drink:Boolean,val amount:Int,val kcal:Double,
    val protein:Double,val carbs:Double,val fat:Double,val fiber:Double,val note:String) {
    fun at(qty:Int):Nutrients {
        val k=qty.toDouble()/amount
        return Nutrients(kcal*k,protein*k,carbs*k,fat*k,fiber*k)
    }
    fun json():String=Gson().toJson(this)
    companion object {
        fun parse(json:String):VisionReview?=runCatching {
            val obj=JsonParser.parseString(json).asJsonObject
            require(listOf("name","drink","amount","kcal","protein","carbs","fat","fiber","note")
                .all { obj.has(it) && !obj[it].isJsonNull })
            require(obj["drink"].asJsonPrimitive.isBoolean && obj["amount"].asDouble%1.0==0.0)
            val value=Gson().fromJson(obj,VisionReview::class.java)
            require(value.name.isNotBlank() && value.name.length<=60 && value.note.length<=240 && value.amount in 1..5000)
            require(value.kcal in 0.0..value.amount*10.0)
            require(listOf(value.protein,value.carbs,value.fat,value.fiber).all { it in 0.0..value.amount*1.2 })
            value
        }.getOrNull()
    }
}

// No API credentials in the APK. A user-started Mac process pairs over adb reverse.
// Verify the relay before any photo bytes leave the phone, use no redirect or proxy.
private object VisionBridge {
    private const val endpoint="http://127.0.0.1:18764"
    private val client=OkHttpClient.Builder().proxy(Proxy.NO_PROXY).followRedirects(false)
        .retryOnConnectionFailure(false).connectTimeout(3,TimeUnit.SECONDS)
        .readTimeout(48,TimeUnit.SECONDS).callTimeout(52,TimeUnit.SECONDS).build()
    private fun mac(pair:String,value:String):String {
        val h=Mac.getInstance("HmacSHA256")
        h.init(SecretKeySpec(pair.toByteArray(),"HmacSHA256"))
        return Base64.encodeToString(h.doFinal(value.toByteArray()),Base64.NO_WRAP)
    }
    suspend fun ask(context:Context,image:Bitmap,hint:String):Pair<VisionReview?,String> = withContext(Dispatchers.IO) {
        val pair=runCatching { File(context.filesDir,"vision-pair").readText().trim() }.getOrNull()
        val connect="请通过 USB 连接电脑并启动本机识别助手。仍可用手机离线识别。"
        if(pair==null || pair.length!=64) return@withContext null to connect
        val nonce=newId()
        val probe=Request.Builder().url("$endpoint/pair/$nonce").build()
        client.newCall(probe).execute().use {
            if(!it.isSuccessful || it.body?.string()!=mac(pair,"server:$nonce"))return@withContext null to connect
        }
        ensureActive()
        val bytes=ByteArrayOutputStream().use {
            check(image.compress(Bitmap.CompressFormat.JPEG,82,it))
            it.toByteArray()
        }
        val body=Gson().toJson(mapOf("image" to Base64.encodeToString(bytes,Base64.NO_WRAP),"hint" to hint))
        val request=Request.Builder().url("$endpoint/review")
            .header("X-Nonce",nonce).header("X-Proof",mac(pair,"client:$nonce:$body"))
            .post(body.toRequestBody("application/json; charset=utf-8".toMediaType())).build()
        client.newCall(request).execute().use { r ->
            val result=if(r.isSuccessful) VisionReview.parse(r.body?.string().orEmpty()) else null
            result to when(r.code){
                401,403 -> "连接验证失败，请检查电脑端配置。"
                422 -> "看不清食物，请换张照片或补充名称和份量。"
                429 -> "请求频繁或额度不足，请稍后重试。"
                else -> "未收到完整估算，可以修改补充信息后再试。"
            }
        }
    }
}

@Composable
fun VisionReviewAction(image:Bitmap,apply:(VisionReview)->Unit) {
    val context=LocalContext.current.applicationContext
    val scope=rememberCoroutineScope()
    var show by remember { mutableStateOf(false) }
    var hint by rememberSaveable { mutableStateOf("") }
    var running by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf("") }
    var offered by remember { mutableStateOf<VisionReview?>(null) }
    TextButton({ show=true },enabled=!running) { Text(if(running)"正在复核…" else "补充信息，用 OpenAI 复核") }
    if(problem.isNotBlank()) QuietText(problem)
    if(show) AlertDialog(
        onDismissRequest={show=false},title={Text("用 OpenAI 复核这张照片？")},
        text={
            Column(verticalArrangement=Arrangement.spacedBy(12.dp)){
                Text("经 USB 连接的电脑，只发送当前照片和下面的补充信息给 OpenAI。调用可能产生费用。")
                OutlinedTextField(hint,{if(it.length<=240)hint=it},label={ Text("补充信息（选填）") },
                    placeholder={Text("例如杯子 500 毫升，半糖，只喝了一半")},maxLines=4)
            }
        },
        confirmButton={TextButton({
            show=false;running=true;problem=""
            scope.launch {
                try{
                    val (result,message)=VisionBridge.ask(context,image,hint.trim())
                    if(result==null)problem=message else offered=result
                } catch(e:CancellationException){throw e}
                catch(_:Exception){problem="无法连接识别助手，请检查 USB 连接和电脑端服务。可以继续手动记录。"}
                finally {running=false}
            }
        }){Text("发送并估算")}},
        dismissButton={TextButton({show=false}){Text("取消")}}
    )
    offered?.let { r ->
        AlertDialog(onDismissRequest={offered=null},title={Text(r.name)},text={
            Text("约 ${r.amount} ${if(r.drink) "毫升" else "克"} · ${r.kcal.display()} 千卡\n${r.note}\n\n采用后会替换当前食物、份量和配料，仍可修改。")
        },confirmButton={TextButton({apply(r);offered=null}){Text("采用估算")}},
            dismissButton={TextButton({offered=null}){Text("保留原记录")}})
    }
}
