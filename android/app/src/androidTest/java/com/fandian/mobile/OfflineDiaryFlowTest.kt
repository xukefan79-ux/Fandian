package com.fandian.mobile

import android.os.ParcelFileDescriptor
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

class OfflineDiaryFlowTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    private fun shell(command: String): String {
        val output = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
        return ParcelFileDescriptor.AutoCloseInputStream(output).bufferedReader().use { it.readText().trim() }
    }

    @Test fun offlineRecordSurvivesReopenAndReconnect() {
        assumeTrue(BuildConfig.APPLICATION_ID.endsWith(".lab") && BuildConfig.MEALS_URL == "http://127.0.0.1:18092/" &&
            InstrumentationRegistry.getArguments().getString("exerciseOffline") == "yes" &&
            shell("getprop ro.kernel.qemu") == "1")
        check(shell("cmd connectivity airplane-mode") == "disabled")
        val wifi = shell("settings get global wifi_on")
        val mobile = shell("settings get global mobile_data")
        val model = ui.runOnIdle { ViewModelProvider(ui.activity)[MealViewModel::class.java] }
        ui.waitUntil(20000) { model.view.value.snapshot.syncedDiary != null && !model.view.value.offline }
        val initial = model.view.value
        try {
            shell("cmd connectivity airplane-mode enable")
            shell("svc wifi disable")
            ui.waitUntil(12000) { model.view.value.offline }
            ui.onNodeWithTag("quick-manual").performScrollTo().performClick()
            ui.onNodeWithText("米饭").performScrollTo().performClick()
            ui.onNodeWithText("200克").performScrollTo().performClick()
            ui.onNodeWithTag("quick-save").performClick()
            ui.waitUntil(8000) { model.view.value.deviceMeals.size == initial.deviceMeals.size + 1 }
            val meal = model.view.value.deviceMeals.first()
            assertEquals(260.0, meal.kcal!!, .01)
            ui.onNodeWithTag("local-"+meal.id).performScrollTo().performClick()
            ui.onNodeWithTag("sync-entry").performScrollTo().assertIsNotEnabled()
            ui.activityRule.scenario.recreate()
            ui.onNodeWithTag("sync-entry").performScrollTo().assertIsNotEnabled()
            shell("cmd connectivity airplane-mode disable")
            if (wifi == "1") shell("svc wifi enable")
            ui.waitUntil(30000) { !model.view.value.offline }
            ui.onNodeWithTag("sync-entry").performScrollTo().assertIsEnabled()
            assertEquals(initial.snapshot.syncedDiary, model.view.value.snapshot.syncedDiary)
            assertEquals(1, model.view.value.diaryMeals().count { it.id == meal.id })
        } finally {
            shell("cmd connectivity airplane-mode disable")
            shell(if (wifi == "1") "svc wifi enable" else "svc wifi disable")
            shell(if (mobile == "1") "svc data enable" else "svc data disable")
        }
    }
}
