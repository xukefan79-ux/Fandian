package com.fandian.mobile

import java.time.LocalDate
import java.time.DayOfWeek
import java.time.temporal.TemporalAdjusters

enum class MemoryKind(val title:String) { LIKE("喜欢"), AVOID("忌口"), ALLERGY("过敏原"), GOAL("阶段目标") }
data class MemoryContent(val kind:MemoryKind, val detail:String, val throughDay:String?=null) {
    fun active(day:LocalDate) = throughDay==null || throughDay>=day.toString()
}
data class DietMemory(val id:String,val revision:Long,val content:MemoryContent)
data class MemoryChange(val baseRevision:Long,val content:MemoryContent,val confirmed:Boolean,val allergyConfirmed:Boolean)

internal data class MemoryReading(val proposal:MemoryContent?=null,val message:String="",val temporary:Boolean=false)
internal object MemoryPhrases {
    private val temporary=Regex("这顿|这餐|今天|今晚|中午|现在想")
    private val allergy=Regex("(?:我)?对([\\p{IsHan}A-Za-z]{1,16})过敏")
    private val dislike=Regex("(?:我)?(?:一直|平时|长期|以后)?(?:不喜欢吃|不爱吃|不吃|忌口)(.{1,24})")
    private val like=Regex("(?:我)?(?:一直|平时|长期|以后)?(?:喜欢吃|爱吃|喜欢喝|喜欢)(.{1,24})")
    fun interpret(input:String,day:LocalDate):MemoryReading {
        val text=input.trim().trimEnd('。','！','!').replace(" ","")
        if(text.contains("过敏")) {
            val allergen=allergy.matchEntire(text)?.groupValues?.get(1)
            if(allergen.isNullOrBlank() || listOf("不","没","可能","怀疑","是否","并非","和","或").any { it in allergen })
                return MemoryReading(message="请手动选择类型并核对具体食材，过敏信息需要单独确认。")
            return MemoryReading(MemoryContent(MemoryKind.ALLERGY,allergen))
        }
        if(temporary.containsMatchIn(text))return MemoryReading(message="这句话只涉及本餐。可以带到今天页，再确认是否采用。",temporary=true)
        val cutoff=when {
            text.startsWith("这周")->day.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY))
            text.startsWith("接下来7天") || text.startsWith("接下来七天")->day.plusDays(6)
            else->null
        }
        val clause=text.removePrefix("这周").removePrefix("接下来7天").removePrefix("接下来七天")
        if(clause.any { it in "，,。;；?!？" }) return MemoryReading(message="请一次核对一个想法，或手动填写。")
        for((pattern,kind) in listOf(dislike to MemoryKind.AVOID,like to MemoryKind.LIKE)) {
            val value=pattern.matchEntire(clause)?.groupValues?.get(1) ?: continue
            if(listOf("但是","而且","不喜欢","不吃","除了").any { it in value })break
            return MemoryReading(MemoryContent(kind,value,cutoff?.toString()))
        }
        if(cutoff!=null && clause.length in 2..40 && listOf("多吃","少吃","想","希望").any(clause::startsWith))
            return MemoryReading(MemoryContent(MemoryKind.GOAL,clause,cutoff.toString()))
        return MemoryReading(message="这句话的类型或期限还不确定，可以手动填写后确认。")
    }
}
