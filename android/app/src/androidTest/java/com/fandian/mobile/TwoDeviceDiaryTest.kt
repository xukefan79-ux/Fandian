package com.fandian.mobile

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import java.util.UUID

class TwoDeviceDiaryTest {
    @get:Rule val ui=createAndroidComposeRule<MainActivity>()
    @Test fun correctOneSharedMeal() {
        val args=InstrumentationRegistry.getArguments()
        val role=args.getString("deviceRole").orEmpty()
        assumeTrue(BuildConfig.APPLICATION_ID.endsWith(".lab") && BuildConfig.MEALS_URL=="http://127.0.0.1:18092/" &&
            role in setOf("first","second","verify"))
        val id=UUID.fromString(args.getString("testEntry")).toString()
        val inst=InstrumentationRegistry.getInstrumentation()
        val model=ui.runOnIdle { ViewModelProvider(ui.activity)[MealViewModel::class.java] }
        val initialRevision=if(role=="verify")4L else 2L
        ui.onNodeWithTag("nav-DIARY").performClick()
        ui.onNodeWithContentDescription("刷新历史").performClick()
        ui.waitUntil(20000){!model.view.value.busy && model.view.value.snapshot.syncedDiary.orEmpty().any{it.id==id && it.revision==initialRevision}}
        ui.onNode(hasScrollToIndexAction()).performScrollToNode(hasTestTag("local-"+id))
        ui.onNodeWithTag("local-"+id).assertTextContains("拿铁",substring=true).performClick()
        val state=model.view.value
        assertEquals(1,state.diaryMeals().count { it.id==id })
        assertEquals(300,state.diaryMeals().single { it.id==id }.amount)
        if(role=="verify") {
            assertEquals(184.0,state.diaryMeals().single{it.id==id}.kcal!!,.001)
            return
        }
        ui.onNodeWithTag("edit-synced-kcal").performScrollTo().performClick()
        val myValue=if(role=="first")"181" else "184"
        ui.onNodeWithTag("sync-kcal").performTextReplacement(myValue)
        if(role=="second") {
            assertFalse(state.deviceMeals.any { it.id==id })
            android.util.Log.i("FandianCrossQa","Opened version 2 "+id)
            val gate=inst.targetContext.cacheDir.resolve("peer-updated-"+id)
            ui.waitUntil(90000){gate.isFile}
        }
        ui.onNodeWithText("保存修正").performClick()
        if(role=="second") {
            ui.waitUntil(15000){ui.onAllNodesWithText("同一餐在另一端有修改").fetchSemanticsNodes().isNotEmpty()}
            ui.onNodeWithTag("sync-kcal").assertTextContains("184")
            ui.onNodeWithText("另一端当前为 181 千卡",substring=true).assertExists()
            ui.onNodeWithText("采用我的修正").performClick()
        }
        ui.waitUntil(12000){model.view.value.snapshot.syncedDiary.orEmpty().any {
            it.id==id && it.revision==(if(role=="first")3L else 4L) && it.food.kcal==myValue.toDouble()
        }}
    }
}
