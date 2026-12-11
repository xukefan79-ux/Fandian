package com.fandian.mobile

import org.junit.Assert.*
import org.junit.Test

class PortionUnitsTest {
    @Test fun decimalAndRange(){
        assertEquals(375,unitPortion("250","1.50","毫升")?.total)
        assertEquals("250 毫升/份 × 1.5 份",unitPortion("250","1.50","毫升")?.basis)
        assertEquals(57,unitPortion("18.9","3","克")?.total)
        assertEquals(5000,unitPortion("500","10","克")?.total)
        for(invalid in listOf("0","-1","1e2","NaN","0.0001","5001",""))assertNull(unitPortion(invalid,"1","克"))
        assertNull(unitPortion("2000","3","毫升"))
        assertNull(unitPortion("0.2","0.2","克"))
    }
}
