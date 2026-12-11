package com.fandian.mobile

import android.graphics.BitmapFactory
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.gson.Gson
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Isolated Room file under cache. Does not read, write or sign in to any user's diary. */
@RunWith(AndroidJUnit4::class)
class DeviceDiaryStorageTest {
    @Test fun isolatedSaveAndReopen() = runBlocking {
        val inst=InstrumentationRegistry.getInstrumentation()
        val context=inst.targetContext
        val file=File(context.cacheDir,"course-room-storage-test.db")
        fun open()=Room.databaseBuilder(context,DeviceDiary::class.java,file.absolutePath).build()
        val catalog=FoodAssets.catalog(context)
        val gson=Gson()
        val bytes=inst.context.assets.open("weighed/rice-213g.jpg").use { it.readBytes() }
        val owner="isolated-"+newId()
        val n=catalog.estimate(catalog.match("米饭")!!,200)
        val rice=DeviceMeal(newId(),2020L,"米饭",200,false,"午餐",null,n.kcal,n.protein,n.carbs,n.fat,n.fiber,"试样","",true)
        val latte=rice.copy(id=newId(),eatenAt=2010L,name="拿铁",drink=true,amount=300,priceCents=850,
            kcal=catalog.estimate(catalog.match("拿铁")!!,300,225,10).kcal,protein=null,carbs=null,fat=null,fiber=null,photo=false)
        val row=DeviceRow(rice.id,owner,rice.eatenAt,gson.toJson(rice),bytes)
        val primary=open()
        try {
            val entries=primary.entries()
            assertTrue(entries.add(row)>0)
            assertEquals(-1L,entries.add(row))
            assertTrue(entries.add(DeviceRow(latte.id,owner,latte.eatenAt,gson.toJson(latte),null))>0)
        } finally { primary.close() }
        val reopened=open()
        try {
            val entries=reopened.entries()
            val meals=entries.recent(owner,0L).map { gson.fromJson(it,DeviceMeal::class.java) }
            assertEquals(listOf(rice,latte),meals)
            assertEquals(176.7,meals.last().kcal!!,0.01)
            assertEquals(260.0,meals.first().kcal!!,0.01)
            assertTrue(entries.recent(owner+"-other",0L).isEmpty())
            assertNull(entries.photo(owner+"-other",rice.id))
            assertNull(entries.photo(owner,latte.id))
            val photo=checkNotNull(entries.photo(owner,rice.id))
            assertArrayEquals(bytes,photo)
            assertNotNull(BitmapFactory.decodeByteArray(photo,0,photo.size))
        } finally { reopened.close() }
    }
}
