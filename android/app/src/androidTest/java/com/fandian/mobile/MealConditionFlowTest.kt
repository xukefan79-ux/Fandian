package com.fandian.mobile

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

class MealConditionFlowTest {
    @get:Rule val ui=createAndroidComposeRule<MainActivity>()
    private fun tap(tag:String)=ui.onNodeWithTag(tag).performScrollTo().performClick()

    @Test fun editApplyAppendAndWithdrawAtHome() {
        assumeTrue(BuildConfig.APPLICATION_ID.endsWith(".lab") && InstrumentationRegistry.getArguments().getString("exerciseSync")=="yes")
        val model=ui.runOnIdle { ViewModelProvider(ui.activity)[MealViewModel::class.java] }
        ui.waitUntil(20000){model.view.value.snapshot.shops.any {it.name=="演示 · 面食档口"}}
        val initial=model.view.value
        val shop=initial.snapshot.shops.single { it.name=="演示 · 面食档口" }
        val dish=shop.dishes.single { it.name=="番茄鸡蛋面" }
        fun apply(text:String) {
            tap("condition-open")
            ui.onNodeWithTag("condition-text").performTextReplacement(text)
            ui.onNodeWithTag("condition-apply").performClick()
        }
        apply("想吃番茄鸡蛋面，预算二十元")
        ui.onNodeWithTag("recommended-"+shop.id).assertTextContains(dish.name,substring=true)
        tap("condition-open")
        ui.onNodeWithTag("condition-text").performTextReplacement("我过敏")
        ui.onNodeWithTag("condition-apply").assertIsNotEnabled()
        ui.onNodeWithText("取消").performClick()
        apply("预算一元")
        ui.onNodeWithText("暂时没有符合条件的菜").assertExists()
        ui.activityRule.scenario.recreate()
        tap("condition-BUDGET-100")
        ui.onNodeWithTag("recommended-"+shop.id).assertTextContains(dish.name,substring=true)
        val inst=InstrumentationRegistry.getInstrumentation()
        if(InstrumentationRegistry.getArguments().getString("captureConditions")=="yes") {
            ui.onNodeWithTag("condition-open").performScrollTo()
            val bitmap=ui.onRoot().captureToImage().asAndroidBitmap()
            inst.targetContext.cacheDir.resolve("qa-conditions.png").outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG,100,it)) }
        }
        tap("condition-FOOD-番茄鸡蛋面")
        ui.onNodeWithTag("condition-FOOD-番茄鸡蛋面").assertDoesNotExist()
        assertEquals(initial.snapshot.settings,model.view.value.snapshot.settings)
        assertEquals(initial.diaryMeals().size,model.view.value.diaryMeals().size)
    }
}
