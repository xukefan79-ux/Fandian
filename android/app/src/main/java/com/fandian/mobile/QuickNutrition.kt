package com.fandian.mobile

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

data class FoodRef(
    val name:String, val fdc:Int, val portion:Int, val aliases:List<String>,
    val drink:Boolean, val source:String, val kcal:Double, val protein:Double,
    val carbs:Double, val fat:Double, val fiber:Double
) {
    fun at(amount:Double): Nutrients {
        val k=amount/100.0
        return Nutrients(kcal*k,protein*k,carbs*k,fat*k,fiber*k)
    }
    val milkShare get() = when(name) { "拿铁"->0.75; "奶茶"->0.30; else->0.0 }
    val unit get()=if(drink) "毫升" else "克"
}

data class Nutrients(val kcal:Double,val protein:Double,val carbs:Double,val fat:Double,val fiber:Double) {
    operator fun plus(b:Nutrients) = Nutrients(kcal+b.kcal,protein+b.protein,carbs+b.carbs,fat+b.fat,fiber+b.fiber)
}

class FoodCatalog(val all:List<FoodRef>) {
    val foods=all.filter { it.fdc>0 }
    private val byName=foods.associateBy { it.name }
    private val aliases=foods.flatMap { f -> f.aliases.map { it.lowercase() to f } }.toMap()
    fun match(name:String):FoodRef? = byName[name.trim()] ?: aliases[name.trim().lowercase()]
    fun suggestions(query:String,drink:Boolean):List<FoodRef> {
        val q=query.trim()
        return foods.filter { it.drink==drink && (q.isEmpty() || it.name.contains(q,true) ||
            it.aliases.any { term -> term.contains(q,true) }) }.take(6)
    }
    fun estimate(food:FoodRef, amount:Int, milk:Int=0, sugar:Int=0, oil:Int=0): Nutrients {
        require(amount in 1..5000 && milk in 0..amount && sugar in 0..250 && oil in 0..200)
        return food.at((amount-milk).toDouble()) + byName.getValue("纯牛奶").at(milk.toDouble()) +
            byName.getValue("白糖").at(sugar.toDouble()) + byName.getValue("食用油").at(oil.toDouble())
    }
}

data class MealPart(val name:String, val amount:Int, val unit:String, val eatenPercent:Int, val labelKcal:Double?=null) : java.io.Serializable {
    val consumed get() = amount*eatenPercent/100.0
    val description get() = "$name ${consumed.display()} ${if(unit=="ml") "毫升" else "克"}"
}

internal data class TrayTotals(val knownEnergy:Double,val missingEnergy:Int,val kcal:Double?,val macros:Nutrients?)

internal fun FoodCatalog.trayTotals(parts:List<MealPart>):TrayTotals {
    val estimates=parts.map { part ->
        val food=match(part.name)?.takeIf { (part.unit=="ml")==it.drink }
        val estimate=food?.let {
            val milk=part.consumed*it.milkShare
            it.at(part.consumed-milk)+match("纯牛奶")!!.at(milk)
        }
        (part.labelKcal?.times(part.eatenPercent/100.0) ?: estimate?.kcal) to estimate
    }
    val known=estimates.sumOf { it.first?:0.0 }
    val missing=estimates.count { it.first==null }
    val macros=if(parts.isNotEmpty() && estimates.all { it.second!=null })
        estimates.map { it.second!! }.reduce(Nutrients::plus) else null
    return TrayTotals(known,missing,known.takeIf { parts.isNotEmpty() && missing==0 },macros)
}

data class WeighedItem(val name:String,val grams:Int,val plate:PlateReading,val framing:String?=null)

data class DeviceMeal(
    val id:String, val eatenAt:Long, val name:String, val amount:Int,
    val drink:Boolean, val occasion:String, val priceCents:Int?, val kcal:Double?,
    val protein:Double?, val carbs:Double?, val fat:Double?, val fiber:Double?,
    val source:String, val supplements:String, val photo:Boolean,
    val weighedPlate:PlateReading?=null, val parts:List<MealPart>?=null, val weighedItems:List<WeighedItem>?=null, val menuStoreId:Long?=null
) {
    val amountText get() = if(!parts.isNullOrEmpty()) "1 餐 · ${parts.size} 项" else "$amount " + if(drink) "毫升" else "克"
    val energyText get() = kcal?.let { "约 ${it.display()} 千卡" } ?: "热量未填"
}

// Only declared scale measurements can be used as a reference. Never train on
// previous estimates, and never convert apparent plate area to drink volume.
internal fun calibratedGrams(plate:PlateReading, food:FoodRef, catalog:FoodCatalog, rows:List<DeviceMeal>, framing:String?=null):Int? {
    if(food.drink) return null
    val references=rows.asSequence().filter { it.photo }.flatMap { row ->
        val single=row.weighedPlate?.takeIf { framing==null && !row.drink && catalog.match(row.name)?.name==food.name }
            ?.let { Calibration(it,row.amount) }
        sequenceOf(single).filterNotNull()+row.weighedItems.orEmpty().asSequence()
            .filter { framing!=null && it.framing==framing && catalog.match(it.name)?.name==food.name }
            .map { Calibration(it.plate,it.grams) }
    }.take(8).toList()
    return PortionMath.estimate(plate,references)?.takeIf { it in 1..5000 }
}

private fun IntakeRange.withEntries(entries:List<DeviceMeal>) = copy(
    mealCount=mealCount+entries.size, spendCents=spendCents+entries.sumOf { it.priceCents ?: 0 },
    kcal=kcal+entries.sumOf { it.kcal ?: 0.0 }, protein=protein+entries.sumOf { it.protein ?: 0.0 },
    fiber=fiber+entries.sumOf { it.fiber ?: 0.0 },
    unknownProtein=unknownProtein+entries.count { it.protein==null },
    unknownFiber=unknownFiber+entries.count { it.fiber==null },
    unknownKcal=unknownKcal+entries.count { it.kcal==null }
)

// Merge only at display time. The server's cache is never populated with local-only rows.
fun MealState.combinedStats(days:Int, now:LocalDate=LocalDate.now(CampusZone)):Statistics? {
    val remote=if(days==7)snapshot.week else snapshot.month
    val diary=diaryMeals()
    if (!guest && remote==null && diary.isEmpty()) return null
    val monday=now.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    val periodStart=now.minusDays(days-1L)
    fun from(date:LocalDate) = diary.filter { it.eatenAt.localDate() in date..now }
    val localToday=from(now)
    // After an offline midnight, rebuild the visible totals from dated cached rows.
    fun cloud(date:LocalDate, range:IntakeRange?):IntakeRange {
        if (remote?.date==now.toString() && range!=null) return range
        val matches=snapshot.history.filter { it.eatenAt.localDate() in date..now }
        return IntakeRange(matches.size, matches.sumOf { it.totalCents }, matches.sumOf { it.kcal },
            matches.sumOf { it.protein ?: 0.0 }, matches.sumOf { it.fiber ?: 0.0 },
            matches.count { it.protein==null },matches.count { it.fiber==null })
    }
    val today=cloud(now,remote?.today).withEntries(localToday)
    val budget=snapshot.settings.dailyBudgetCents
    return Statistics(days,now.toString(),monday.toString(),budget-today.spendCents,budget>0,today,
        cloud(monday,remote?.week).withEntries(from(monday)),
        cloud(periodStart,remote?.period).withEntries(from(periodStart)),if(guest) targets else remote?.targets)
}
