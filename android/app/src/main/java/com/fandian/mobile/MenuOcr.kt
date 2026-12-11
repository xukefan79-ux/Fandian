package com.fandian.mobile

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import com.googlecode.tesseract.android.TessBaseAPI
import java.io.File

internal object MenuOcr {
    @Synchronized private fun dataDir(context:Context):File {
        val root=File(context.filesDir,"menu-ocr-4.1")
        val dir=File(root,"tessdata")
        check(dir.isDirectory || dir.mkdirs())
        val model=File(dir,"chi_sim.traineddata")
        if(model.length()!=2469156L) {
            val part=File(dir,"language.part")
            context.assets.open("ocr/chi_sim.traineddata").use { input -> part.outputStream().use { input.copyTo(it) } }
            check(part.length()==2469156L && part.renameTo(model))
        }
        return root
    }
    fun readImage(context:Context,uri:Uri):String {
        val image=ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver,uri)) { decoder,info,_ ->
            val scale=minOf(1.0,2600.0/maxOf(info.size.width,info.size.height))
            decoder.setTargetSize((info.size.width*scale).toInt().coerceAtLeast(1),(info.size.height*scale).toInt().coerceAtLeast(1))
            decoder.allocator=ImageDecoder.ALLOCATOR_SOFTWARE
        }
        return try { recognize(context,image) } finally { image.recycle() }
    }
    fun recognize(context:Context,image:Bitmap):String {
        val engine=TessBaseAPI()
        try {
            check(engine.init(dataDir(context).absolutePath,"chi_sim"))
            engine.pageSegMode=TessBaseAPI.PageSegMode.PSM_AUTO
            engine.setImage(image)
            return engine.getUTF8Text().orEmpty()
        } finally { engine.recycle() }
    }
}
