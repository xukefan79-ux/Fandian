package com.fandian.mobile

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import android.util.Log
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

class TrayMealFlowTest {
    @get:Rule val ui=createAndroidComposeRule<MainActivity>()
    private fun tap(tag:String) = ui.onNodeWithTag(tag).performScrollTo().performClick()

    @Test fun naturalTrayCorrectAndConfirm() {
        assumeTrue(BuildConfig.APPLICATION_ID.endsWith(".lab") && BuildConfig.MEALS_URL=="http://127.0.0.1:18092/" &&
            InstrumentationRegistry.getArguments().getString("exerciseTray")=="yes")
        val inst=InstrumentationRegistry.getInstrumentation()
        val model=ui.runOnIdle { ViewModelProvider(ui.activity)[MealViewModel::class.java] }
        ui.waitUntil(20000) { model.view.value.snapshot.syncedDiary!=null }
        val initial=model.view.value
        val monitor=object:Instrumentation.ActivityMonitor(){
            @Suppress("DEPRECATION")
            override fun onStartActivity(intent:Intent):Instrumentation.ActivityResult? {
                if(intent.action!=MediaStore.ACTION_IMAGE_CAPTURE)return null
                val uri=checkNotNull(intent.getParcelableExtra<Uri>(MediaStore.EXTRA_OUTPUT))
                check(uri.authority==inst.targetContext.packageName+".photos")
                inst.context.assets.open("weighed/tray-090.jpg").use { input ->
                    checkNotNull(inst.targetContext.contentResolver.openOutputStream(uri)).use { input.copyTo(it) }
                }
                return Instrumentation.ActivityResult(Activity.RESULT_OK,Intent())
            }
        }
        tap("quick-camera")
        inst.addMonitor(monitor)
        try { tap("camera") } finally { inst.removeMonitor(monitor) }
        ui.waitUntil(40000){ui.onAllNodesWithTag("scan-tray").fetchSemanticsNodes().isNotEmpty()}
        tap("scan-tray")
        ui.waitUntil(120000){ui.onAllNodesWithTag("tray-add").fetchSemanticsNodes().isNotEmpty()}
        fun present(index:Int)=ui.onAllNodesWithTag("tray-item-"+index).fetchSemanticsNodes().isNotEmpty()
        val candidates=generateSequence(0){it+1}.takeWhile(::present).map {
            ui.onNodeWithTag("tray-item-"+it).fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.Text].joinToString(" ")
        }.toList()
        Log.i("FandianTray","Initial natural tray suggestions: "+candidates.joinToString(" / "))
        assertTrue("Need multiple region labels on the natural tray: $candidates",candidates.size>=2)
        val rice=candidates.indexOfFirst { it.contains("米饭") }
        assertTrue("Expected rice among candidates: $candidates",rice>=0)
        assertEquals(initial.deviceMeals.size,model.view.value.deviceMeals.size)
        tap("tray-item-"+rice)
        ui.onNodeWithTag("part-amount").performScrollTo().performTextReplacement("213")
        ui.onNodeWithTag("part-weighed").performScrollTo().performClick()
        ui.onNodeWithTag("part-amount").performTextReplacement("214")
        ui.onNodeWithTag("part-weighed").assertIsOff()
        ui.onNodeWithTag("part-amount").performTextReplacement("213")
        ui.onNodeWithTag("part-weighed").performScrollTo().performClick()
        ui.onNodeWithTag("part-ratio").performScrollTo()
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.SetProgress) { it(50f) }
        ui.onNodeWithTag("part-apply").performClick()
        tap("tray-pick")
        ui.onNodeWithTag("tray-image").performScrollTo().performTouchInput { click(Offset(width*.73f,height*.10f)) }
        ui.waitUntil(15000){ui.onAllNodesWithTag("part-name").fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithTag("part-name").performTextReplacement("面包")
        tap("unit-open")
        ui.onNodeWithTag("unit-each").performTextReplacement("19")
        ui.onNodeWithTag("unit-count").performTextReplacement("3")
        ui.onNodeWithTag("unit-apply").performClick()
        ui.onNodeWithTag("part-amount").assertTextContains("57")
        ui.onNodeWithTag("part-weighed").assertDoesNotExist()
        ui.onNodeWithTag("part-apply").performClick()
        ui.activityRule.scenario.recreate()
        ui.waitUntil(20000){ui.onAllNodesWithTag("tray-save").fetchSemanticsNodes().isNotEmpty()}
        assertTrue(ui.onAllNodesWithText("面包 57 克",substring=true).fetchSemanticsNodes().isNotEmpty())
        if(InstrumentationRegistry.getArguments().getString("captureTray")=="yes") {
            ui.onNodeWithTag("tray-image").performScrollTo()
            val image=ui.onRoot().captureToImage().asAndroidBitmap()
            inst.targetContext.cacheDir.resolve("qa-tray.png").outputStream().use {
                check(image.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it))
            }
        }
        tap("tray-save")
        ui.waitUntil(10000){model.view.value.deviceMeals.size==initial.deviceMeals.size+1}
        val row=model.view.value.deviceMeals.first()
        assertTrue(row.photo)
        assertTrue(row.supplements.contains("19 克/份 × 3 份"))
        assertEquals(213,row.weighedItems!!.single { it.name=="米饭" }.grams)
        val parts=checkNotNull(row.parts)
        assertEquals(213,parts.single { it.name=="米饭" }.amount)
        assertEquals(50,parts.single { it.name=="米饭" }.eatenPercent)
        assertTrue(parts.any { it.name=="面包" && it.amount==57 && it.unit=="g" })
        assertEquals(initial.snapshot.syncedDiary!!.size,model.view.value.snapshot.syncedDiary!!.size)
        val catalog=FoodAssets.catalog(inst.targetContext)
        val expected=parts.sumOf { part -> catalog.match(part.name)!!.at(part.consumed).kcal }
        assertEquals(expected,row.kcal!!,.001)
        tap("local-"+row.id)
        ui.waitUntil(15000) { !model.view.value.offline && !model.view.value.busy &&
            ui.onAllNodesWithContentDescription("本机记录照片").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("sync-entry").performScrollTo().assertIsEnabled()
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        ui.waitUntil(5000) { ui.onAllNodesWithText("确认同步").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("确认同步").performClick()
        ui.waitUntil(18000){model.view.value.snapshot.syncedDiary.orEmpty().any{it.id==row.id}}
        val remote=model.view.value.snapshot.syncedDiary!!.single{it.id==row.id}
        assertEquals("meal",remote.food.unit)
        assertTrue(remote.food.note.contains("19 克/份 × 3 份"))
        assertEquals(row.parts,remote.food.parts)
        assertEquals(1,model.view.value.diaryMeals().count{it.id==row.id})
    }
}
