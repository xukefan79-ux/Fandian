package com.fandian.mobile

import androidx.compose.ui.test.*
import androidx.compose.ui.graphics.asAndroidBitmap
import android.graphics.Bitmap
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.google.gson.Gson
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

class ProfileChatFlowTest {
    @get:Rule val ui=createAndroidComposeRule<MainActivity>()
    private val args get()=InstrumentationRegistry.getArguments()
    private fun tap(tag:String) {
        val node=ui.onNodeWithTag(tag)
        if(!tag.startsWith("chat-"))node.performScrollTo()
        node.performClick()
    }
    private fun send(phrase:String,modelRequired:Boolean=true){
        ui.onNodeWithTag("chat-input").performTextReplacement(phrase)
        tap("chat-send")
        ui.waitUntil(85000) { ui.onAllNodesWithText(phrase).fetchSemanticsNodes().size==1 &&
            ui.onAllNodes(hasTestTag("chat-input") and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
        if(modelRequired)ui.onNodeWithTag("chat-engine").assertTextEquals("本机模型已核对原句")
    }
    private fun openExisting() {
        ui.onNodeWithTag("nav-ME").performClick();tap("nutrition-settings");tap("start-profile-chat")
    }
    @Test fun existingGuestOffline(){
        assumeTrue(BuildConfig.APPLICATION_ID.endsWith(".lab") && args.getString("chatRole")=="guest")
        val m=ui.runOnIdle { ViewModelProvider(ui.activity)[MealViewModel::class.java] }
        ui.waitUntil(15000){m.view.value.guest && !m.view.value.restoring}
        val initial=m.view.value.snapshot.settings
        val old=requireNotNull(initial.person)
        val newWeight=if(old.weightKg==62.0)61.0 else 62.0
        openExisting()
        send("我现在体重是"+newWeight+"公斤")
        tap("chat-review")
        ui.onNodeWithTag("chat-fact-WEIGHT").assertTextContains(newWeight.toInt().toString(),substring=true)
        assertEquals(initial,m.view.value.snapshot.settings)
        ui.onNodeWithContentDescription("返回").performClick()
        send("我有什么目标？",false)
        val expected=m.view.value.snapshot.memories.orEmpty().firstOrNull { it.content.kind==MemoryKind.GOAL && it.content.active(java.time.LocalDate.now(CampusZone)) }
        if(expected!=null)ui.onNodeWithText(expected.content.detail,substring=true).assertExists()
        else ui.onNodeWithText("目前没有已确认且仍有效的这类记忆。").assertExists()
        tap("chat-review");tap("chat-confirm")
        ui.waitUntil(10000){m.view.value.snapshot.settings.person?.weightKg==newWeight}
        assertEquals(initial.copy(person=old.copy(weightKg=newWeight)),m.view.value.snapshot.settings)
        openExisting();send("体重改为"+old.weightKg+"公斤");tap("chat-review");tap("chat-confirm")
        ui.waitUntil(10000){m.view.value.snapshot.settings==initial}
    }

    @Test fun recallsGuestGoal(){
        assumeTrue(BuildConfig.APPLICATION_ID.endsWith(".lab") && args.getString("chatRole")=="guest")
        val m=ui.runOnIdle { ViewModelProvider(ui.activity)[MealViewModel::class.java] }
        ui.waitUntil(15000){m.view.value.guest && !m.view.value.restoring}
        val initial=m.view.value.snapshot.settings
        val id=newId()
        val goal=MemoryContent(MemoryKind.GOAL,"验收时午餐加一份青菜",java.time.LocalDate.now(CampusZone).plusDays(1).toString())
        ui.runOnIdle {m.changeMemory(id,0,goal,false){}}
        ui.waitUntil(8000){m.view.value.snapshot.memories.orEmpty().any {it.id==id} && !m.view.value.busy}
        try {
            openExisting()
            send("你记得我的目标吗？",false)
            ui.onNodeWithText("阶段目标 · "+goal.detail,substring=true).assertExists()
            assertEquals(initial,m.view.value.snapshot.settings)
        } finally {
            ui.runOnIdle {m.changeMemory(id,1,null,false){}}
            ui.waitUntil(8000){m.view.value.snapshot.memories.orEmpty().none {it.id==id}}
        }
    }

    @Test fun newAccountProfile(){
        assumeTrue(BuildConfig.APPLICATION_ID.endsWith(".lab") && args.getString("chatRole")=="account")
        val m=ui.runOnIdle { ViewModelProvider(ui.activity)[MealViewModel::class.java] }
        ui.waitUntil(20000){m.view.value.session!=null && !m.view.value.offline && !m.view.value.restoring}
        val api=MealNetwork(Gson()){m.view.value.session?.token}.api
        val original=runBlocking { api.profile() }
        try {
            runBlocking { api.saveProfile(original.copy(person=null)) }
            ui.runOnIdle { m.refresh() }
            ui.waitUntil(10000){m.view.value.snapshot.settings.person==null}
            tap("welcome-profile-chat")
            send("我今年21岁，身高165厘米，我是女生，活动量轻度，目前60公斤")
            tap("chat-review")
            ui.onNodeWithTag("chat-fact-WEIGHT").assertTextContains("60 千克",substring=true)
            ui.onNodeWithContentDescription("返回").performClick()
            ui.onNodeWithTag("chat-input").assertIsDisplayed()
            ui.onNodeWithContentDescription("返回").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
            ui.waitUntil(5000){ui.onAllNodesWithText("放弃草稿").fetchSemanticsNodes().isNotEmpty()}
            ui.onNodeWithText("放弃草稿").performClick()
            assertNull(runBlocking { api.profile().person })
            tap("welcome-profile-chat")
            send("我今年21岁")
            ui.onNodeWithText("你的身高是多少厘米？",substring=true).assertExists()
            ui.onNodeWithTag("chat-review").assertDoesNotExist()
            send("我身高165厘米，当前体重120斤，我是女生，活动量轻度")
            send("体重改为61公斤")
            tap("chat-review")
            ui.onNodeWithText("你的原话「61公斤」").assertExists()
            assertNull(runBlocking { api.profile().person })
            tap("chat-confirm")
            val result=Profile(21,165.0,61.0,EquationSex.FEMALE,ActivityLevel.LOW)
            ui.waitUntil(10000){m.view.value.snapshot.settings.person==result}
            assertEquals(original.copy(person=result),runBlocking { api.profile() })
            openExisting()
            send("我现在62公斤");tap("chat-review")
            val peer=result.copy(activity=ActivityLevel.ACTIVE)
            runBlocking { api.confirmPerson(PersonChange(result,peer)) }
            tap("chat-confirm")
            try { ui.waitUntil(10000){m.view.value.snapshot.settings.person==peer} }
            catch(e:Throwable) {
                throw AssertionError("Latest QA person="+m.view.value.snapshot.settings.person+" remote="+runBlocking {api.profile().person}+" message="+m.view.value.message+" review="+ui.onAllNodesWithTag("chat-confirm").fetchSemanticsNodes().size,e)
            }
            ui.onNodeWithTag("chat-confirm").assertIsNotEnabled()
            ui.onNodeWithText("采用最新档案并重新核对").performScrollTo().performClick()
            ui.onNodeWithTag("chat-fact-ACTIVITY").assertTextContains("中等",substring=true)
            val screen=ui.onRoot().captureToImage().asAndroidBitmap()
            InstrumentationRegistry.getInstrumentation().targetContext.cacheDir.resolve("qa-chat-review.png").outputStream().use { screen.compress(Bitmap.CompressFormat.PNG,100,it) }
            tap("chat-confirm")
            val merged=peer.copy(weightKg=62.0)
            ui.waitUntil(10000){m.view.value.snapshot.settings.person==merged}
            assertEquals(original.copy(person=merged),runBlocking { api.profile() })
        } finally { runBlocking { api.saveProfile(original) };ui.runOnIdle {m.refresh()} }
    }
}
