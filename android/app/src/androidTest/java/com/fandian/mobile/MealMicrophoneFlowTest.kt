package com.fandian.mobile

import android.Manifest
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

class MealMicrophoneFlowTest {
    @get:Rule val ui=createAndroidComposeRule<MainActivity>()
    @Test fun emulatorMicrophoneToHome() {
        val args=InstrumentationRegistry.getArguments()
        val run=args.getString("virtualMicRun").orEmpty()
        assumeTrue(BuildConfig.APPLICATION_ID.endsWith(".lab") && run.matches(Regex("[0-9]{8,20}")))
        val inst=InstrumentationRegistry.getInstrumentation()
        inst.uiAutomation.grantRuntimePermission(inst.targetContext.packageName,Manifest.permission.RECORD_AUDIO)
        val model=ui.runOnIdle { ViewModelProvider(ui.activity)[MealViewModel::class.java] }
        ui.waitUntil(20000){model.view.value.snapshot.shops.any { it.name=="演示 · 面食档口" }}
        val initial=model.view.value
        ui.onNodeWithTag("condition-open").performScrollTo().performClick()
        ui.onNodeWithTag("condition-voice").performClick()
        ui.waitUntil(20000){ui.onAllNodesWithText("完成录音").fetchSemanticsNodes().isNotEmpty()}
        android.util.Log.i("FandianMicQa","READY-"+run)
        ui.waitUntil(30000){ui.onAllNodesWithText("可以修改听到的文字。").fetchSemanticsNodes().isNotEmpty()}
        val transcript=ui.onNodeWithTag("condition-text").fetchSemanticsNode().config[SemanticsProperties.EditableText].text
        android.util.Log.i("FandianMicQa","Heard synthetic audio: "+transcript)
        assertTrue("No meal keyword in the acoustic transcript: "+transcript,transcript.contains("面") || transcript.contains("十五"))
        val intended="想吃面，预算十五元"
        val parsed=MealConditions.read(transcript,Mode.DINE_IN)
        if(parsed!=MealConditions.read(intended,Mode.DINE_IN)) {
            android.util.Log.i("FandianMicQa","Correcting the acoustic transcript before confirmation")
            ui.onNodeWithTag("condition-text").performTextReplacement(intended)
        }
        ui.onNodeWithTag("condition-apply").assertIsEnabled().performClick()
        ui.onNodeWithTag("condition-FOOD-面").assertExists()
        ui.onNodeWithTag("condition-BUDGET-1500").assertExists()
        val shown=ui.onAllNodes(SemanticsMatcher("推荐") { SemanticsProperties.TestTag in it.config && it.config[SemanticsProperties.TestTag].startsWith("recommended-") }).fetchSemanticsNodes().single()
        val label=shown.config[SemanticsProperties.Text].joinToString(" ") { it.text }
        val options=Recommendation.options(initial.snapshot.shops,Mode.DINE_IN,initial.snapshot.settings.copy(preference="面",budgetCents=1500),initial.snapshot.history,null)
        assertTrue(options.any { label.contains(it.dish.name) && it.shop.cost(it.dish)<=1500 })
        assertEquals(initial.snapshot.settings,model.view.value.snapshot.settings)
        assertEquals(initial.diaryMeals().size,model.view.value.diaryMeals().size)
    }
}
