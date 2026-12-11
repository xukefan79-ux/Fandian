package com.fandian.mobile

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

class ServingUnitFlowTest {
    @get:Rule val ui=createAndroidComposeRule<MainActivity>()
    @Test fun singlePhotoPortion(){
        assumeTrue(BuildConfig.APPLICATION_ID.endsWith(".lab") && InstrumentationRegistry.getArguments().getString("unitFlow")=="yes")
        val inst=InstrumentationRegistry.getInstrumentation()
        val m=ui.runOnIdle {ViewModelProvider(ui.activity)[MealViewModel::class.java]}
        ui.waitUntil(15000){m.view.value.session!=null && !m.view.value.restoring}
        val before=m.view.value.deviceMeals.map { it.id }.toSet()
        val monitor=object:android.app.Instrumentation.ActivityMonitor(){
            @Suppress("DEPRECATION")
            override fun onStartActivity(intent:android.content.Intent):android.app.Instrumentation.ActivityResult? {
                if(intent.action!=android.provider.MediaStore.ACTION_IMAGE_CAPTURE)return null
                val uri=checkNotNull(intent.getParcelableExtra<android.net.Uri>(android.provider.MediaStore.EXTRA_OUTPUT))
                check(uri.authority==inst.targetContext.packageName+".photos")
                inst.context.assets.open("weighed/rice-213g.jpg").use { src->
                    checkNotNull(inst.targetContext.contentResolver.openOutputStream(uri)).use { src.copyTo(it) }
                }
                return android.app.Instrumentation.ActivityResult(android.app.Activity.RESULT_OK,android.content.Intent())
            }
        }
        ui.onNodeWithTag("quick-camera").performScrollTo().performClick()
        inst.addMonitor(monitor)
        try {ui.onNodeWithTag("camera").performScrollTo().performClick()} finally {inst.removeMonitor(monitor)}
        ui.waitUntil(30000){ui.onAllNodesWithTag("scan-tray").fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithTag("quick-name").performScrollTo().performTextReplacement("米饭")
        ui.runOnIdle {ui.activity.getSystemService(android.view.inputmethod.InputMethodManager::class.java)
            .hideSoftInputFromWindow(ui.activity.window.decorView.windowToken,0)}
        ui.waitForIdle()
        ui.onNodeWithTag("unit-open").performScrollTo().performClick()
        ui.waitUntil(5000){ui.onAllNodesWithTag("unit-each").fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithTag("unit-each").performTextReplacement("106.5")
        ui.onNodeWithTag("unit-count").performTextReplacement("2")
        ui.onNodeWithTag("unit-apply").performClick()
        ui.waitUntil(5000){ui.onAllNodesWithTag("unit-apply").fetchSemanticsNodes().isEmpty()}
        ui.onNodeWithTag("quick-amount").assertTextContains("213")
        assertEquals(before,m.view.value.deviceMeals.map { it.id }.toSet())
        ui.runOnIdle {ui.activity.getSystemService(android.view.inputmethod.InputMethodManager::class.java)
            .hideSoftInputFromWindow(ui.activity.window.decorView.windowToken,0)}
        ui.onNodeWithTag("quick-save").assertIsEnabled().assertIsDisplayed().performClick()
        try {ui.waitUntil(15000){m.view.value.deviceMeals.any {it.id !in before}}} catch(e:Throwable) {
            val messages=ui.onAllNodes(hasTestTag("quick-save") or hasText("请",substring=true)).fetchSemanticsNodes().map {
                it.config.getOrElseNullable(androidx.compose.ui.semantics.SemanticsProperties.Text){null}
            }
            throw AssertionError("Current test form messages: $messages; "+m.view.value.message,e)
        }
        val saved=m.view.value.deviceMeals.single {it.id !in before}
        assertTrue(saved.photo)
        assertEquals("米饭",saved.name)
        assertEquals(213,saved.amount)
        assertTrue(saved.supplements.contains("106.5 克/份 × 2 份"))
        assertNull(saved.weighedPlate)
    }

    @Test fun measuredDrinkFromUnits() {
        assumeTrue(BuildConfig.APPLICATION_ID.endsWith(".lab") && InstrumentationRegistry.getArguments().getString("unitFlow")=="yes")
        val m=ui.runOnIdle { ViewModelProvider(ui.activity)[MealViewModel::class.java] }
        ui.waitUntil(15000){m.view.value.session!=null && !m.view.value.restoring}
        ui.onNodeWithTag("quick-manual").performScrollTo().performClick()
        ui.onNodeWithText("饮品").performClick()
        ui.onNodeWithText("拿铁").performClick()
        val before=m.view.value.deviceMeals.map { it.id }.toSet()
        ui.onNodeWithTag("unit-open").performScrollTo().performClick()
        ui.onNodeWithTag("unit-each").performTextReplacement("250")
        ui.onNodeWithTag("unit-count").performTextReplacement("22")
        ui.onNodeWithTag("unit-apply").assertIsNotEnabled()
        ui.onNodeWithTag("unit-count").performTextReplacement("1.5")
        ui.onNodeWithTag("unit-total").performScrollTo().assertIsDisplayed().assertTextEquals("合计 375 毫升")
        ui.onNodeWithTag("unit-apply").assertIsDisplayed().assertIsEnabled()
        if(InstrumentationRegistry.getArguments().getString("captureUnits")=="yes"){
            val inst=InstrumentationRegistry.getInstrumentation()
            val picture=inst.uiAutomation.takeScreenshot()
            inst.targetContext.cacheDir.resolve("qa-serving-units.png").outputStream().use {
                check(picture.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it))
            }
            picture.recycle()
        }
        ui.onNodeWithText("取消").performClick()
        ui.onNodeWithTag("quick-amount").assertTextContains("300")
        ui.onNodeWithTag("unit-open").performScrollTo().performClick()
        ui.onNodeWithTag("unit-each").performTextReplacement("250")
        ui.onNodeWithTag("unit-count").performTextReplacement("1.5")
        ui.onNodeWithTag("unit-apply").performClick()
        ui.onNodeWithTag("quick-amount").assertTextContains("375")
        assertEquals(before,m.view.value.deviceMeals.map { it.id }.toSet())
        ui.onNodeWithTag("quick-save").performClick()
        ui.waitUntil(15000){m.view.value.deviceMeals.any { it.id !in before }}
        val row=m.view.value.deviceMeals.single { it.id !in before }
        assertEquals(375,row.amount);assertTrue(row.drink)
        assertTrue(row.supplements.contains("250 毫升/份 × 1.5 份"))
        assertTrue(row.kcal!!>0)
        assertNull(row.weighedPlate)
    }
}
