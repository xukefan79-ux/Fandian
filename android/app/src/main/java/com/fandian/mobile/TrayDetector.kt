package com.fandian.mobile

import android.content.Context
import android.graphics.Bitmap
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.io.FileInputStream
import java.nio.FloatBuffer
import java.nio.channels.FileChannel
import kotlin.math.exp

internal data class DetectedItem(val box:FoodRegion, val category:Int, val score:Float)

/** Decode the COCO head using OpenCV Zoo YOLOX's RGB letterbox and three stride grids. */
internal object TrayDetector {
    private const val SIDE=640
    private val relevant=setOf(39,40,41,45,46,47,48,49,50,51,52,53,54,55)
    val knownFoods=mapOf(46 to "香蕉",47 to "苹果",49 to "橙子",50 to "西兰花",51 to "胡萝卜",53 to "披萨",55 to "蛋糕")

    fun detect(context:Context, image:Bitmap):List<DetectedItem> {
        val scale=SIDE.toFloat()/maxOf(image.width,image.height)
        val width=(image.width*scale).toInt().coerceIn(1,SIDE)
        val height=(image.height*scale).toInt().coerceIn(1,SIDE)
        val small=Bitmap.createScaledBitmap(image,width,height,true)
        val pixels=IntArray(width*height)
        small.getPixels(pixels,0,width,0,0,width,height)
        if(small!==image)small.recycle()
        val plane=SIDE*SIDE
        val rgb=FloatArray(3*plane){114f}
        for(y in 0 until height) for(x in 0 until width) {
            val pixel=pixels[y*width+x]
            val idx=y*SIDE+x
            rgb[idx]=(pixel shr 16 and 255).toFloat()
            rgb[idx+plane]=(pixel shr 8 and 255).toFloat()
            rgb[idx+plane*2]=(pixel and 255).toFloat()
        }
        val env=OrtEnvironment.getEnvironment()
        val mapped=context.assets.openFd("food/tray-yolox-int8.onnx").use { fd ->
            FileInputStream(fd.fileDescriptor).use { it.channel.map(FileChannel.MapMode.READ_ONLY,fd.startOffset,fd.declaredLength) }
        }
        val proposals=mutableListOf<DetectedItem>()
        OrtSession.SessionOptions().use { options ->
            options.setIntraOpNumThreads(2)
            options.setInterOpNumThreads(1)
            env.createSession(mapped,options).use { session ->
                OnnxTensor.createTensor(env,FloatBuffer.wrap(rgb),longArrayOf(1,3,640,640)).use { tensor ->
                    session.run(mapOf(session.inputNames.single() to tensor)).use { out ->
                        val rows=((out[0].value as Array<*>)[0] as Array<*>)
                        var idx=0
                        for(stride in listOf(8,16,32)) for(y in 0 until SIDE/stride) for(x in 0 until SIDE/stride) {
                            val row=rows[idx++] as FloatArray
                            if(row[4]<.32f)continue
                            val label=(5 until row.size).maxBy { row[it] }-5
                            val score=row[4]*row[label+5]
                            if(label !in relevant || score<.32f)continue
                            val cx=(row[0]+x)*stride
                            val cy=(row[1]+y)*stride
                            val w=exp(row[2])*stride
                            val h=exp(row[3])*stride
                            val box=FoodRegion(((cx-w/2)/width).coerceIn(0f,1f),((cy-h/2)/height).coerceIn(0f,1f),
                                ((cx+w/2)/width).coerceIn(0f,1f),((cy+h/2)/height).coerceIn(0f,1f))
                            if(box.right-box.left>.035f && box.bottom-box.top>.035f)proposals+=DetectedItem(box,label,score)
                        }
                    }
                }
            }
        }
        val accepted=mutableListOf<DetectedItem>()
        for(hit in proposals.sortedByDescending { it.score }) {
            if(accepted.none { it.category==hit.category && it.box.overlaps(hit.box)>.45f }) accepted+=hit
            if(accepted.size==12)break
        }
        return accepted
    }
}
