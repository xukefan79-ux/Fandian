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

class GuestFlowTest {
    @get:Rule val ui=createAndroidComposeRule<MainActivity>()
    private val inst get()=InstrumentationRegistry.getInstrumentation()
    private val marker="游客验收档口"
    private fun model()=ui.runOnIdle { ViewModelProvider(ui.activity)[MealViewModel::class.java] }
    private fun tap(tag:String)=ui.onNodeWithTag(tag).performScrollTo().performClick()
    private fun fill(tag:String,value:String)=ui.onNodeWithTag(tag).performScrollTo().performTextReplacement(value)
    private fun stage(value:String)=assumeTrue(BuildConfig.APPLICATION_ID.endsWith(".lab") &&
        InstrumentationRegistry.getArguments().getString("guestStage")==value)
    private fun capture(name:String) {
        val bitmap=ui.onRoot().captureToImage().asAndroidBitmap()
        inst.targetContext.cacheDir.resolve(name).outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG,100,it)) }
    }
    @Test fun firstOpenOffline() {
        stage("start")
        val model=model()
        assertNull(model.view.value.session)
        assertTrue(model.view.value.offline)
        if(model.view.value.guest) {
            ui.waitUntil(5000){!model.view.value.restoring}
            ui.onNodeWithTag("nav-ME").performClick()
            tap("leave-space");ui.onNodeWithText("去登录").performClick()
        }
        tap("enter-guest")
        ui.waitUntil(10000){model.view.value.guest}
        ui.onNodeWithTag("guest-idea").assertExists()
        capture("qa-guest-home.png")
        val before=ui.onNodeWithTag("guest-idea",useUnmergedTree=true).onChildren().fetchSemanticsNodes().map{it.config.toString()}
        tap("change-idea")
        val after=ui.onNodeWithTag("guest-idea",useUnmergedTree=true).onChildren().fetchSemanticsNodes().map{it.config.toString()}
        assertNotEquals(before,after)
        assertTrue(model.view.value.diaryMeals().isEmpty())
        ui.onNodeWithTag("nav-ME").performClick()
        tap("nutrition-settings")
        fill("年龄（19–100 岁）","20");fill("身高（cm）","165");fill("体重（kg）","60")
        ui.onNodeWithText("保存设置").performScrollTo().performClick()
        ui.waitUntil(10000){model.view.value.targets!=null}
        assertEquals(2253,model.view.value.targets!!.dailyKcal)
        ui.onNodeWithTag("nav-TODAY").performClick()
        tap("idea-add-shop")
        fill("new-shop-name",marker);fill("地址或定位文字","虚构测试地点");fill("new-shop-walk","4")
        fill("new-dish-name","游客测试米饭");fill("new-dish-price","12.50")
        tap("save-shop")
        ui.waitUntil(10000){model.view.value.snapshot.shops.any { it.name==marker }}
        assertEquals(1,model.view.value.snapshot.shops.size)
    }
    @Test fun importOfflineMenu() {
        stage("menu")
        val model=model()
        ui.waitUntil(10000){model.view.value.guest && !model.view.value.busy}
        val shop=model.view.value.snapshot.shops.single()
        ui.onNodeWithTag("nav-MENU").performClick()
        tap("shop-"+shop.id)
        tap("import-menu")
        fill("menu-paste","游客测试米饭,300克,11.50\n游客测试豆浆,200ml,4.00")
        tap("menu-preview");tap("menu-today");tap("menu-confirm")
        ui.waitUntil(10000){model.view.value.snapshot.shops.single().dishes.size==3}
        val updated=model.view.value.snapshot.shops.single()
        ui.waitUntil(5000){ ui.onAllNodesWithTag("import-menu").fetchSemanticsNodes().isNotEmpty() }
        assertEquals(1150,updated.dishes.single { it.menuSource?.spec=="300克" }.priceCents)
        ui.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        ui.onNodeWithTag("nav-TODAY").performClick()
        ui.onNodeWithTag("recommended-"+shop.id).assertTextContains(marker,substring=true)
        assertEquals(0,model.view.value.combinedStats(7)!!.today.mealCount)
        assertNull(model.view.value.session)
    }
    @Test fun recordFromGuestMenu() {
        stage("menuMeal")
        val model=model()
        ui.waitUntil(10000){model.view.value.guest}
        val shop=model.view.value.snapshot.shops.single()
        val dish=shop.dishes.single { it.menuSource?.spec=="300克" }
        ui.onNodeWithTag("nav-MENU").performClick()
        tap("shop-"+shop.id)
        tap("choose-dish-"+dish.id)
        val camera=object : android.app.Instrumentation.ActivityMonitor() {
            @Suppress("DEPRECATION")
            override fun onStartActivity(intent:android.content.Intent):android.app.Instrumentation.ActivityResult? {
                if(intent.action!=android.provider.MediaStore.ACTION_IMAGE_CAPTURE)return null
                val uri=checkNotNull(intent.getParcelableExtra<android.net.Uri>(android.provider.MediaStore.EXTRA_OUTPUT))
                check(uri.authority==inst.targetContext.packageName+".photos")
                inst.context.assets.open("weighed/rice-213g.jpg").use { source ->
                    checkNotNull(inst.targetContext.contentResolver.openOutputStream(uri)).use { source.copyTo(it) }
                }
                return android.app.Instrumentation.ActivityResult(android.app.Activity.RESULT_OK,android.content.Intent())
            }
        }
        inst.addMonitor(camera)
        try {
            tap("camera")
            ui.waitUntil(10000){ui.onAllNodesWithContentDescription("待记录的餐食照片").fetchSemanticsNodes().isNotEmpty()}
        } finally { inst.removeMonitor(camera) }
        fill("meal-grams","200")
        fill("meal-kcal","260")
        tap("save-meal")
        ui.waitUntil(10000){model.view.value.deviceMeals.any { it.menuStoreId==shop.id }}
        val saved=model.view.value.deviceMeals.first { it.menuStoreId==shop.id }
        assertTrue(saved.photo)
        assertEquals(1150,saved.priceCents)
        assertEquals(260.0,saved.kcal!!,0.01)
        tap("local-"+saved.id)
        ui.waitUntil(8000){ui.onAllNodesWithContentDescription("本机记录照片").fetchSemanticsNodes().isNotEmpty()}
    }
    @Test fun coldStartAndLeave() {
        stage("restart")
        val model=model()
        ui.waitUntil(10000){model.view.value.guest && !model.view.value.restoring}
        assertNull(model.view.value.session)
        assertEquals(marker,model.view.value.snapshot.shops.single().name)
        assertEquals(2253,model.view.value.targets!!.dailyKcal)
        val diary=model.view.value.diaryMeals()
        assertTrue(diary.any { it.name=="米饭" && it.amount==200 && it.photo })
        assertTrue(diary.any { it.name=="拿铁" && it.priceCents==850 })
        val ids=diary.joinToString("\n"){it.id}
        inst.targetContext.cacheDir.resolve("qa-guest-ids").writeText(ids)
        ui.onNodeWithTag("nav-ME").performClick()
        tap("leave-space");ui.onNodeWithText("去登录").performClick()
        ui.waitUntil(5000){!model.view.value.guest}
        assertTrue(model.view.value.deviceMeals.isEmpty())
        ui.onNodeWithTag("enter-guest").assertExists()
    }
    @Test fun separateAccountAndReturn() {
        stage("account")
        val model=model()
        ui.waitUntil(20000){model.view.value.session!=null && model.view.value.snapshot.syncedDiary!=null}
        val ids=inst.targetContext.cacheDir.resolve("qa-guest-ids").readLines().toSet()
        assertTrue(ids.isNotEmpty())
        val account=model.view.value
        assertFalse(account.guest);assertTrue(account.snapshot.shops.none { it.name==marker })
        assertTrue(account.diaryMeals().none { it.id in ids })
        ui.onNodeWithTag("nav-ME").performClick();tap("leave-space")
        ui.onNode(hasText("退出登录") and hasAnyAncestor(isDialog())).performClick()
        ui.waitUntil(10000){model.view.value.session==null}
        tap("enter-guest")
        ui.waitUntil(5000){model.view.value.guest}
        assertEquals(ids,model.view.value.diaryMeals().map { it.id }.toSet())
        assertEquals(marker,model.view.value.snapshot.shops.single().name)
    }
}
