package com.fandian.mobile

import android.Manifest
import android.content.pm.PackageManager
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

class MealMicrophoneDeniedTest {
    @get:Rule val ui=createAndroidComposeRule<MainActivity>()
    @Test fun deniedPermissionLeavesKeyboardAvailable() {
        val inst=InstrumentationRegistry.getInstrumentation()
        assumeTrue(BuildConfig.APPLICATION_ID.endsWith(".lab") && InstrumentationRegistry.getArguments().getString("exerciseMicDeny")=="yes")
        check(inst.targetContext.checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_DENIED)
        ui.onNodeWithTag("condition-open").performScrollTo().performClick()
        ui.onNodeWithTag("condition-voice").performClick()
        ui.waitUntil(10000) {
            val root=inst.uiAutomation.rootInActiveWindow ?: return@waitUntil false
            val deny=root.findAccessibilityNodeInfosByViewId("com.android.permissioncontroller:id/permission_deny_button").firstOrNull()
            deny?.performAction(AccessibilityNodeInfo.ACTION_CLICK)==true ||
                ui.onAllNodesWithText("未获麦克风权限",substring=true).fetchSemanticsNodes().isNotEmpty()
        }
        ui.waitUntil(10000){ui.onAllNodesWithText("未获麦克风权限",substring=true).fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithTag("condition-text").performTextReplacement("预算十五元")
        ui.onNodeWithTag("condition-apply").performClick()
        ui.onNodeWithTag("condition-BUDGET-1500").assertExists()
    }
}
