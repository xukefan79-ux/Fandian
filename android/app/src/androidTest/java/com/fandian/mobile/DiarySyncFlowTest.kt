package com.fandian.mobile

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

class DiarySyncFlowTest {
    @get:Rule val ui=createAndroidComposeRule<MainActivity>()
    private fun scrollTap(tag:String)=ui.onNodeWithTag(tag).performScrollTo().performClick()
    @Test fun confirmLatteThenCorrect() {
        assumeTrue(BuildConfig.APPLICATION_ID.endsWith(".lab") && BuildConfig.MEALS_URL=="http://127.0.0.1:18092/" &&
            InstrumentationRegistry.getArguments().getString("exerciseSync")=="yes")
        val model=ui.runOnIdle { ViewModelProvider(ui.activity)[MealViewModel::class.java] }
        ui.waitUntil(20000){model.view.value.snapshot.syncedDiary!=null && model.view.value.session!=null}
        val original=model.view.value.snapshot.syncedDiary!!.size
        scrollTap("quick-manual")
        ui.onNodeWithText("饮品").performClick()
        ui.onNodeWithText("拿铁").performClick()
        ui.onNodeWithTag("quick-sugar").performScrollTo().performTextReplacement("10")
        ui.onNodeWithTag("quick-price").performScrollTo().performTextReplacement("8.50")
        ui.onNodeWithTag("quick-save").performClick()
        ui.waitUntil(8000){model.view.value.deviceMeals.firstOrNull()?.name=="拿铁" &&
            ui.onAllNodesWithText("用餐日记").fetchSemanticsNodes().isNotEmpty()}
        val row=model.view.value.deviceMeals.first()
        assertEquals(original,model.view.value.snapshot.syncedDiary!!.size)
        assertEquals(176.7,row.kcal!!,.05)
        scrollTap("local-${row.id}")
        scrollTap("sync-entry")
        ui.onNodeWithText("取消").performClick()
        assertEquals(original,model.view.value.snapshot.syncedDiary!!.size)
        scrollTap("sync-entry")
        ui.onNodeWithText("确认同步").performClick()
        ui.waitUntil(12000){ model.view.value.snapshot.syncedDiary.orEmpty().any{it.id==row.id} }
        val uploaded=model.view.value.snapshot.syncedDiary!!.single{it.id==row.id}
        assertEquals(300,uploaded.food.amount)
        assertEquals(850,uploaded.food.priceCents)
        assertEquals(1L,uploaded.revision)
        ui.onNodeWithTag("edit-synced-kcal").performScrollTo().performClick()
        ui.onNodeWithTag("sync-kcal").performTextReplacement("180")
        ui.onNodeWithText("保存修正").performClick()
        ui.waitUntil(12000){model.view.value.snapshot.syncedDiary.orEmpty().any{it.id==row.id && it.revision==2L}}
        val view=model.view.value
        assertEquals(original+1,view.snapshot.syncedDiary!!.size)
        assertEquals(1,view.diaryMeals().count{it.id==row.id})
        assertEquals(180.0,view.diaryMeals().single{it.id==row.id}.kcal!!,.001)
        if(InstrumentationRegistry.getArguments().getString("captureSyncId")=="yes")
            InstrumentationRegistry.getInstrumentation().targetContext.cacheDir.resolve("qa-latte-id").writeText(row.id)
    }
}
