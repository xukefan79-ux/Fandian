package com.fandian.mobile

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Opt-in, read-only smoke test. Does not save settings, submit a meal or switch accounts. */
@RunWith(AndroidJUnit4::class)
class NavigationFlowTest {
    @get:Rule val ui=createAndroidComposeRule<MainActivity>()
    private fun tag(id:String)=ui.onNodeWithTag(id)
    private fun tap(id:String) { tag(id).performClick() }
    private fun scrollTap(id:String) { tag(id).performScrollTo().performClick() }
    private fun text(s:String)=ui.onNodeWithText(s)
    private fun waitFor(m:SemanticsMatcher) {
        ui.waitUntil(15_000){ui.onAllNodes(m).fetchSemanticsNodes().isNotEmpty()}
    }
    private fun close() {ui.onNodeWithContentDescription("返回").performClick()}
    private fun hideKeyboard() {
        ui.runOnIdle {
            val window=ui.activity.window
            androidx.core.view.WindowCompat.getInsetsController(window,window.decorView)
                .hide(androidx.core.view.WindowInsetsCompat.Type.ime())
            window.decorView.clearFocus()
        }
        ui.waitForIdle()
    }

    @Test fun navigateAndReturnWithoutWriting() {
        val args=InstrumentationRegistry.getArguments()
        assumeTrue(args.getString("exerciseNav")=="true")
        val model=ui.runOnIdle { ViewModelProvider(ui.activity)[MealViewModel::class.java] }
        ui.waitUntil(15_000){model.view.value.snapshot.week!=null}
        val original=model.view.value
        check(original.session!=null && original.session?.studentNo==args.getString("courseStudent"))
        tag("nav-TODAY").assertIsSelected()
        scrollTap("today-summary")
        waitFor(hasText("今日明细"))
        scrollTap("summary-diary")
        waitFor(hasTestTag("days30"))
        tag("nav-DIARY").assertIsSelected()
        tap("days30")
        tag("days30").assertIsSelected()
        tap("source-1")
        tag("source-1").assertIsSelected()
        tap("source-2")
        tag("source-2").assertIsSelected()
        tap("source-0")
        tap("days7")
        tap("diary-add")
        waitFor(hasTestTag("sheet-manual"))
        scrollTap("sheet-manual")
        waitFor(hasTestTag("quick-name"))
        text("米饭").performScrollTo().performClick()
        text("200克").performScrollTo().performClick()
        waitFor(hasText("约 260 千卡"))
        tag("quick-save").assertIsEnabled().assertIsDisplayed()
        close()
        text("继续填写").performClick()
        tag("quick-amount").assertTextContains("200")
        close()
        text("放弃记录").performClick()
        tag("nav-DIARY").assertIsSelected()
        tap("nav-PHOTO")
        waitFor(hasTestTag("sheet-camera"))
        scrollTap("sheet-camera")
        waitFor(hasTestTag("camera"))
        tag("quick-name").assertDoesNotExist()
        close()
        tag("nav-DIARY").assertIsSelected()
        tap("nav-PHOTO")
        waitFor(hasTestTag("sheet-shop"))
        scrollTap("sheet-shop")
        waitFor(hasTestTag("store-search"))
        tag("nav-MENU").assertIsSelected()
        tag("store-search").performTextReplacement("测试不存在的菜-xk29")
        waitFor(hasText("没有找到",substring=true))
        hideKeyboard()
        ui.onNodeWithContentDescription("清空搜索").performClick()
        tag("store-search").assertTextContains("")
        val fixture=original.snapshot.shops.firstOrNull{ it.mode==(original.mode?:Mode.DINE_IN) && it.dishes.isNotEmpty() }
        if(fixture!=null){
            tag("store-search").performTextReplacement(fixture.dishes.first().name)
            hideKeyboard()
            scrollTap("shop-${fixture.id}")
            waitFor(hasText("常点的菜"))
            close()
            tag("store-search").assertTextContains(fixture.dishes.first().name)
            ui.onNodeWithContentDescription("清空搜索").performClick()
        }
        tap("nav-ME")
        scrollTap("nutrition-settings")
        tag("身高（cm）").assertExists()
        tag("外卖配送费上限（元）").assertDoesNotExist()
        close()
        scrollTap("food-settings")
        tag("外卖配送费上限（元）").assertExists()
        tag("身高（cm）").assertDoesNotExist()
        close()
        scrollTap("data-location")
        text("照片复核").assertExists()
        text("知道了").performClick()
        tap("nav-TODAY")
        tag("nav-TODAY").assertIsSelected()
        val after=model.view.value
        assertEquals(original.deviceMeals.map{it.id},after.deviceMeals.map{it.id})
        assertEquals(original.snapshot.history.map{it.id},after.snapshot.history.map{it.id})
        assertEquals(original.mode,after.mode)
        assertEquals(original.snapshot.settings,after.snapshot.settings)
    }
}
