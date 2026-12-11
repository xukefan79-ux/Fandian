package com.fandian.mobile

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LocalFoodFlowTest {
    @get:Rule val ui=createAndroidComposeRule<MainActivity>()
    private val inst get()=InstrumentationRegistry.getInstrumentation()
    private val args get()=InstrumentationRegistry.getArguments()
    private fun await(m:SemanticsMatcher) {
        ui.waitUntil(35_000) { ui.onAllNodes(m).fetchSemanticsNodes().isNotEmpty() }
    }
    private fun entry(tag:String)=ui.onNodeWithTag(tag).let { if(tag=="quick-save")it else it.performScrollTo() }
    private fun takeShot(asset:String) {
        val monitor=object:Instrumentation.ActivityMonitor(){
            @Suppress("DEPRECATION")
            override fun onStartActivity(intent:Intent):Instrumentation.ActivityResult? {
                if(intent.action!=MediaStore.ACTION_IMAGE_CAPTURE)return null
                val uri=checkNotNull(intent.getParcelableExtra<Uri>(MediaStore.EXTRA_OUTPUT))
                check(uri.authority==inst.targetContext.packageName+".photos")
                inst.context.assets.open(asset).use { input ->
                    checkNotNull(inst.targetContext.contentResolver.openOutputStream(uri)).use { input.copyTo(it) }
                }
                return Instrumentation.ActivityResult(Activity.RESULT_OK,Intent())
            }
        }
        inst.addMonitor(monitor)
        try {
            entry("camera").performClick()
            await(hasText("本机识别结果",substring=true) or hasText("这张图不太确定",substring=true)
                or hasText("本机识别暂不可用",substring=true))
            ui.onNodeWithText("本机识别暂不可用",substring=true).assertDoesNotExist()
        } finally { inst.removeMonitor(monitor) }
    }
    private fun pause(){
        if(args.getString("captureUi")=="true")Thread.sleep(2400)
    }
    // Explicitly enabled only on the test emulator with an offline fixture.
    @Test fun usbPreview() {
        assumeTrue(args.getString("localCheck")=="relay" && android.os.Build.MODEL.contains("Android SDK"))
        await(hasTestTag("quick-camera"))
        entry("quick-camera").performClick()
        takeShot("weighed/rice-213g.jpg")
        ui.onNodeWithText("补充信息，用 OpenAI 复核").performScrollTo().performClick()
        ui.onNodeWithText("取消").performClick()
        ui.onNodeWithText("补充信息，用 OpenAI 复核").performClick()
        ui.onNodeWithText("发送并估算").performClick()
        await(hasText("采用估算") or hasText("检查 USB",substring=true) or hasText("启动本机识别助手",substring=true))
        ui.onNodeWithText("采用估算").performClick()
        ui.onNodeWithTag("quick-name").assertTextContains("测试样本米饭")
        ui.onNodeWithTag("quick-amount").assertTextContains("200")
        entry("quick-amount").performTextReplacement("100")
        await(hasText("约 130 千卡"))
        entry("quick-save").assertIsEnabled()
    }

    @Test fun independentLocalDiary() {
        val mode=args.getString("localCheck")
        assumeTrue(mode=="preview" || mode=="save" || mode=="read")
        val model=ui.runOnIdle { ViewModelProvider(ui.activity)[MealViewModel::class.java] }
        val guest=args.getString("exerciseGuest")=="yes" && BuildConfig.APPLICATION_ID.endsWith(".lab")
        ui.waitUntil(15_000){ if(guest) model.view.value.guest && !model.view.value.restoring else model.view.value.snapshot.week!=null }
        val state=model.view.value
        if(guest) check(state.session==null) else check(state.session?.studentNo==args.getString("courseStudent") && state.session!=null)
        val before=state.deviceMeals.size
        val cloud=state.snapshot.history.map { it.id }
        if(mode=="read"){
            val row=state.deviceMeals.first()
            check(row.photo && row.name=="米饭" && row.amount==200)
            assertEquals(260.0,row.kcal!!,0.01)
            assertTrue(state.deviceMeals.any { it.name=="拿铁" && it.amount==300 && it.priceCents==850 && !it.photo })
            ui.onNodeWithText("日记").performClick()
            await(hasTestTag("local-${row.id}"))
            entry("local-${row.id}").performClick()
            await(hasContentDescription("本机记录照片"))
            pause()
            return
        }
        pause()
        entry("quick-manual").performClick()
        await(hasTestTag("quick-name"))
        ui.onNodeWithText("饮品").performClick()
        ui.onNodeWithText("拿铁").performClick()
        entry("quick-amount").assertTextContains("300")
        entry("quick-sugar").performTextReplacement("10")
        await(hasText("约 176.7 千卡"))
        entry("quick-price").performTextReplacement("8.50")
        entry("quick-save").assertIsEnabled()
        pause()
        if(mode=="save") {
            entry("quick-save").performClick()
            await(hasText("用餐日记"))
            ui.waitUntil(5_000){model.view.value.deviceMeals.size==before+1}
            val drink=model.view.value.deviceMeals.first()
            assertEquals("拿铁",drink.name)
            assertEquals(176.7,drink.kcal!!,0.05)
            assertEquals(850,drink.priceCents)
            assertFalse(drink.photo)
            assertEquals(cloud,model.view.value.snapshot.history.map { it.id })
            ui.onNodeWithTag("nav-TODAY").performClick()
        } else {
            ui.runOnIdle {
                val window=ui.activity.window
                androidx.core.view.WindowCompat.getInsetsController(window,window.decorView)
                    .hide(androidx.core.view.WindowInsetsCompat.Type.ime())
                window.decorView.clearFocus()
            }
            ui.waitForIdle()
            ui.onNodeWithContentDescription("返回").performClick()
            ui.onNodeWithText("放弃记录").performClick()
        }
        await(hasTestTag("quick-camera"))
        entry("quick-camera").performClick()
        takeShot("coffee.png")
        ui.onNodeWithTag("quick-name").assertTextContains("咖啡",substring=true)
        ui.onNodeWithText("饮品").assertIsSelected()
        pause()
        takeShot("weighed/rice-213g.jpg")
        await(hasText("米饭"))
        ui.onNodeWithTag("quick-name").assertTextContains("米饭")
        ui.onNodeWithTag("quick-amount").assertTextContains("150")
        pause()
        entry("quick-amount").performTextReplacement("200")
        await(hasText("约 260 千卡"))
        entry("quick-oil").performTextReplacement("10")
        await(hasText("约 348.4 千卡"))
        entry("quick-oil").performTextClearance()
        await(hasText("约 260 千卡"))
        entry("quick-save").assertIsEnabled()
        if(mode=="save") {
            entry("quick-save").performClick()
            await(hasText("用餐日记"))
            ui.waitUntil(5_000){model.view.value.deviceMeals.size==before+2}
            val saved=model.view.value
            val row=saved.deviceMeals.first()
            assertTrue(row.photo)
            assertEquals(260.0,row.kcal!!,0.01)
            assertEquals(cloud,saved.snapshot.history.map { it.id })
            assertEquals(state.combinedStats(7)!!.today.kcal+436.7,saved.combinedStats(7)!!.today.kcal,0.05)
            entry("local-${row.id}").performClick()
            await(hasContentDescription("本机记录照片"))
            pause()
        } else assertEquals(before,model.view.value.deviceMeals.size)
    }
}
