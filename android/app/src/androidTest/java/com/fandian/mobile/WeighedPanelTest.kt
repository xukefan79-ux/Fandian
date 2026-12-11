package com.fandian.mobile

import android.graphics.BitmapFactory
import androidx.test.platform.app.InstrumentationRegistry
import com.google.gson.Gson
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.security.MessageDigest

class WeighedPanelTest {
    private data class Example(val id:String,val food:String,val grams:Int,val split:String,
        val asset:String,val box:List<Float>,val sha256:String,val visibility:String)

    @Test fun compareHeldOutPortions() {
        val inst=InstrumentationRegistry.getInstrumentation()
        assumeTrue(BuildConfig.APPLICATION_ID.endsWith(".lab") && InstrumentationRegistry.getArguments().getString("weighedPanel")=="yes")
        val gson=Gson()
        val rows=inst.context.assets.open("weighed/panel/panel.json").bufferedReader().use { gson.fromJson(it,Array<Example>::class.java).toList() }
        assertEquals(rows.size,rows.map { it.id }.distinct().size)
        val ordered=rows.sortedBy { if(it.split=="reference") 0 else 1 }
        val references=mutableListOf<WeighedItem>()
        val report=mutableListOf<Map<String,Any?>>()
        val catalog=FoodAssets.catalog(inst.targetContext)
        DeviceVision(inst.targetContext).use { vision ->
            for(row in ordered) {
                val ref=requireNotNull(catalog.match(row.food))
                val bytes=inst.context.assets.open(row.asset).use { it.readBytes() }
                assertEquals(row.sha256,MessageDigest.getInstance("SHA-256").digest(bytes).joinToString(""){"%02x".format(it)})
                val image=BitmapFactory.decodeByteArray(bytes,0,bytes.size)
                try {
                    val history=listOf(DeviceMeal("panel",0,"公开实称参考",1,false,"午餐",null,null,null,null,null,null,
                        "公开实称","",true,weighedItems=references.toList()))
                    val region=FoodRegion(row.box[0],row.box[1],row.box[2],row.box[3])
                    val hits=vision.scanTray(inst.targetContext,image,catalog,history)
                    val closest=hits.maxByOrNull { it.region.overlaps(region) }
                    val overlap=closest?.region?.overlaps(region) ?: 0f
                    val matched=closest?.takeIf { overlap>=.25f }
                    val choices=matched?.guess?.choices?.map { it.name }.orEmpty()
                    val correct=choices.firstOrNull()==row.food
                    // A measured reference is accepted only for the annotated object and frame.
                    if(row.split=="reference" && matched!=null)
                        references+=WeighedItem(row.food,row.grams,matched.reading,matched.framing)
                    report+=mapOf("id" to row.id,"food" to row.food,"grams" to row.grams,
                        "split" to row.split,"visibility" to row.visibility,"iou" to overlap,
                        "choices" to choices,"framing" to matched?.framing,"needsReview" to matched?.guess?.uncertain,
                        "top1" to correct,"referenceGrams" to matched?.calibrated?.takeIf { correct },
                        "defaultGrams" to ref.portion,"uiGrams" to if(correct) (matched?.calibrated?:ref.portion) else null)
                } finally { image.recycle() }
            }
        }
        inst.targetContext.cacheDir.resolve("qa-weighed-panel.json").writeText(gson.toJson(report))
        assertEquals(10,report.count { it["split"]=="holdout" })
    }
}
