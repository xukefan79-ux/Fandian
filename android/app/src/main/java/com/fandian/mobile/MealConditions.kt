package com.fandian.mobile

import java.text.Normalizer

internal enum class ConditionType { BUDGET, WALK, DELIVERY, FOOD, AVOID }

internal data class MealCondition(val type: ConditionType, val value: String) : java.io.Serializable {
    val label: String get() = when (type) {
        ConditionType.BUDGET -> costText(value.toInt()) + " 元内"
        ConditionType.WALK -> "步行 ${value} 分钟内"
        ConditionType.DELIVERY -> "${value} 分钟内送达"
        ConditionType.FOOD -> "想吃$value"
        ConditionType.AVOID -> "避开$value"
    }
}

internal data class ConditionReading(val items: List<MealCondition>, val unrecognized: List<String>)

internal object MealConditions {
    private const val number = "([0-9]+(?:\\.[0-9]+)?|[零一二两三四五六七八九十百]+)"
    private val money = Regex("(?:这顿)?(?:预算)?(?:最多|不超过|不超)?$number(?:块钱|块|元)(?:人民币)?(?:以内|以下|内)?")
    private val minutes = Regex("(步行|走路|走|配送|外卖)?(?:最多|不超过)?$number(?:分钟|分)(?:以内|之内|内)?(送到|送达|到店|到)?")
    private val numberWords = "零一二三四五六七八九"
    private fun numeric(input: String): String? {
        if (input.first().isDigit()) return input
        val text = input.replace('两','二')
        val grammar = Regex("(?:(?:[一二三四五六七八九]百)(?:零[一二三四五六七八九]|(?:[一二三四五六七八九]十)[一二三四五六七八九]?)?|[一二三四五六七八九]?十[一二三四五六七八九]?|[零一二三四五六七八九])")
        if (!grammar.matches(text)) return null
        var total = 0
        var digit = 0
        text.forEach {
            when (it) {
                '十','百' -> { total += (if (digit == 0) 1 else digit) * (if (it == '百') 100 else 10); digit = 0 }
                else -> digit = numberWords.indexOf(it)
            }
        }
        return (total + digit).toString()
    }
    private val food = Regex("(?:我)?(?:今天|这顿)?(不想吃|不吃|不要|避开|想吃|想来|想喝|来一份)([\\p{IsHan}A-Za-z]{1,16})")
    private val compound = Regex("但是|而且|还有|或者|不要|不吃|想吃|过敏|分钟|以内|预算|没有|超过|至少|以上")
    private val split = Regex("[，,。!！；;、\\n]+|(?<![0-9])\\.|\\.(?![0-9])|然后|并且|还要|(?<=[内元块钟])(?=步行|走路|想吃|我想|不吃|不要|预算)|(?<=[\\p{IsHan}])(?=预算|步行)")
    fun read(raw: String, mode: Mode): ConditionReading {
        val items = mutableListOf<MealCondition>()
        val unknown = mutableListOf<String>()
        val input = Normalizer.normalize(raw,Normalizer.Form.NFKC).trim().replace(Regex("[ \\t]+"), "")
        for (clause in input.split(split).filter(String::isNotBlank)) {
            val cost = money.matchEntire(clause)
            val duration = minutes.matchEntire(clause)
            val meal = food.matchEntire(clause)
            val item = when {
                cost != null -> numeric(cost.groupValues[1])?.let(::yuan)?.takeIf { it > 0 }
                    ?.let { MealCondition(ConditionType.BUDGET,it.toString()) }
                duration != null -> {
                    val lead = duration.groupValues[1]
                    val end = duration.groupValues[3]
                    val delivery = lead in setOf("配送","外卖") || end in setOf("送达","送到")
                    val walk = lead in setOf("步行","走路","走") || end == "到店"
                    val compatible = !(delivery && walk) && !(delivery && mode==Mode.DINE_IN) && !(walk && mode==Mode.DELIVERY)
                    numeric(duration.groupValues[2])?.toIntOrNull()?.takeIf { compatible && it in 1..180 }
                        ?.let { MealCondition(if(mode==Mode.DINE_IN) ConditionType.WALK else ConditionType.DELIVERY,it.toString()) }
                }
                meal != null && !compound.containsMatchIn(meal.groupValues[2]) -> {
                    val avoid = meal.groupValues[1] in setOf("不想吃","不吃","不要","避开")
                    val keyword = when (val word = meal.groupValues[2]) { "面条","面食" -> "面"; else -> word }
                    MealCondition(if(avoid) ConditionType.AVOID else ConditionType.FOOD,keyword)
                }
                else -> null
            }
            if (item == null) unknown += clause else items += item
        }
        return ConditionReading(merge(emptyList(),items),unknown)
    }
    fun merge(current: List<MealCondition>, added: List<MealCondition>): ArrayList<MealCondition> {
        val result = ArrayList(current)
        for (item in added) {
            result.removeAll { it==item || it.type==item.type && item.type!=ConditionType.AVOID }
            result += item
        }
        return result
    }
    fun apply(base: Settings, items: List<MealCondition>): Settings {
        var result = base
        for (item in items) {
            result = when(item.type) {
                ConditionType.BUDGET -> result.copy(budgetCents=item.value.toInt())
                ConditionType.WALK -> result.copy(walkMinutes=item.value.toInt())
                ConditionType.DELIVERY -> result.copy(deliveryMinutes=item.value.toInt())
                ConditionType.FOOD -> result.copy(preference=item.value)
                ConditionType.AVOID -> result.copy(avoid=(result.avoid+item.value).distinct())
            }
        }
        return result
    }
}
