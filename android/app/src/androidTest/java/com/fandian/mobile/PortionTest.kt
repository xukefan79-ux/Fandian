package com.fandian.mobile

import android.graphics.BitmapFactory
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PortionTest {
    @Test fun interpolationAndUnmatchedPlate() {
        val rim=android.graphics.Color.rgb(40,65,55)
        val known=listOf(Calibration(PlateReading(0.20,rim,5.0),100),Calibration(PlateReading(0.60,rim,6.0),200))
        assertEquals(150,PortionMath.estimate(PlateReading(0.40,rim,5.0),known))
        assertNull(PortionMath.estimate(PlateReading(0.40,android.graphics.Color.WHITE,5.0),known))
    }

    @Test fun recordResultOnHeldOutPublicFoodPhoto() {
        val test=InstrumentationRegistry.getInstrumentation().context
        fun reading(grams:Int):PlateReading = test.assets.open("weighed/rice-${grams}g.jpg").use {
            FoodVision.readPlate(BitmapFactory.decodeStream(it))
        }
        val low=reading(174)
        val high=reading(236)
        val heldOut=reading(213)
        val estimate = PortionMath.estimate(heldOut,listOf(Calibration(low,174),Calibration(high,236)))
        Log.i("FandianPortionTest","GT Mensa 090 measured 213g, estimated=$estimate; coverages: $low $high $heldOut")
        // Hold this specific calibration example constant. No estimate is a failed test.
        assertEquals(200,estimate)
    }
}
