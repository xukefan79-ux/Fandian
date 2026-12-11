package com.fandian.mobile

import org.junit.Assert.*
import org.junit.Test

class MealConditionsTest {
    @Test fun conversationalAndSpokenNumbers() {
        val reading=MealConditions.read("想吃面条，预算十五元，步行五分钟，不要香菜",Mode.DINE_IN)
        assertTrue(reading.unrecognized.isEmpty())
        assertEquals(listOf("想吃面","15 元内","步行 5 分钟内","避开香菜"),reading.items.map { it.label })
        val spoken=MealConditions.read("我 想 吃 面 预 算 十 五 元",Mode.DINE_IN)
        assertEquals(reading.items.take(2),spoken.items)
        assertEquals("15 元内",MealConditions.read("预算不超过十五块钱",Mode.DINE_IN).items.single().label)
        assertEquals(1250,MealConditions.apply(Settings(),MealConditions.read("12.50元内",Mode.DINE_IN).items).budgetCents)
    }
    @Test fun appendAndRemovePreserveLongTermExclusions() {
        val profile=Settings(preference="饭",avoid=listOf("花生"))
        val first=MealConditions.read("想吃面，12元，不吃香菜",Mode.DINE_IN).items
        val next=MealConditions.merge(first,MealConditions.read("十五元，不吃葱",Mode.DINE_IN).items)
        val effective=MealConditions.apply(profile,next)
        assertEquals(1500,effective.budgetCents)
        assertEquals("面",effective.preference)
        assertEquals(listOf("花生","香菜","葱"),effective.avoid)
        assertEquals(profile.copy(preference="面",avoid=effective.avoid),MealConditions.apply(profile,next.filterNot { it.type==ConditionType.BUDGET }))
        assertEquals(Settings(preference="饭",avoid=listOf("花生")),profile)
    }
    @Test fun uncertainAndWrongModeNeedCorrection() {
        listOf("不少于十五元","15至20元","想吃面但是不要辣","步行3分钟送达","零元","过敏","预算一百二元","预算2.555元").forEach {
            assertTrue(it,MealConditions.read(it,Mode.DINE_IN).unrecognized.isNotEmpty())
        }
        assertTrue(MealConditions.read("步行五分钟",Mode.DELIVERY).unrecognized.isNotEmpty())
        assertEquals("25 分钟内送达",MealConditions.read("二十五分钟内送达",Mode.DELIVERY).items.single().label)
    }
}
