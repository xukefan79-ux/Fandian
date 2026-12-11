package com.fandian.mobile

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

class MenuDecisionFlowTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    private fun tap(tag: String) = ui.onNodeWithTag(tag).performScrollTo().performClick()
    private fun fill(tag: String, value: String) =
        ui.onNodeWithTag(tag).performScrollTo().performTextReplacement(value)

    @Test fun switchMealAndCompareTwoOffers() {
        val guest=InstrumentationRegistry.getArguments().getString("exerciseGuest")=="yes"
        assumeTrue(BuildConfig.APPLICATION_ID.endsWith(".lab") &&
            BuildConfig.MEALS_URL == "http://127.0.0.1:18092/" &&
            (guest || InstrumentationRegistry.getArguments().getString("exerciseSync") == "yes"))
        val model = ui.runOnIdle { ViewModelProvider(ui.activity)[MealViewModel::class.java] }
        val shopName = if(guest) "游客验收档口" else "演示 · 面食档口"
        ui.waitUntil(20000) { model.view.value.snapshot.shops.any { it.name == shopName } }
        val before = model.view.value
        val shop = before.snapshot.shops.single { it.name == shopName }
        val dish = shop.dishes.single { if(guest) it.menuSource?.spec=="300克" else it.name == "番茄鸡蛋面" }
        if(!guest) {
            val primary = SemanticsMatcher("主推卡片") { node ->
                SemanticsProperties.TestTag in node.config && node.config[SemanticsProperties.TestTag].startsWith("recommended-")
            }
            fun primaryTag() = ui.onNode(primary).fetchSemanticsNode().config[SemanticsProperties.TestTag]
            val first = primaryTag()
            tap("another-meal")
            assertNotEquals(first, primaryTag())
            tap("temp-budget")
            val budgetShop = model.view.value.snapshot.shops.single { "recommended-"+it.id == primaryTag() }
            assertTrue(budgetShop.dishes.any { budgetShop.cost(it) <= 1500 })
            tap("temp-budget")
        } else assertNull(before.session)
        ui.onNodeWithTag("nav-MENU").performClick()
        tap("shop-"+shop.id)
        tap("compare-"+dish.id)
        fun enterOffer(platform: String, pickup: Boolean) {
            tap("add-offer")
            fill("quote-platform",platform)
            if (pickup) ui.onNodeWithText("自取").performScrollTo().performClick()
            fill("quote-price","12")
            fill("包装费（元）","1")
            if (!pickup) fill("配送费（元）","2")
            fill("起订金额（元）","10")
            fill("确认可用优惠（元）","2")
            fill("送达或取餐分钟数（选填）", if (pickup) "10" else "30")
            fill("quote-valid","30")
            tap("save-offer")
        }
        enterOffer("演示配送",false)
        ui.onNodeWithTag("run-compare").assertIsNotEnabled()
        enterOffer("演示自取",true)
        tap("run-compare")
        ui.waitUntil(12000) { ui.onAllNodesWithText("比价结果").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("演示配送 · ¥13").assertExists()
        ui.onNodeWithText("演示自取 · ¥11").assertExists()
        ui.onNodeWithText("最低价 · 最快 · 可自取 · 约 10 分钟").performScrollTo().assertIsDisplayed()
        val after = model.view.value
        assertEquals(before.snapshot.history.size, after.snapshot.history.size)
        assertEquals(before.diaryMeals().size, after.diaryMeals().size)
    }
}
