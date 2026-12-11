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
import java.util.concurrent.atomic.AtomicInteger

/**
 * Opt-in only. Requires an already signed-in, isolated course-test account.
 * Intercept the camera result inside the instrumentation process so no private
 * camera frame or gallery item can enter this test. Production code is unchanged.
 */
@RunWith(AndroidJUnit4::class)
class CoursePhotoFlowTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun calibratedPhotoThroughApp() {
        val args = InstrumentationRegistry.getArguments()
        val exercise = args.getString("coursePhoto") ?: ""
        assumeTrue(exercise == "preview" || exercise == "submit")
        val inst = InstrumentationRegistry.getInstrumentation()
        val model = ui.runOnIdle { ViewModelProvider(ui.activity)[MealViewModel::class.java] }
        ui.waitUntil(15_000) { model.view.value.snapshot.shops.isNotEmpty() }
        val state = model.view.value
        val expected = args.getString("courseStudent")
        check(!expected.isNullOrBlank() && state.session?.studentNo == expected)
        val shop = state.snapshot.shops.single {
            it.name.startsWith("仅测试 ") && it.mode == Mode.DINE_IN && it.address == "仅测试地址"
        }
        val dish = shop.dishes.single { it.name == "仅测试白米饭套餐" }
        val count = state.snapshot.history.size
        if (exercise == "submit") check(count == args.getString("expectedCount")?.toIntOrNull())

        val mass = AtomicInteger(0)
        val camera = object : Instrumentation.ActivityMonitor() {
            @Suppress("DEPRECATION")
            override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
                if (intent.action != MediaStore.ACTION_IMAGE_CAPTURE) return null
                val uri = checkNotNull(intent.getParcelableExtra<Uri>(MediaStore.EXTRA_OUTPUT))
                check(uri.authority == inst.targetContext.packageName + ".photos")
                val grams = mass.getAndSet(0)
                check(grams in setOf(174, 236, 213))
                inst.context.assets.open("weighed/rice-${grams}g.jpg").use { stream ->
                    checkNotNull(inst.targetContext.contentResolver.openOutputStream(uri)).use { stream.copyTo(it) }
                }
                return Instrumentation.ActivityResult(Activity.RESULT_OK, Intent())
            }
        }
        fun await(matcher: SemanticsMatcher) {
            ui.waitUntil(20_000) { ui.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
        }
        fun trigger(grams: Int) {
            mass.set(grams)
            ui.onNodeWithTag("camera").performScrollTo().performClick()
            ui.waitUntil(6_000) { mass.get() == 0 }
        }
        inst.addMonitor(camera)
        try {
            ui.onNodeWithTag("mode-DINE_IN").performScrollTo().performClick()
            await(hasTestTag("recommended-${shop.id}"))
            ui.onNodeWithTag("recommended-${shop.id}").performScrollTo().performClick()
            for (grams in listOf(174, 236)) {
                if (model.refs(dish).any { it.grams == grams }) continue
                await(hasText("实称校准"))
                ui.onAllNodesWithText("实称校准")[shop.dishes.indexOf(dish)].performScrollTo().performClick()
                await(hasText("实称参考照"))
                trigger(grams)
                await(hasContentDescription("实称参考照片"))
                ui.onNodeWithTag("秤上净重（克）").performTextReplacement(grams.toString())
                ui.onNodeWithText("保存实称参考").performScrollTo().performClick()
                await(hasText("常点的菜"))
                assertTrue(model.refs(dish).any { it.grams == grams })
            }
            ui.onNodeWithTag("choose-dish-${dish.id}").performScrollTo().performClick()
            trigger(213)
            await(hasText("约 170–230 克"))
            ui.onNodeWithTag("meal-grams").assertTextContains("200")
            ui.onNodeWithTag("save-meal").performScrollTo().assertIsEnabled()
            assertEquals(count, model.view.value.snapshot.history.size)
            if (exercise == "submit") {
                // Only the explicit submit mode taps the real network-backed button once.
                ui.onNodeWithTag("save-meal").performClick()
                await(hasText("用餐日记"))
                ui.waitUntil(20_000) { model.view.value.snapshot.week?.week?.mealCount == count + 1 }
                val history = model.view.value.snapshot.history
                assertEquals(count + 1, history.size)
                val added = history.first()
                assertEquals(dish.id, added.dishId)
                assertEquals("REFERENCE_PHOTO", added.estimateMethod)
                assertEquals(200, added.grams)
                assertEquals(1200, added.totalCents)
                ui.onNodeWithTag("history-${added.id}").performScrollTo().performClick()
                await(hasContentDescription("服务端用餐记录照片"))
            }
        } finally { inst.removeMonitor(camera) }
    }
}
