package com.fandian.mobile

import java.math.BigDecimal
import java.math.RoundingMode

// Server accepts thousandths. Round once at the transport boundary for stable retries.
private fun Double.wireValue() = BigDecimal.valueOf(this).setScale(3,RoundingMode.HALF_UP).toDouble()

data class DiaryFood(val name:String,val amount:Int,val unit:String,val eatenAt:Long,val occasion:String,
    val priceCents:Int?, val kcal:Double?,val protein:Double?,val carbs:Double?,val fat:Double?,
    val fiber:Double?,val sodiumMg:Double?,val source:String,val note:String,val parts:List<MealPart>?=null)
data class DiaryChange(val baseRevision:Long,val food:DiaryFood)
data class SyncedEntry(val id:String,val revision:Long,val food:DiaryFood) {
    fun display(local:DeviceMeal?):DeviceMeal = with(food){
        DeviceMeal(id,eatenAt,name,amount,unit=="ml",occasion,priceCents,kcal,protein,carbs,fat,fiber,
            when(source){"LABEL"->"按标签填写";"PHOTO_ESTIMATE"->"照片估算";"ORDER_IMPORT"->"订单导入";else->"手动确认"},
            note,local?.photo==true,local?.weighedPlate,parts,local?.weighedItems)
    }
}

fun DeviceMeal.forSync() = DiaryFood(name,amount,if(!parts.isNullOrEmpty())"meal" else if(drink)"ml" else "g",eatenAt,occasion,priceCents,
    kcal?.wireValue(),protein?.wireValue(),carbs?.wireValue(),fat?.wireValue(),fiber?.wireValue(),null,
    if(photo)"PHOTO_ESTIMATE" else "MANUAL",listOf(source,supplements).filter(String::isNotBlank).joinToString(" · "),parts)

fun MealState.diaryMeals():List<DeviceMeal> {
    val merged = deviceMeals.associateByTo(LinkedHashMap()) { it.id }
    snapshot.syncedDiary.orEmpty().forEach { row -> merged[row.id]=row.display(merged[row.id]) }
    return merged.values.sortedByDescending { it.eatenAt }
}
