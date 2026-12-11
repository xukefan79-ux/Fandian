package com.fandian.mobile

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Rect
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test

class TrayRecognitionTest {
    @Test fun otherTraysAndMixedDrinkPhoto() {
        val inst=InstrumentationRegistry.getInstrumentation()
        val catalog=FoodAssets.catalog(inst.targetContext)
        fun image(asset:String)=inst.context.assets.open(asset).use { BitmapFactory.decodeStream(it) }
        DeviceVision(inst.targetContext).use { vision ->
            fun candidates(id:String,bitmap:Bitmap):List<String> {
                val detections=TrayDetector.detect(inst.targetContext,bitmap)
                Log.i("FandianTrayBoxes",id+" "+detections.joinToString { "${it.category}:${it.score}:${it.box}" })
                val hits=vision.scanTray(inst.targetContext,bitmap,catalog,emptyList())
                val names=hits.map { it.guess.choices.first().name }
                Log.i("FandianTrayEval",id+" "+hits.joinToString(" / "){ it.guess.choices.first().name+(if(it.guess.uncertain)"?" else "") })
                return names
            }
            val references=mutableListOf<WeighedItem>()
            for(id in listOf("089","109")) {
                val photo=image("weighed/tray-$id.jpg")
                val results=candidates(id,photo)
                val rice=vision.scanTray(inst.targetContext,photo,catalog,emptyList()).first { it.guess.choices.first().name=="米饭" }
                references+=WeighedItem("米饭",if(id=="089")236 else 174,rice.reading,rice.framing)
                assertTrue("Expected several suggestions on $id",results.size>=2)
            }
            val sample=DeviceMeal("weighed-qa",0L,"实称样本",1,false,"午餐",null,null,null,null,null,null,
                "实称","",true,weighedItems=references)
            val heldOut=vision.scanTray(inst.targetContext,image("weighed/tray-090.jpg"),catalog,listOf(sample))
                .first { it.guess.choices.first().name=="米饭" }
            Log.i("FandianTrayEval","heldout-rice measured=213g estimated="+heldOut.calibrated+" references="+references.map { it.grams })
            assertTrue("Held-out rice estimate: ${heldOut.calibrated}",heldOut.calibrated in 188..238)
            val canvasImage=Bitmap.createBitmap(800,400,Bitmap.Config.ARGB_8888)
            val canvas=Canvas(canvasImage)
            listOf("weighed/rice-213g.jpg","coffee.png").forEachIndexed { index,path ->
                val original=image(path)
                val side=minOf(original.width,original.height)
                val x=(original.width-side)/2;val y=(original.height-side)/2
                canvas.drawBitmap(original,Rect(x,y,x+side,y+side),Rect(index*400,0,(index+1)*400,400),null)
            }
            val names=candidates("rice-and-coffee-composite",canvasImage)
            assertTrue(names.toString(),"米饭" in names)
            assertTrue(names.toString(),names.any { it.contains("咖啡") })
        }
    }
}
