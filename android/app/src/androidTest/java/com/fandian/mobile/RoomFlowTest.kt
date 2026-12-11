package com.fandian.mobile

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import java.util.UUID

/** Run each step on its designated device with the same isolated roomRun UUID. */
class RoomFlowTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    private fun waitFor(matcher: SemanticsMatcher): SemanticsNodeInteraction {
        ui.waitUntil(20_000) { ui.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
        return ui.onNode(matcher)
    }

    private fun clickTag(tag: String) = waitFor(hasTestTag(tag)).performScrollTo().performClick()

    private fun propose(dish: String) {
        ui.onNodeWithTag("room-shop").performScrollTo().performTextReplacement("模拟食堂")
        ui.onNodeWithTag("room-dish").performScrollTo().performTextReplacement(dish)
        clickTag("room-propose")
        val choiceRow = SemanticsMatcher("候选菜行") { node ->
            val key = SemanticsProperties.TestTag
            node.config.contains(key) && node.config[key].startsWith("room-choice-")
        }
        waitFor(choiceRow and hasAnyDescendant(hasText(dish))).assertExists()
    }

    @Test fun sharedRoom() {
        val args = InstrumentationRegistry.getArguments()
        val step = args.getString("roomStep")
        assumeTrue(step != null && BuildConfig.APPLICATION_ID.endsWith(".lab") &&
            BuildConfig.MEALS_URL.startsWith("http://127.0.0.1:"))
        val run = UUID.fromString(args.getString("roomRun")).toString()
        val title = "选餐验收-" + run.take(12)
        val cache = InstrumentationRegistry.getInstrumentation().targetContext.cacheDir
        waitFor(hasTestTag("nav-ME")).performClick()
        clickTag("my-rooms")

        if (step == "create") {
            clickTag("room-create")
            ui.onNodeWithTag("room-title").performTextReplacement(title)
            clickTag("room-create-confirm")
            val copy = waitFor(hasTestTag("room-copy")).fetchSemanticsNode()
            val code = copy.config[SemanticsProperties.Text].joinToString("") { it.text }
                .substringAfter("复制房间码").filterNot(Char::isWhitespace)
            assertTrue(code.matches(Regex("[0-9a-fA-F]{16}")))
            cache.resolve("qa-room-code-" + run).writeText(code)
            propose("牛肉面")
            return
        }
        if (step == "join") {
            clickTag("room-join")
            ui.onNodeWithTag("room-code").performTextReplacement(requireNotNull(args.getString("roomCode")))
            clickTag("room-join-confirm")
            waitFor(hasText(title)).assertExists()
            propose("盖浇饭")
            return
        }
        waitFor(hasText(title)).performScrollTo().performClick()
        when (step) {
            "hostVote" -> {
                clickTag("room-start")
                waitFor(hasText("牛肉面") and hasClickAction()).performScrollTo().performClick()
                waitFor(hasText("1 / 2 人已投票", substring = true)).assertExists()
            }
            "peerVote" -> {
                waitFor(hasText("盖浇饭") and hasClickAction()).performScrollTo().performClick()
                waitFor(hasText("2 / 2 人已投票", substring = true)).assertExists()
            }
            "draw" -> {
                clickTag("room-close")
                ui.onNodeWithText("确认结束").performClick()
                val tie = waitFor(hasTestTag("room-tie"))
                tie.assertTextContains("牛肉面", substring = true).assertTextContains("盖浇饭", substring = true)
                clickTag("room-card-1")
                val winner = waitFor(hasTestTag("room-winner")).fetchSemanticsNode()
                    .config[SemanticsProperties.Text].single().text
                assertTrue(winner in setOf("牛肉面", "盖浇饭"))
                cache.resolve("qa-room-winner-" + run).writeText(winner)
            }
            "peerResult" -> {
                val winner = waitFor(hasTestTag("room-winner")).fetchSemanticsNode()
                    .config[SemanticsProperties.Text].single().text
                assertEquals(requireNotNull(args.getString("roomWinner")), winner)
            }
            else -> error("未知的选餐测试步骤")
        }
    }
}
