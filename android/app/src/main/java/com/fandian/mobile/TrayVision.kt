package com.fandian.mobile

import android.graphics.Bitmap
import android.content.Context
import kotlin.math.roundToInt

/** Fractions of the original, orientation-corrected photograph. */
data class FoodRegion(val left:Float, val top:Float, val right:Float, val bottom:Float) : java.io.Serializable {
    fun crop(image: Bitmap): Bitmap {
        val x=(left*image.width).roundToInt().coerceIn(0,image.width-1)
        val y=(top*image.height).roundToInt().coerceIn(0,image.height-1)
        return Bitmap.createBitmap(image,x,y,
            ((right*image.width).roundToInt()-x).coerceIn(1,image.width-x),
            ((bottom*image.height).roundToInt()-y).coerceIn(1,image.height-y))
    }
    fun coveredBy(other:FoodRegion):Float {
        val width=(minOf(right,other.right)-maxOf(left,other.left)).coerceAtLeast(0f)
        val height=(minOf(bottom,other.bottom)-maxOf(top,other.top)).coerceAtLeast(0f)
        return width*height/((right-left)*(bottom-top))
    }
    fun overlaps(other: FoodRegion): Float {
        val intersection=(minOf(right,other.right)-maxOf(left,other.left)).coerceAtLeast(0f)*
            (minOf(bottom,other.bottom)-maxOf(top,other.top)).coerceAtLeast(0f)
        return intersection / ((right-left)*(bottom-top)+(other.right-other.left)*(other.bottom-other.top)-intersection)
    }
}

data class TrayCandidate(val region:FoodRegion, val guess:FoodGuess, val calibrated:Int?,val reading:PlateReading,val framing:String)

// Overlapping crops support separated dishes. CLIP ranks each crop against the same
// on-device catalog as a single photo. A crop is a search window, not a segmentation mask.
internal fun DeviceVision.scanTray(context:Context, image:Bitmap, catalog:FoodCatalog, history:List<DeviceMeal>):List<TrayCandidate> {
    val windows=buildList {
        for (fraction in listOf(.58f,.37f)) {
            val side=minOf(image.width,image.height)*fraction
            val width=side/image.width
            val height=side/image.height
            val columns=if(image.width>1.35*image.height || fraction<.4f) 3 else 2
            val rows=if(image.height>1.35*image.width || fraction<.4f) 3 else 2
            for (row in 0 until rows) for (col in 0 until columns) {
                val left=(1-width)*(col+.20f)/(columns-.60f)
                val top=(1-height)*(row+.20f)/(rows-.60f)
                add(FoodRegion(left,top,left+width,top+height))
            }
        }
    }
    val detected=TrayDetector.detect(context,image)
    fun candidate(region:FoodRegion, objectHit:DetectedItem?):TrayCandidate? {
        val crop=region.crop(image)
        try {
            val clipped=classify(crop)
            val known=objectHit?.let { TrayDetector.knownFoods[it.category] }?.let(catalog::match)
            val guess=if(known!=null && objectHit.score>=.50f) {
                val agree=clipped.choices.firstOrNull()?.fdc==known.fdc
                FoodGuess((listOf(known)+clipped.choices).distinctBy { it.fdc }.take(3),!agree,objectHit.score)
            } else clipped
            if(guess.background || guess.choices.isEmpty() || guess.score<.255f)return null
            if(objectHit?.category in 39..41 && !guess.choices.first().drink)return null
            val reading=FoodVision.readPlate(crop)
            val framing=objectHit?.let { "object-${it.category}" } ?: "grid-${(crop.width*100f/minOf(image.width,image.height)).roundToInt()}"
            return TrayCandidate(region,guess,calibratedGrams(reading,guess.choices.first(),catalog,history,framing),reading,framing)
        } finally { if(crop!==image)crop.recycle() }
    }
    val accepted=mutableListOf<TrayCandidate>()
    fun coversCenter(region:FoodRegion, other:FoodRegion):Boolean {
        val x=(region.left+region.right)/2f
        val y=(region.top+region.bottom)/2f
        return x in other.left..other.right && y in other.top..other.bottom
    }
    for(hit in detected) {
        if(accepted.any { it.region.overlaps(hit.box)>.46f })continue
        candidate(hit.box,hit)?.let(accepted::add)
        if(accepted.size>=8)break
    }
    val extras=windows.filter { region->
        accepted.none { coversCenter(region,it.region) } &&
            accepted.sumOf { region.coveredBy(it.region).toDouble() } < .35
    }
        .mapNotNull { candidate(it,null) }.sortedByDescending { it.guess.score }
    for(candidate in extras) {
        if(accepted.size>=8)break
        if(accepted.any { it.guess.choices.first().fdc==candidate.guess.choices.first().fdc ||
                it.region.overlaps(candidate.region)>.32f })continue
        // Undetected objects need a user check when only one crop supports the label.
        val supported=extras.any { other -> other!==candidate &&
            other.guess.choices.first().fdc==candidate.guess.choices.first().fdc &&
            other.region.overlaps(candidate.region)>.14f }
        accepted+=if(supported)candidate else candidate.copy(guess=candidate.guess.copy(uncertain=true))
    }
    return accepted.sortedWith(compareBy({(it.region.top*3).toInt()},{it.region.left}))
}
