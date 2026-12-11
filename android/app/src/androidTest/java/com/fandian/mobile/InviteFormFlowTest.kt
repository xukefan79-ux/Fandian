package com.fandian.mobile

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

class InviteFormFlowTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun invalidCredentialsAndUnissuedInvite() {
        assumeTrue(BuildConfig.APPLICATION_ID.endsWith(".lab") &&
            BuildConfig.MEALS_URL == "http://127.0.0.1:18092/" &&
            InstrumentationRegistry.getArguments().getString("exerciseAuth") == "yes")
        val model = ui.runOnIdle { ViewModelProvider(ui.activity)[MealViewModel::class.java] }
        if (model.view.value.session != null) {
            ui.runOnIdle { model.signOut() }
            ui.waitUntil(15000) { model.view.value.session == null }
        }
        fun tap(tag: String) = ui.onNodeWithTag(tag).performScrollTo().performClick()
        fun fill(tag: String, text: String) = ui.onNodeWithTag(tag).performScrollTo().performTextReplacement(text)
        fun feedback(wanted: String) = ui.waitUntil(10000) {
            ui.onAllNodesWithText(wanted).fetchSemanticsNodes().isNotEmpty()
        }
        fill("student","nonexistent_qa")
        fill("password","test-fixture-only")
        tap("login")
        feedback("账号或密码不正确，请核对后重试。")
        tap("switch-auth")
        ui.onNodeWithText("受邀加入").assertExists()
        fill("password","test-fixture-only")
        fill("invite-code","123")
        ui.onNodeWithTag("login").assertIsNotEnabled()
        fill("invite-code","0".repeat(32))
        tap("login")
        feedback("邀请码无效或已过期")
        assertNull(model.view.value.session)
        tap("switch-auth")
        ui.onNodeWithTag("password").assertTextEquals("密码","")
        ui.onNodeWithTag("invite-code").assertDoesNotExist()
    }
}
