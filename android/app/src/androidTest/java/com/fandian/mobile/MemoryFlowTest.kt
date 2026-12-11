package com.fandian.mobile

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

class MemoryFlowTest {
    @get:Rule val ui=createAndroidComposeRule<MainActivity>()
    private val inst get()=InstrumentationRegistry.getInstrumentation()
    private fun tap(tag:String)=ui.onNodeWithTag(tag).performScrollTo().performClick()
    private fun text(tag:String, value:String)=ui.onNodeWithTag(tag).performScrollTo().performTextReplacement(value)
    private fun openPage() {
        ui.onNodeWithTag("nav-ME").performClick()
        tap("my-memories")
    }
    @Test fun retryAfterServerAlreadySaved() {
        assumeTrue(BuildConfig.APPLICATION_ID.endsWith(".lab") && InstrumentationRegistry.getArguments().getString("memoryRole")=="retry")
        val model=ui.runOnIdle { ViewModelProvider(ui.activity)[MealViewModel::class.java] }
        ui.waitUntil(12000){model.view.value.session!=null && model.view.value.snapshot.memories!=null}
        val api=MealNetwork(com.google.gson.Gson()){model.view.value.session?.token}.api
        val id=newId()
        val value=MemoryContent(MemoryKind.LIKE,"测试待确认上传")
        kotlinx.coroutines.runBlocking { api.saveMemory(id,MemoryChange(0,value,true,false)) }
        ui.runOnIdle { model.refresh() }
        ui.waitUntil(10000){model.view.value.snapshot.memories.orEmpty().any { it.id==id }}
        val done=java.util.concurrent.atomic.AtomicBoolean(false)
        ui.runOnIdle { model.changeMemory(id,0,value,false){done.set(true)} }
        ui.waitUntil(10000){done.get()}
        assertEquals(1L,model.view.value.snapshot.memories!!.single { it.id==id }.revision)
        ui.runOnIdle { model.changeMemory(id,1,null,false){} }
        ui.waitUntil(10000){model.view.value.snapshot.memories!!.none { it.id==id }}
    }

    @Test fun peerReadsAndEdits() {
        val args=InstrumentationRegistry.getArguments()
        assumeTrue(BuildConfig.APPLICATION_ID.endsWith(".lab") && args.getString("memoryRole")=="peer")
        val id=java.util.UUID.fromString(args.getString("memoryId")).toString()
        val model=ui.runOnIdle { ViewModelProvider(ui.activity)[MealViewModel::class.java] }
        ui.waitUntil(12000){model.view.value.snapshot.memories.orEmpty().any { it.id==id && it.revision==2L }}
        openPage()
        tap("edit-memory-"+id)
        ui.onNodeWithTag("memory-detail").assertTextContains("测试账号多吃蔬菜")
        text("memory-detail","测试另一台模拟器的目标")
        tap("save-memory")
        ui.waitUntil(10000){model.view.value.snapshot.memories!!.single { it.id==id }.revision==3L}
    }

    @Test fun legacyServerStillSupportsDiary() {
        assumeTrue(BuildConfig.APPLICATION_ID.endsWith(".lab") && InstrumentationRegistry.getArguments().getString("memoryRole")=="legacy")
        val model=ui.runOnIdle { ViewModelProvider(ui.activity)[MealViewModel::class.java] }
        ui.waitUntil(15000){!model.view.value.restoring && !model.view.value.offline && model.view.value.snapshot.syncedDiary!=null && model.view.value.snapshot.memories==null}
        openPage()
        ui.onNodeWithText("当前连接的服务尚未提供饮食记忆。").assertExists()
        ui.onNodeWithTag("read-memory").assertDoesNotExist()
        ui.onNodeWithContentDescription("返回").performClick()
        ui.onNodeWithTag("nav-TODAY").performClick()
        tap("quick-manual")
        ui.onNodeWithTag("quick-name").assertExists()
    }

    @Test fun confirmedMemoryLifecycle() {
        val args=InstrumentationRegistry.getArguments()
        val role=args.getString("memoryRole")
        assumeTrue(BuildConfig.APPLICATION_ID.endsWith(".lab") && role in setOf("guest","account"))
        val model=ui.runOnIdle { ViewModelProvider(ui.activity)[MealViewModel::class.java] }
        val guest=role=="guest"
        ui.waitUntil(15000){!model.view.value.restoring && (if(guest)model.view.value.guest else
            model.view.value.session!=null && model.view.value.snapshot.memories!=null)}
        if(args.getString("peerEdited")=="yes") {
            val peerId=inst.targetContext.cacheDir.resolve("qa-memory-account").readText()
            ui.waitUntil(10000){model.view.value.snapshot.memories.orEmpty().any { it.id==peerId && it.revision==3L }}
        }
        val before=model.view.value.snapshot.memories.orEmpty()
        openPage()
        val filename="qa-memory-"+role
        if(args.getString("memoryStep")=="write") {
            text("memory-phrase","这顿想吃面");tap("read-memory")
            ui.onNodeWithText("这句话只涉及本餐",substring=true).assertExists()
            assertEquals(before,model.view.value.snapshot.memories.orEmpty())
            tap("use-this-meal")
            ui.onNodeWithTag("condition-text").assertTextContains("这顿想吃面")
            ui.onNodeWithTag("condition-apply").performClick()
            ui.onNodeWithTag("condition-FOOD-面").assertExists()
            assertEquals(before,model.view.value.snapshot.memories.orEmpty())
            openPage()
            text("memory-phrase","我对花生过敏");tap("read-memory")
            ui.onNodeWithTag("memory-detail").assertTextContains("花生")
            tap("save-memory")
            ui.onNodeWithText("返回核对").performClick()
            assertEquals(before,model.view.value.snapshot.memories.orEmpty())
            tap("save-memory");ui.onNodeWithText("确认过敏原").performClick()
            ui.waitUntil(8000){model.view.value.snapshot.memories.orEmpty().size==before.size+1}
            val created=model.view.value.snapshot.memories!!.single { m->before.none { it.id==m.id } }
            inst.targetContext.cacheDir.resolve(filename).writeText(created.id)
            tap("edit-memory-"+created.id)
            ui.onNodeWithTag("kind-GOAL").performClick()
            text("memory-detail",if(guest)"测试游客多吃蔬菜" else "测试账号多吃蔬菜")
            tap("save-memory")
            ui.waitUntil(8000){model.view.value.snapshot.memories!!.any { it.id==created.id && it.revision==2L }}
            assertNotNull(model.view.value.snapshot.memories!!.single { it.id==created.id }.content.throughDay)
            ui.onNodeWithTag("edit-memory-"+created.id).performScrollTo()
            val screenshot=ui.onRoot().captureToImage().asAndroidBitmap()
            inst.targetContext.cacheDir.resolve("qa-memory-page.png").outputStream().use { screenshot.compress(Bitmap.CompressFormat.PNG,100,it) }
            ui.onNodeWithContentDescription("返回").performClick()
            ui.onNodeWithTag("nav-TODAY").performClick()
            ui.onNodeWithText("当前目标 · 测试",substring=true).assertExists()
        } else {
            val id=inst.targetContext.cacheDir.resolve(filename).readText()
            assertTrue(before.any { it.id==id && it.content.kind==MemoryKind.GOAL })
            if(args.getString("peerEdited")=="yes") {
                assertEquals("测试另一台模拟器的目标",before.single { it.id==id }.content.detail)
            }
            if(!guest) {
                val row=before.single { it.id==id }
                tap("edit-memory-"+id)
                text("memory-detail","测试本端草稿")
                val other=MealNetwork(com.google.gson.Gson()){model.view.value.session?.token}.api
                kotlinx.coroutines.runBlocking {
                    other.saveMemory(id,MemoryChange(row.revision,row.content.copy(detail="测试另一端修改"),true,false))
                }
                tap("save-memory")
                ui.waitUntil(10000){model.view.value.snapshot.memories!!.single { it.id==id }.revision==row.revision+1}
                ui.onNodeWithTag("memory-detail").assertTextContains("测试本端草稿")
                ui.onNodeWithText("另一端已改为「测试另一端修改」",substring=true).assertExists()
                ui.onNodeWithTag("save-memory").assertIsNotEnabled()
                ui.onNodeWithText("已核对，继续编辑").performScrollTo().performClick()
                tap("save-memory")
                ui.waitUntil(10000){model.view.value.snapshot.memories!!.single { it.id==id }.revision==row.revision+2}
                assertEquals("测试本端草稿",model.view.value.snapshot.memories!!.single { it.id==id }.content.detail)
            }
            tap("forget-memory-"+id);ui.onNodeWithText("保留").performClick()
            assertTrue(model.view.value.snapshot.memories.orEmpty().any { it.id==id })
            tap("forget-memory-"+id);ui.onNodeWithText("确认忘记").performClick()
            ui.waitUntil(8000){model.view.value.snapshot.memories.orEmpty().none { it.id==id }}
            assertEquals(before.size-1,model.view.value.snapshot.memories.orEmpty().size)
        }
    }
}
