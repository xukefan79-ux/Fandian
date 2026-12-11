package com.fandian.mobile

import android.Manifest
import androidx.activity.ComponentActivity
import androidx.compose.runtime.*
import androidx.compose.material3.Text
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class MealVoiceFlowTest {
    @get:Rule val ui=createAndroidComposeRule<ComponentActivity>()

    @Test fun spokenMenuRequestCanBeEditedBeforeApplying() {
        val inst=InstrumentationRegistry.getInstrumentation()
        assumeTrue(BuildConfig.APPLICATION_ID.endsWith(".lab") && InstrumentationRegistry.getArguments().getString("exerciseSpeech")=="yes")
        val ctx=inst.targetContext
        val fixture=ctx.cacheDir.resolve("qa-condition.pcm")
        check(fixture.length()>32000) { "Prepare the 16 kHz mono PCM test phrase in lab cache." }
        inst.uiAutomation.grantRuntimePermission(ctx.packageName,Manifest.permission.RECORD_AUDIO)
        val data=fixture.readBytes()
        ui.setContent {
            var applied by remember { mutableStateOf("") }
            if(applied.isBlank()) MealConditionEditor(Mode.DINE_IN,{}, { items -> applied=items.joinToString(" · "){it.label} }) {
                val samples=ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                object : MealAudioInput {
                    override fun read(buffer: ShortArray): Int {
                        if(!samples.hasRemaining())return -1
                        val count=minOf(buffer.size,samples.remaining())
                        samples.get(buffer,0,count)
                        return count
                    }
                    override fun close() {}
                }
            } else Text(applied)
        }
        ui.onNodeWithTag("condition-voice").performClick()
        ui.waitUntil(60000) { ui.onAllNodesWithText("可以修改听到的文字。").fetchSemanticsNodes().isNotEmpty() }
        val spoken=ui.onNodeWithTag("condition-text").fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.EditableText].text
        android.util.Log.i("FandianVoiceEval","Synthetic Mandarin: "+spoken)
        assertTrue("Expected the spoken meal request in: "+spoken,spoken.contains("想吃") && spoken.contains("面"))
        ui.onNodeWithTag("condition-text").performTextReplacement("想吃面，预算十二元")
        ui.onNodeWithTag("condition-apply").performClick()
        ui.onNodeWithText("想吃面 · 12 元内").assertExists()
    }
}
