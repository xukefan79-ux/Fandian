package com.fandian.mobile

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class MemoryPhrasesTest {
    private val day=LocalDate.parse("2026-12-11")
    @Test fun scopesAndAmbiguity() {
        fun parse(text:String)=MemoryPhrases.interpret(text,day).proposal
        assertNull(parse("这顿想吃面"))
        assertNull(parse("我可能对牛奶过敏"))
        assertNull(parse("我对花生不过敏"))
        assertNull(parse("我喜欢吃面，但是不吃葱"))
        assertEquals(MemoryContent(MemoryKind.ALLERGY,"花生"),parse("我对花生过敏"))
        assertEquals(MemoryContent(MemoryKind.LIKE,"番茄"),parse("我平时喜欢吃番茄"))
        val goal=parse("这周多吃蔬菜")!!
        assertEquals("2026-12-13",goal.throughDay)
        assertTrue(goal.active(day.plusDays(2)));assertFalse(goal.active(day.plusDays(3)))
        assertEquals(MemoryContent(MemoryKind.AVOID,"香菜","2026-12-17"),parse("接下来七天不吃香菜"))
    }
}
