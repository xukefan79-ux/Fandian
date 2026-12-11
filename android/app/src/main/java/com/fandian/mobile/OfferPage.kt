package com.fandian.mobile

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.google.gson.Gson
import java.time.Instant
import java.time.format.DateTimeFormatter

data class Offer(val platform:String,val fulfillment:String,val spec:String,val source:String,val observedAt:Long,
    val validUntil:Long?,val itemCents:Int,val packingCents:Int,val deliveryCents:Int,val minimumCents:Int,
    val confirmedDiscountCents:Int,val etaMinutes:Int?)
data class OfferRequest(val spec:String,val offers:List<Offer>)
data class PricedOption(val offer:Offer,val totalCents:Int,val eligible:Boolean,val issues:List<String>)
data class OfferResult(val comparedAt:Long,val options:List<PricedOption>,val cheapest:List<PricedOption>,
    val fastest:List<PricedOption>,val pickup:List<PricedOption>)

private val quoteTime=DateTimeFormatter.ofPattern("MM-dd HH:mm").withZone(CampusZone)

@Composable
fun OfferPage(shop:Shop,dish:Dish,view:MealState,model:MealViewModel,back:()->Unit) {
    val gson=remember { Gson() }
    var data by rememberSaveable(dish.id){mutableStateOf("[]")}
    val offers=remember(data){gson.fromJson(data,Array<Offer>::class.java).toList()}
    var resultJson by rememberSaveable(dish.id){mutableStateOf("")}
    val result=remember(resultJson){if(resultJson.isEmpty())null else gson.fromJson(resultJson,OfferResult::class.java)}
    var spec by rememberSaveable(dish.id){mutableStateOf(dish.menuSource?.spec?.takeUnless { it=="规格未注明" } ?: dish.standardGrams?.let{"${it}克"}.orEmpty())}
    var editing by rememberSaveable{mutableStateOf(false)}
    fun setOffers(values:List<Offer>){data=gson.toJson(values);resultJson=""}
    if(editing) {
        OfferEditor(spec,{editing=false}) { offer ->
            setOffers(offers.filterNot { it.platform==offer.platform && it.fulfillment==offer.fulfillment }+offer)
            editing=false
        }
        androidx.activity.compose.BackHandler{editing=false}
        return
    }
    ScreenColumn {
        EditorHeader("同款比价",back)
        SectionTitle(dish.name)
        QuietText(shop.name+" · 手动录入同一家店、同一规格的当前报价")
        if(offers.isEmpty()) Field("比较规格",spec,{spec=it.take(80)},tag="compare-spec") else Capsule(spec)
        offers.forEach { offer ->
            Panel {
                Text(offer.platform+" · "+if(offer.fulfillment=="PICKUP")"自取" else "配送",style=MaterialTheme.typography.titleMedium)
                QuietText("商品 ${price(offer.itemCents)} · 包装 ${price(offer.packingCents)} · 配送 ${price(offer.deliveryCents)}")
                QuietText("起订 ${price(offer.minimumCents)} · 已确认优惠 ${price(offer.confirmedDiscountCents)}")
                QuietText("手动报价 · ${quoteTime.format(Instant.ofEpochMilli(offer.observedAt))} 核对 · "+
                    (offer.validUntil?.let{"有效至 "+quoteTime.format(Instant.ofEpochMilli(it))} ?: "有效期未知"))
                TextButton({setOffers(offers-offer)},enabled=!view.busy){Text("移出本次比较")}
            }
        }
        OutlinedButton({editing=true},enabled=spec.isNotBlank()&&!view.busy&&offers.size<20,
            modifier=Modifier.fillMaxWidth().testTag("add-offer")){Text("录入平台报价")}
        Button({model.compareOffers(OfferRequest(spec.trim(),offers)){resultJson=gson.toJson(it)}},
            enabled=offers.size>=2 && !view.busy && !view.needsNetwork && (view.guest || view.snapshot.syncedDiary!=null),
            modifier=Modifier.fillMaxWidth().testTag("run-compare")){
            Text(if(view.busy)"正在比较…" else "比较到手价")
        }
        if(!view.guest && view.snapshot.syncedDiary==null) QuietText("当前服务未启用新版比价接口。")
        else if(view.needsNetwork)QuietText("联网后可比较，当前报价暂留在本页。")
        else if(offers.size<2)QuietText("至少录入两条报价后可比较。")
        result?.let { report ->
            SectionTitle("比价结果")
            QuietText("按 ${quoteTime.format(Instant.ofEpochMilli(report.comparedAt))} 已确认的报价计算")
            report.options.sortedBy { if(it.eligible)it.totalCents else Int.MAX_VALUE }.forEach { option ->
                Panel {
                    Text(option.offer.platform+" · "+price(option.totalCents),style=MaterialTheme.typography.titleMedium)
                    val labels=buildList {
                        if(option in report.cheapest)add("最低价")
                        if(option in report.fastest)add("最快")
                        if(option in report.pickup)add("可自取")
                        option.offer.etaMinutes?.let{add("约 ${it} 分钟")}
                        addAll(option.issues)
                    }
                    if(labels.isNotEmpty()) QuietText(labels.joinToString(" · "))
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun OfferEditor(spec:String,back:()->Unit,add:(Offer)->Unit){
    var platform by rememberSaveable { mutableStateOf("美团") }
    var pickup by rememberSaveable { mutableStateOf(false) }
    var item by rememberSaveable { mutableStateOf("") }
    var packing by rememberSaveable { mutableStateOf("0") }
    var delivery by rememberSaveable { mutableStateOf("0") }
    var minimum by rememberSaveable { mutableStateOf("0") }
    var discount by rememberSaveable { mutableStateOf("0") }
    var eta by rememberSaveable { mutableStateOf("") }
    var valid by rememberSaveable { mutableStateOf("") }
    var error by rememberSaveable { mutableStateOf("") }
    ScreenColumn {
        EditorHeader("录入报价",back)
        QuietText("请按刚刚看到的 ${spec} 报价填写，无费用填 0。重复录入同平台同取餐方式会替换本次报价。")
        Field("平台",platform,{platform=it.take(40)},tag="quote-platform")
        SwitchBar(listOf("配送","自取"),if(pickup)1 else 0){pickup=it==1}
        Field("商品价（元）",item,{item=it},tag="quote-price",keyboard=KeyboardType.Decimal)
        Field("包装费（元）",packing,{packing=it},keyboard=KeyboardType.Decimal)
        if(!pickup)Field("配送费（元）",delivery,{delivery=it},keyboard=KeyboardType.Decimal)
        Field("起订金额（元）",minimum,{minimum=it},keyboard=KeyboardType.Decimal)
        Field("确认可用优惠（元）",discount,{discount=it},keyboard=KeyboardType.Decimal)
        Field("送达或取餐分钟数（选填）",eta,{eta=it},keyboard=KeyboardType.Number)
        Field("价格还有效多少分钟（未知留空）",valid,{valid=it},tag="quote-valid",keyboard=KeyboardType.Number)
        if(error.isNotEmpty()) Text(error,color=MaterialTheme.colorScheme.error)
        Button({
            val cents=listOf(item,packing,if(pickup)"0" else delivery,minimum,discount).map(::yuan)
            val etaMin=eta.toIntOrNull()
            val validMin=valid.toIntOrNull()
            error=when {
                platform.isBlank() || cents.any{it==null}->"请填写平台和有效金额。"
                cents[4]!!>cents.take(3).sumOf { it!! }->"优惠超过商品和费用合计。"
                eta.isNotBlank() && etaMin !in 0..1440->"预计时间可填 0 到 1440 分钟。"
                valid.isNotBlank() && validMin !in 0..43200->"有效时长可填 0 到 43200 分钟。"
                else->""
            }
            if(error.isEmpty()){
                val seen=System.currentTimeMillis()
                add(Offer(platform.trim(),if(pickup)"PICKUP" else "DELIVERY",spec.trim(),"MANUAL",seen,
                    validMin?.let{seen+it*60000L},cents[0]!!,cents[1]!!,cents[2]!!,cents[3]!!,cents[4]!!,etaMin))
            }
        },modifier=Modifier.fillMaxWidth().testTag("save-offer")){Text("加入本次比较")}
        Spacer(Modifier.height(24.dp))
    }
}
