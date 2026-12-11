package com.fandian.mobile

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.math.BigDecimal
import java.math.RoundingMode

internal data class UnitPortion(val total:Int,val basis:String)

internal fun unitPortion(each:String,count:String,unit:String):UnitPortion? {
    val decimal=Regex("[0-9]{1,4}(?:[.][0-9]{1,3})?")
    if(!decimal.matches(each) || !decimal.matches(count))return null
    val size=each.toBigDecimal()
    val units=count.toBigDecimal()
    val total=size*units
    if(size.signum()<=0 || units.signum()<=0 || total<BigDecimal.ONE || total>BigDecimal(5000))return null
    return UnitPortion(total.setScale(0,RoundingMode.HALF_UP).toInt(),
        "${size.stripTrailingZeros().toPlainString()} $unit/份 × ${units.stripTrailingZeros().toPlainString()} 份")
}

@Composable
internal fun PortionUnits(unit:String,whole:Boolean,onApply:(UnitPortion)->Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    val focus=androidx.compose.ui.platform.LocalFocusManager.current
    TextButton({focus.clearFocus();open=true},Modifier.testTag("unit-open")){Text("按包装或份数换算")}
    if(!open)return
    var each by rememberSaveable(unit) { mutableStateOf("") }
    var count by rememberSaveable(unit) { mutableStateOf("") }
    val result=unitPortion(each.trim(),count.trim(),unit)
    AlertDialog(onDismissRequest={open=false},title={Text("份量换算")},text={
        Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
            QuietText(if(unit=="毫升")"一份可以是一盒、一瓶或一杯，请填包装标示或量杯读数。" else "一份可以是一包、一块或一个，请填可食部分的净重。")
            Field("每份$unit",each,{each=it.take(10)},tag="unit-each",keyboard=KeyboardType.Decimal)
            Field(if(whole)"照片里共有几份" else "实际吃喝了几份",count,{count=it.take(10)},tag="unit-count",keyboard=KeyboardType.Decimal)
            if(whole)QuietText("吃了多少可在返回后调整食用比例。")
            if(result!=null)Text("合计 ${result.total} $unit",Modifier.testTag("unit-total"))
            else if(each.isNotBlank() && count.isNotBlank()) QuietText("请填正数，合计需在 1–5000 $unit 内，最多三位小数。")
        }
    },confirmButton={TextButton({result?.let(onApply);open=false},enabled=result!=null,modifier=Modifier.testTag("unit-apply")){Text("使用此份量")}},
        dismissButton={TextButton({open=false}){Text("取消")}})
}
