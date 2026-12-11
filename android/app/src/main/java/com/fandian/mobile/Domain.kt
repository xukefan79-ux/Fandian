package com.fandian.mobile

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import java.util.UUID
import kotlin.math.abs
import kotlin.math.roundToInt

enum class EquationSex(val title: String) { FEMALE("女"), MALE("男") }
enum class ActivityLevel(val title: String) { INACTIVE("较少"), LOW("轻度"), ACTIVE("中等"), VERY_ACTIVE("较高") }
enum class Mode(val title: String) { DINE_IN("堂食"), DELIVERY("外卖") }
enum class Source(val title: String) { OFFLINE("线下"), DELIVERY("外卖") }
enum class MealType(val title: String) { BREAKFAST("早餐"), LUNCH("午餐"), DINNER("晚餐") }
enum class FoodGroup(val title: String) {
    RICE("饭"), NOODLES("面"), DUMPLINGS("点心"), SET("套餐"), SIDE("小菜"), SOUP("汤饮"), STAPLE("主食")
}

const val CAMPUS = "西北民族大学榆中校区"
val CampusZone: ZoneId = ZoneId.of("Asia/Shanghai")
data class Profile(val age: Int, val heightCm: Double, val weightKg: Double, val sex: EquationSex, val activity: ActivityLevel) {
    fun isValid() = age in 19..100 && heightCm in 120.0..230.0 && weightKg in 35.0..250.0
}

data class Settings(
    val person: Profile? = null, val budgetCents: Int = 2000, val dailyBudgetCents: Int = 0,
    val walkMinutes: Int = 10, val deliveryMinutes: Int = 45, val maxDeliveryCents: Int = 600,
    val preference: String = "", val avoid: List<String> = emptyList()
)

data class Targets(val restingKcal: Int, val dailyKcal: Int, val proteinG: Int, val fiberG: Int)

data class PhotoRef(val path: String, val grams: Int, val sample: Boolean = false)

data class Dish(
    val id: Long, val storeId: Long, val name: String, val kind: FoodGroup, val priceCents: Int,
    val standardGrams: Int?, val kcal: Double?, val protein: Double?, val carbs: Double?, val fat: Double?,
    val fiber: Double?, val ingredients: String, val tags: String, val available: Boolean,
    val menuSource: MenuSource? = null
) {
    // Adapted from Food-Volume-Estimation's MIT scale_nutrients. Preserve missing values.
    fun kcalAt(grams: Int): Double? = standardGrams?.let { reference -> kcal?.times(grams.toDouble() / reference) }
}
data class VisionDish(
    val id: Long, val name: String, val grams: Int?, val photo: String, val references: List<PhotoRef>
)

data class Shop(
    val id: Long, val name: String, val mode: Mode, val source: Source, val address: String,
    val walkMinutes: Int?, val deliveryMinutes: Int?, val deliveryCents: Int?, val minimumCents: Int?,
    val budgetMinCents: Int?, val budgetMaxCents: Int?, val tags: String, val exclusions: String,
    val open: Boolean, val platform: String?, val rating: Double?, val monthlySales: Int?, val updatedAt: Long,
    val dishes: List<Dish>
) {
    fun cost(dish: Dish) = dish.priceCents + if (mode == Mode.DELIVERY) (deliveryCents ?: 0) else 0
}

data class Meal(
    val id: Long, val userId: Long, val requestId: String, val eatenAt: Long, val mealType: MealType,
    val mode: Mode, val storeId: Long, val storeName: String, val storeSource: Source, val dishId: Long,
    val dishName: String, val foodCents: Int, val deliveryCents: Int, val totalCents: Int, val grams: Int,
    val kcal: Double, val protein: Double?, val carbs: Double?, val fat: Double?, val fiber: Double?,
    val estimateMethod: String, val photoPath: String
)

data class IntakeRange(
    val mealCount: Int = 0, val spendCents: Int = 0, val kcal: Double = 0.0, val protein: Double = 0.0,
    val fiber: Double = 0.0, val unknownProtein: Int = 0, val unknownFiber: Int = 0, val unknownKcal: Int = 0
)

data class Statistics(
    val days: Int, val date: String, val weekStart: String, val todayRemainingBudgetCents: Int,
    val budgetSet: Boolean, val today: IntakeRange, val week: IntakeRange, val period: IntakeRange, val targets: Targets?
)

data class Discovery(val shop: Shop, val dish: Dish, val visited: Boolean, val reason: String)

object Recommendation {
    fun recommend(shops: List<Shop>, mode: Mode, settings: Settings, history: List<Meal>, stats: Statistics?): List<Discovery> =
        options(shops,mode,settings,history,stats).distinctBy { it.shop.id }.take(3)

    fun options(shops: List<Shop>, mode: Mode, settings: Settings, history: List<Meal>, stats: Statistics?,
                mealKcal:Int?=null,local:List<DeviceMeal> = emptyList(), remembered:List<MemoryContent> = emptyList()):List<Discovery> {
        val likes=remembered.filter { it.kind==MemoryKind.LIKE }.map { it.detail }
        val allergies=remembered.filter { it.kind==MemoryKind.ALLERGY }.map { it.detail }
        fun likesDish(dish:Dish)=likes.any { term -> listOf(dish.name,dish.ingredients,dish.tags).any { it.contains(term,true) } }
        val visits=history.sortedByDescending { it.id }.map { it.eatenAt to it.storeId } +
            local.mapNotNull { row -> row.menuStoreId?.let { row.eatenAt to it } }
        val recent=visits.sortedByDescending { it.first }.take(3).groupingBy { it.second }.eachCount()
        // An even split is a planning default. Unrecorded meals never inflate a later meal.
        val goal=mealKcal?.toDouble() ?: stats?.targets?.dailyKcal?.takeIf { it>0 }?.div(3.0)
        val ranked=shops.asSequence().filter { it.open && it.mode==mode }.filter { shop ->
            if(mode==Mode.DINE_IN) (shop.walkMinutes ?: Int.MAX_VALUE)<=settings.walkMinutes
            else (shop.deliveryMinutes ?: Int.MAX_VALUE)<=settings.deliveryMinutes &&
                (shop.deliveryCents ?: Int.MAX_VALUE)<=settings.maxDeliveryCents
        }.flatMap { shop ->
            shop.dishes.asSequence().filter { eligible(shop,it,settings) && (allergies.isEmpty() || it.ingredients.isNotBlank()) }.map { dish ->
                val reason=when {
                    likesDish(dish) -> "符合你记下的喜好"
                    settings.preference.isNotBlank() -> "符合口味条件"
                    goal!=null && dish.kcal!=null -> "按本餐参考排序"
                    else -> "符合预算与时间"
                }
                Discovery(shop,dish,shop.id in recent,reason)
            }
        }.sortedWith(compareByDescending<Discovery> { likesDish(it.dish) }.thenBy { recent[it.shop.id] ?: 0 }
            .thenBy { if(goal==null)it.shop.cost(it.dish).toDouble()
                else it.dish.kcal?.let { kcal->abs(kcal-goal) } ?: Double.POSITIVE_INFINITY }
            .thenBy { it.shop.id }.thenBy { it.dish.id }).toList()
        val firstPerShop=ranked.distinctBy{it.shop.id}
        val firstIds=firstPerShop.mapTo(hashSetOf()){it.dish.id}
        return firstPerShop+ranked.filter { it.dish.id !in firstIds }
    }

    private fun eligible(shop: Shop, dish: Dish, settings: Settings): Boolean {
        if (!dish.available || settings.budgetCents != 0 && shop.cost(dish) > settings.budgetCents) return false
        if (shop.mode == Mode.DELIVERY && dish.priceCents < (shop.minimumCents ?: Int.MAX_VALUE)) return false
        val information = listOf(dish.name, dish.ingredients, dish.tags, shop.tags, shop.exclusions).joinToString(" ")
        if (settings.avoid.any { term -> information.contains(term, ignoreCase = true) }) return false
        return when (settings.preference) {
            "" -> true
            "饭" -> dish.kind == FoodGroup.RICE || dish.kind == FoodGroup.SET && information.contains("饭")
            "面" -> dish.kind == FoodGroup.NOODLES
            else -> information.contains(settings.preference, ignoreCase = true)
        }
    }
}

fun Long.localDate(): LocalDate = Instant.ofEpochMilli(this).atZone(CampusZone).toLocalDate()
fun newId(): String = UUID.randomUUID().toString()
fun Double.display(): String = if (abs(this - roundToInt()) < 0.05) roundToInt().toString()
    else String.format(Locale.ROOT, "%.1f", this)
fun price(cents: Int): String = (if (cents < 0) "−¥" else "¥") + if (abs(cents) % 100 == 0) (abs(cents) / 100).toString()
    else String.format(Locale.ROOT, "%.2f", abs(cents) / 100.0)
fun yuan(value: String): Int? = value.trim().toBigDecimalOrNull()?.let {
    runCatching { it.movePointRight(2).intValueExact().takeIf { cents -> cents in 0..99900 } }.getOrNull()
}
fun costText(cents: Int): String = if (cents % 100 == 0) (cents / 100).toString() else String.format(Locale.ROOT,"%.2f",cents/100.0)
