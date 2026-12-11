package com.fandian.mobile

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.graphics.*
import androidx.core.content.FileProvider
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import java.io.File

class MenuImportFlowTest {
    @get:Rule val ui=createAndroidComposeRule<MainActivity>()
    private fun tap(tag:String)=ui.onNodeWithTag(tag).performScrollTo().performClick()
    @Test fun textFileAndPasteRequireConfirmation() {
        assumeTrue(BuildConfig.APPLICATION_ID.endsWith(".lab") && BuildConfig.MEALS_URL=="http://127.0.0.1:18092/" &&
            InstrumentationRegistry.getArguments().getString("exerciseMenu")=="yes")
        val inst=InstrumentationRegistry.getInstrumentation()
        val model=ui.runOnIdle { ViewModelProvider(ui.activity)[MealViewModel::class.java] }
        ui.waitUntil(20000){model.view.value.snapshot.shops.any { it.name=="演示 · 菜单截图测试" }}
        val target=model.view.value.snapshot.shops.single { it.name=="演示 · 菜单截图测试" }
        val dir=File(inst.targetContext.cacheDir,"captures")
        check(dir.isDirectory || dir.mkdirs())
        val file=File(dir,"fictional-menu.csv").apply { writeText("菜名,规格,单价\n原味酸奶,200ml,4.00\n合计 4.00元") }
        val uri=FileProvider.getUriForFile(inst.targetContext,inst.targetContext.packageName+".photos",file)
        val monitor=object:Instrumentation.ActivityMonitor(){
            override fun onStartActivity(intent:Intent):Instrumentation.ActivityResult? {
                if(intent.action!=Intent.ACTION_OPEN_DOCUMENT)return null
                return Instrumentation.ActivityResult(Activity.RESULT_OK,Intent().setData(uri))
            }
        }
        ui.onNodeWithTag("nav-MENU").performClick()
        tap("shop-"+target.id);tap("import-menu")
        inst.addMonitor(monitor)
        try { ui.onNodeWithText("从文本文件读取").performScrollTo().performClick() } finally { inst.removeMonitor(monitor) }
        ui.waitUntil(10000){ui.onAllNodesWithTag("menu-row-0").fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithTag("menu-row-0").assertTextContains("原味酸奶 · 200毫升",substring=true)
        ui.onNodeWithTag("menu-row-1").assertDoesNotExist()
        ui.onNodeWithTag("menu-confirm").assertIsNotEnabled()
        fun discard(){
            ui.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            ui.onNodeWithText("离开草稿").performClick()
        }
        discard()
        tap("import-menu")
        ui.onNodeWithTag("menu-paste").performTextReplacement("紫菜汤 2元")
        tap("menu-preview")
        ui.onNodeWithTag("menu-row-0").assertTextContains("紫菜汤",substring=true)
        tap("menu-today")
        ui.onNodeWithTag("menu-confirm").assertIsEnabled()
        discard()
        assertEquals(target,model.view.value.snapshot.shops.single { it.id==target.id })
    }
    @Test fun selectedScreenshotToStoreAndRecommendation() {
        assumeTrue(BuildConfig.APPLICATION_ID.endsWith(".lab") && BuildConfig.MEALS_URL=="http://127.0.0.1:18092/" &&
            InstrumentationRegistry.getArguments().getString("exerciseMenu")=="yes")
        val inst=InstrumentationRegistry.getInstrumentation()
        val model=ui.runOnIdle { ViewModelProvider(ui.activity)[MealViewModel::class.java] }
        ui.waitUntil(20000){model.view.value.snapshot.shops.any { it.name=="演示 · 菜单截图测试" }}
        val target=model.view.value.snapshot.shops.single { it.name=="演示 · 菜单截图测试" }
        val before=model.view.value
        val dir=File(inst.targetContext.cacheDir,"captures")
        check(dir.isDirectory || dir.mkdirs())
        val file=File(dir,"public-menu-fixture.png")
        val bitmap=Bitmap.createBitmap(1250,500,Bitmap.Config.ARGB_8888)
        val canvas=Canvas(bitmap)
        val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply { color=Color.BLACK;textSize=54f;typeface=Typeface.DEFAULT }
        canvas.drawColor(Color.WHITE)
        canvas.drawText("番茄米饭  300克   12.50元",60f,110f,paint)
        canvas.drawText("牛肉面  大份   16.00元",60f,250f,paint)
        canvas.drawText("合计   28.50元",60f,390f,paint)
        file.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG,100,it)) }
        val uri=FileProvider.getUriForFile(inst.targetContext,inst.targetContext.packageName+".photos",file)
        val monitor=object:Instrumentation.ActivityMonitor(){
            override fun onStartActivity(intent:Intent):Instrumentation.ActivityResult? {
                if(intent.action!=Intent.ACTION_GET_CONTENT)return null
                return Instrumentation.ActivityResult(Activity.RESULT_OK,Intent().setData(uri))
            }
        }
        ui.onNodeWithTag("nav-MENU").performClick()
        tap("add-shop");tap("campus-venues")
        ui.onNodeWithText("留香食府").performClick()
        ui.onNodeWithTag("地址或定位文字").assertTextContains("留香食府",substring=true)
        ui.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        tap("shop-"+target.id);tap("import-menu")
        inst.addMonitor(monitor)
        try { tap("menu-picture") } finally { inst.removeMonitor(monitor) }
        ui.waitUntil(30000){ui.onAllNodesWithTag("menu-row-0").fetchSemanticsNodes().isNotEmpty()}
        assertEquals(before.snapshot.shops.single { it.id==target.id },model.view.value.snapshot.shops.single { it.id==target.id })
        ui.onNodeWithTag("menu-row-1").assertExists()
        ui.onNodeWithTag("menu-row-2").assertDoesNotExist()
        ui.onNodeWithTag("menu-row-0").assertTextContains("12.50",substring=true)
        if(InstrumentationRegistry.getArguments().getString("captureMenu")=="yes") {
            ui.onNodeWithTag("menu-row-0").performScrollTo()
            val screenshot=ui.onRoot().captureToImage().asAndroidBitmap()
            inst.targetContext.cacheDir.resolve("qa-menu.png").outputStream().use {
                check(screenshot.compress(Bitmap.CompressFormat.PNG,100,it))
            }
        }
        tap("menu-row-0")
        ui.onNodeWithTag("menu-price").performScrollTo().performTextReplacement("11.50")
        ui.onNodeWithTag("menu-name").performTextReplacement("番茄米饭")
        ui.onNodeWithTag("menu-spec").performTextReplacement("300克")
        ui.onNodeWithTag("menu-apply").performClick()
        tap("menu-today")
        ui.activityRule.scenario.recreate()
        ui.onNodeWithTag("menu-row-0").assertTextContains("11.50",substring=true)
        tap("menu-confirm")
        ui.waitUntil(12000){ui.onAllNodesWithText("常点的菜").fetchSemanticsNodes().isNotEmpty()}
        val state=model.view.value
        val shop=state.snapshot.shops.single { it.id==target.id }
        val meal=shop.dishes.single {it.name=="番茄米饭" && it.menuSource?.spec=="300克"}
        assertEquals(1150,meal.priceCents)
        assertEquals("SCREENSHOT",meal.menuSource!!.origin)
        assertTrue(shop.dishes.none { it.name.contains("合计") })
        assertEquals(before.diaryMeals().size,state.diaryMeals().size)
        assertEquals(before.snapshot.history.size,state.snapshot.history.size)
        ui.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        ui.onNodeWithTag("nav-TODAY").performClick()
        repeat(state.snapshot.shops.sumOf { it.dishes.size }+1) {
            if(ui.onAllNodesWithTag("recommended-"+target.id).fetchSemanticsNodes().isNotEmpty()) {
                ui.onNodeWithTag("recommended-"+target.id).assertTextContains("番茄米饭",substring=true)
                ui.onNodeWithTag("recommended-"+target.id).assertTextContains("菜单截图",substring=true)
                return
            }
            tap("another-meal")
        }
        fail("Imported menu did not appear on Home")
    }
}
