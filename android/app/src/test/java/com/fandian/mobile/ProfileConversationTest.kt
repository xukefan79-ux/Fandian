package com.fandian.mobile

import org.junit.Assert.*
import org.junit.Test

class ProfileConversationTest {
    @Test fun completeChineseUnits(){
        val result=ProfileConversation.read("我二十一岁，身高一米六五，体重一百二十斤，我是女生，轻度",null)
        assertEquals(Profile(21,165.0,60.0,EquationSex.FEMALE,ActivityLevel.LOW),ProfileConversation.profile(result.facts))
        assertTrue(result.facts.all { it.quote.isNotBlank() })
    }
    @Test fun scopeAndAmbiguity(){
        val r=ProfileConversation.read("室友55公斤，我现在62公斤，目标58公斤，哑铃40公斤",null)
        assertEquals("62",r.facts.single().value)
        val x=ProfileConversation.read("我60公斤，62公斤",null)
        assertTrue(x.facts.isEmpty());assertEquals(setOf(ProfileSlot.WEIGHT),x.ambiguous)
        assertTrue(ProfileConversation.read("体重-60公斤",null).facts.isEmpty())
        assertTrue(ProfileConversation.read("我15岁，身高90cm",null).facts.isEmpty())
    }
    @Test fun followupAndGrounding(){
        assertEquals("61.5",ProfileConversation.read("六十一点五",ProfileSlot.WEIGHT).facts.single().value)
        assertTrue(ProfileConversation.read("172",null).facts.isEmpty())
        assertNull(ProfileConversation.profile(ProfileConversation.read("我今年二十岁",null).facts))
        assertEquals("172",ProfileConversation.read("我的个头一七二",null,listOf(ProfileQuote("heightCm","一七二"))).facts.single().value)
        assertTrue(ProfileConversation.read("我的个头一七二",null,listOf(ProfileQuote("heightCm","一七八"))).facts.isEmpty())
    }
}
