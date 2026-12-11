package com.fandian.mobile

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.ZonedDateTime

@Composable
internal fun PhotoActions(error: (String)->Unit, loaded: (Bitmap)->Unit) {
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    var pending by rememberSaveable { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    val actualLoaded by rememberUpdatedState(loaded)
    fun read(uri:Uri){
        loading=true
        scope.launch {
            val picture=withContext(Dispatchers.IO){PhotoFiles.fromUri(context,uri)}
            loading=false
            if(picture==null) error("无法打开这张照片，请重新选择。") else actualLoaded(picture)
        }
    }
    val gallery=rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if(uri!=null) read(uri) }
    val camera=rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        if(success&&pending.isNotBlank()) read(Uri.parse(pending))
        pending=""
    }
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
        Button({
            runCatching{
                val dir=File(context.cacheDir,"captures")
                check(dir.isDirectory||dir.mkdirs())
                val target=File.createTempFile("meal-",".jpg",dir)
                val uri=FileProvider.getUriForFile(context,"${context.packageName}.photos",target)
                pending=uri.toString()
                camera.launch(uri)
            }.onFailure{error("相机暂时不可用，可以从相册选图。")}
        },enabled=!loading,modifier=Modifier.weight(1f).heightIn(min=48.dp).testTag("camera")){
            Icon(Icons.Outlined.CameraAlt,null,Modifier.size(19.dp));Spacer(Modifier.width(7.dp));Text("拍一张")
        }
        OutlinedButton({
            runCatching{gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))}
                .onFailure{error("无法打开相册。")}
        },enabled=!loading,modifier=Modifier.weight(1f).heightIn(min=48.dp).testTag("gallery")){
            Icon(Icons.Outlined.PhotoLibrary,null,Modifier.size(19.dp));Spacer(Modifier.width(7.dp));Text("选照片")
        }
    }
}

@Composable
fun MealPhotoPage(shop:Shop,dish:Dish,view:MealState,model:MealViewModel,back:()->Unit,saved:()->Unit) {
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    val vision=remember { FoodVision(context.applicationContext) }
    var path by rememberSaveable { mutableStateOf("") }
    var lastEstimatedPath by rememberSaveable { mutableStateOf("") }
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var estimate by remember { mutableStateOf<PortionEstimate?>(null) }
    var grams by rememberSaveable { mutableStateOf(dish.standardGrams?.toString().orEmpty()) }
    var energyText by rememberSaveable { mutableStateOf("") }
    var food by rememberSaveable { mutableStateOf(costText(dish.priceCents)) }
    var fee by rememberSaveable { mutableStateOf(costText(shop.deliveryCents?:0)) }
    var time by rememberSaveable { mutableStateOf(nowMeal()) }
    var key by rememberSaveable { mutableStateOf(newId()) }
    var enteredAt by rememberSaveable { mutableLongStateOf(0) }
    var error by rememberSaveable { mutableStateOf("") }
    var analysis by remember { mutableStateOf(false) }

    LaunchedEffect(path) {
        if(path.isBlank()) return@LaunchedEffect
        analysis=true
        val incoming=withContext(Dispatchers.IO){PhotoFiles.read(context,path)}
        bitmap=incoming
        if(incoming==null){ analysis=false; return@LaunchedEffect }
        val refs=model.refs(dish)
        estimate=if(refs.isEmpty()) null else withContext(Dispatchers.Default){
            vision.estimate(incoming,VisionDish(dish.id,dish.name,dish.standardGrams,refs.last().path,refs))
        }
        if (lastEstimatedPath != path) {
            estimate?.let { grams = it.grams.toString() }
            lastEstimatedPath = path
        }
        analysis=false
    }
    ScreenColumn {
        EditorHeader("拍照估量",back)
        Text(dish.name,style=MaterialTheme.typography.titleLarge)
        QuietText("${shop.name} · ${shop.mode.title}")
        val preview=bitmap
        if(preview!=null) Image(preview.asImageBitmap(),"待记录的餐食照片",
            Modifier.fillMaxWidth().height(185.dp).clip(MaterialTheme.shapes.large), contentScale=ContentScale.Crop)
        else EmptyCard("把整只餐具拍进去","从正上方拍摄，尽量让餐具居中。若有同款餐具的实称参考照，系统可比较照片估量。")
        PhotoActions({error=it}) { image ->
            scope.launch {
                val newPath=runCatching{withContext(Dispatchers.IO){PhotoFiles.persistDraft(context,image)}}.getOrNull()
                if(newPath==null) error="暂时不能读取照片，请重拍。"
                else { key=newId(); enteredAt=System.currentTimeMillis(); energyText=""; error=""; path=newPath }
            }
        }
        if(analysis) LinearProgressIndicator(Modifier.fillMaxWidth())
        val take=estimate
        if(take!=null) {
            Surface(color=MaterialTheme.colorScheme.primaryContainer,shape=MaterialTheme.shapes.large) {
                Column(Modifier.fillMaxWidth().padding(15.dp)) {
                    Text("约 ${take.from}–${take.to} 克",style=MaterialTheme.typography.titleLarge,
                        color=MaterialTheme.colorScheme.onPrimaryContainer)
                    QuietText("${take.source}，请按实际吃掉的量调整。")
                }
            }
        } else if(preview!=null&&!analysis) QuietText("照片暂时无法自动估量。请确认实际吃掉的份量，也可以回菜单添加同款餐具的实称参考照。")
        Field("实际吃掉的估算克重",grams,{grams=it},keyboard=KeyboardType.Number,tag="meal-grams")
        val implied=grams.toIntOrNull()?.let(dish::kcalAt)
        if(implied!=null) QuietText("按标准份换算约 ${implied.display()} 千卡")
        else Field("估算热量（千卡）",energyText,{energyText=it},keyboard=KeyboardType.Decimal,tag="meal-kcal")
        Field("实付菜价（元）",food,{food=it},keyboard=KeyboardType.Decimal)
        if(shop.mode==Mode.DELIVERY) Field("实付配送费（元）",fee,{fee=it},keyboard=KeyboardType.Decimal)
        Options("餐次",MealType.values().toList(),time,{it.title},{time=it})
        if(error.isNotBlank()) Text(error,color=MaterialTheme.colorScheme.error)
        Button({
            val actual=grams.toIntOrNull()?.takeIf{it in 1..3000}
            val paid=yuan(food)
            val delivery=if(shop.mode==Mode.DELIVERY)yuan(fee) else 0
            val energy=implied ?: energyText.toDoubleOrNull()?.takeIf{it.isFinite()&&it in 0.0..9000.0}
            if(actual==null||paid==null||delivery==null||energy==null||preview==null){
                error="请确认照片、克重、热量和实付金额。";return@Button
            }
            error=""
            model.record(MealForm(key,enteredAt.takeIf { it>0 }?:System.currentTimeMillis(),time,shop.mode,shop.id,
                dish.id,paid,delivery,actual,if(implied==null)energy else null,
                if(take!=null&&take.grams==actual)"REFERENCE_PHOTO" else "USER_CONFIRMED"),preview,saved)
        },enabled=preview!=null&&!analysis&&!view.busy&&!view.savingLocal&&!view.needsNetwork,
            modifier=Modifier.fillMaxWidth().heightIn(min=52.dp).testTag("save-meal")) {
            Text(if(view.savingLocal)"正在保存…" else if(view.busy)"正在上传…" else "确认记录")
        }
        if(view.needsNetwork) QuietText("联网并收到服务端确认后才会写入日记。")
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
fun CalibrationPage(dish:Dish,model:MealViewModel,close:()->Unit,after:()->Unit) {
    val scope=rememberCoroutineScope()
    var picture by remember { mutableStateOf<Bitmap?>(null) }
    var grams by rememberSaveable { mutableStateOf("") }
    var message by rememberSaveable { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    val current=model.refs(dish)
    ScreenColumn {
        EditorHeader("实称参考照",close)
        Text(dish.name,style=MaterialTheme.typography.titleLarge)
        QuietText("称一次、拍一张，用同款餐具记录不同份量。尽量从正上方拍全餐具。")
        if(current.isNotEmpty()) Text("本机已保存 ${current.joinToString("、"){ "${it.grams} 克" }}")
        picture?.let { Image(it.asImageBitmap(),"实称参考照片",Modifier.fillMaxWidth().height(175.dp).clip(MaterialTheme.shapes.large),
            contentScale=ContentScale.Crop) }
        PhotoActions({message=it}) { picture=it }
        Field("秤上净重（克）",grams,{grams=it},keyboard=KeyboardType.Number)
        if(message.isNotBlank()) Text(message,color=MaterialTheme.colorScheme.error)
        Button({
            val photo=picture ?: return@Button
            val mass=grams.toIntOrNull()?.takeIf{it in 1..3000}
            if(mass==null){message="请输入扣除餐具后的实称重量。";return@Button}
            saving=true
            scope.launch {
                val stored=runCatching{model.addRef(dish,photo,mass)}
                saving=false
                if(stored.isSuccess) after() else message="保存失败，请再试一次。"
            }
        },enabled=picture!=null&&!saving,modifier=Modifier.fillMaxWidth().heightIn(min=52.dp)){Text("保存实称参考")}
        Spacer(Modifier.height(14.dp))
    }
}

internal fun nowMeal():MealType = when(ZonedDateTime.now(CampusZone).hour) {
    in 0..9 -> MealType.BREAKFAST
    in 10..15 -> MealType.LUNCH
    else -> MealType.DINNER
}
