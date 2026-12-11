package com.fandian.mobile

import android.content.Context
import android.graphics.Bitmap
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import com.google.gson.Gson
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.channels.FileChannel
import kotlin.math.sqrt

data class FoodGuess(val choices:List<FoodRef>,val uncertain:Boolean,val score:Float=0f,val background:Boolean=false)

object FoodAssets {
    @Volatile private var loaded:FoodCatalog?=null
    fun catalog(context:Context):FoodCatalog=loaded ?: synchronized(this) {
        loaded ?: context.assets.open("food/catalog.json").bufferedReader().use {
            FoodCatalog(Gson().fromJson(it,Array<FoodRef>::class.java).toList())
        }.also { loaded=it }
    }
}

// CLIP ViT-B/32 image encoder, quantized ONNX. Text embeddings ship with the
// app. Scores are cosine similarities used for ranking, never probabilities.
class DeviceVision(context:Context) : AutoCloseable {
    private val assets=context.applicationContext.assets
    private val catalog=FoodAssets.catalog(context)
    private val prompts=assets.open("food/categories.bin").use {
        ByteBuffer.wrap(it.readBytes()).order(ByteOrder.LITTLE_ENDIAN)
    }
    private val env=OrtEnvironment.getEnvironment()
    private val model=assets.openFd("food/clip-int8.onnx").use { fd ->
        FileInputStream(fd.fileDescriptor).use {
            it.channel.map(FileChannel.MapMode.READ_ONLY,fd.startOffset,fd.declaredLength)
        }
    }
    private val session=OrtSession.SessionOptions().use { options ->
        options.setIntraOpNumThreads(2)
        options.setInterOpNumThreads(1)
        options.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.BASIC_OPT)
        env.createSession(model,options)
    }

    @Synchronized fun classify(image:Bitmap):FoodGuess {
        val n=224
        val side=minOf(image.width,image.height)
        val cropped=Bitmap.createBitmap(image,(image.width-side)/2,(image.height-side)/2,side,side)
        val small=Bitmap.createScaledBitmap(cropped,n,n,true)
        val colors=IntArray(n*n)
        small.getPixels(colors,0,n,0,0,n,n)
        val input=FloatArray(3*n*n)
        for (i in colors.indices) {
            val rgb=colors[i]
            input[i]=(((rgb shr 16) and 255)/255f-0.48145466f)/0.26862954f
            input[i+n*n]=(((rgb shr 8) and 255)/255f-0.4578275f)/0.26130258f
            input[i+2*n*n]=((rgb and 255)/255f-0.40821073f)/0.27577711f
        }
        val vector=OnnxTensor.createTensor(env,FloatBuffer.wrap(input),longArrayOf(1,3,224,224)).use { tensor ->
            session.run(mapOf("pixel_values" to tensor)).use { result ->
                (result[0].value as Array<*>)[0] as FloatArray
            }
        }
        check(vector.size==512)
        val norm=sqrt(vector.sumOf { it.toDouble()*it }.toFloat())
        require(norm>0f && norm.isFinite())
        val scores=FloatArray(catalog.all.size){-1f}
        prompts.rewind()
        while(prompts.hasRemaining()){
            val index=prompts.int
            var dot=0f
            for(v in vector)dot+=v*prompts.float
            scores[index]=maxOf(scores[index],dot/norm)
        }
        val ranked=scores.indices.sortedByDescending { scores[it] }
        val first=ranked.first()
        val unsure=catalog.all[first].fdc==0 || scores[first]<0.270f || scores[first]-scores[ranked[1]]<0.010f
        return FoodGuess(ranked.map { catalog.all[it] }.filter { it.fdc>0 }.take(3),unsure,scores[first],catalog.all[first].fdc==0)
    }
    @Synchronized override fun close()=session.close()
}
