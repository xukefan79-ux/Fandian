package com.fandian.mobile

import java.io.Serializable

internal enum class ProfileSlot(val label:String, val question:String) {
    AGE("年龄","你今年多少岁？"),
    HEIGHT("身高","你的身高是多少厘米？"),
    WEIGHT("当前体重","你现在的体重是多少千克？"),
    SEX("公式性别参数","能量估算公式使用哪个性别参数？可以回答男或女。"),
    ACTIVITY("日常活动量","日常活动量是较少、轻度、中等还是较高？")
}

internal data class ProfileFact(val slot:ProfileSlot,val value:String,val quote:String):Serializable {
    fun display():String = when(slot) {
        ProfileSlot.AGE -> "$value 岁"
        ProfileSlot.HEIGHT -> "$value 厘米"
        ProfileSlot.WEIGHT -> "$value 千克"
        ProfileSlot.SEX -> EquationSex.valueOf(value).title
        ProfileSlot.ACTIVITY -> ActivityLevel.valueOf(value).title
    }
}
internal data class ProfileQuote(val field:String,val quote:String)
internal data class ProfileReading(val facts:List<ProfileFact>,val ambiguous:Set<ProfileSlot>)

internal object ProfileConversation {
    private const val digits="零一二三四五六七八九"
    private const val number="([0-9]+(?:\\.[0-9]+)?|[零〇一二两三四五六七八九十百点]+)"
    private val age=Regex("${number}\\s*岁")
    private val height=Regex("${number}\\s*(厘米|公分|cm|米|m)(?![a-z])",RegexOption.IGNORE_CASE)
    private val weight=Regex("${number}\\s*(公斤|千克|kg|斤)(?![a-z])",RegexOption.IGNORE_CASE)
    private val shortHeight=Regex("([一二12])米([零一二三四五六七八九0-9]{1,2})(?![零一二三四五六七八九十0-9])")
    private val other=Regex("室友|舍友|同学|朋友|家人|哥哥|弟弟|姐姐|妹妹|爸爸|妈妈|我爸|我妈|同桌|别人|同事|对象|(?<!其)[他她]")
    private val uncertain=Regex("希望|目标|想.{0,3}到|以前|原来|过去|曾经|不是|没有|不知道|不确定|不到|超过|低于|高于|大于|小于|负数|[-−]\\s*[0-9]|不想|不方便|记不清|可能|如果|假如|听说|应该|[吗么？?]|[0-9一二三四五六七八九十]\\s*[-~～至到]\\s*[0-9一二三四五六七八九十]")
    private val sex=Regex("(?:^|我是|我|性别(?:是|为)?|参数(?:是|为)?)([男女])(?:生|性|士|孩)?(?:$|[0-9，,。 ])")
    private val level=Regex("较少|轻度|中等|较高")
    private val split=Regex("[，,。；;！!、\\n]+")
    private val bare=Regex(number)

    private fun numeric(text:String):Double? {
        text.toDoubleOrNull()?.let { return it }
        val word=text.replace('两','二').replace('〇','零')
        val point=word.indexOf('点')
        if(point>=0){
            val fraction=word.substring(point+1)
            if(fraction.isEmpty() || fraction.any { it !in digits })return null
            return numeric(word.substring(0,point))?.plus(("0."+fraction.map { digits.indexOf(it) }.joinToString("")).toDouble())
        }
        if(word.isNotEmpty() && word.all { it in digits })return word.map { digits.indexOf(it) }.joinToString("").toDoubleOrNull()
        if(!Regex("(?:[一二三四五六七八九]百(?:零[一二三四五六七八九]|[一二三四五六七八九]十[一二三四五六七八九]?)?|[一二三四五六七八九]?十[一二三四五六七八九]?)").matches(word))return null
        var sum=0
        var digit=0
        for(c in word) when(c) {
            '百','十' -> { sum+=(if(digit==0)1 else digit)*(if(c=='百')100 else 10);digit=0 }
            else -> digit=digits.indexOf(c)
        }
        return (sum+digit).toDouble()
    }

    private fun numberFact(slot:ProfileSlot,n:Double?,quote:String):ProfileFact? {
        if(n==null || !n.isFinite())return null
        val valid=when(slot) {
            ProfileSlot.AGE -> n in 19.0..100.0 && n==n.toInt().toDouble()
            ProfileSlot.HEIGHT -> n in 120.0..230.0
            ProfileSlot.WEIGHT -> n in 35.0..250.0
            else -> false
        }
        if(!valid)return null
        val value=java.math.BigDecimal.valueOf(n).setScale(3,java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
        return ProfileFact(slot,value,quote)
    }

    fun read(raw:String, expected:ProfileSlot?, proposed:List<ProfileQuote> = emptyList()):ProfileReading {
        val possibilities=mutableListOf<ProfileFact>()
        var own=true
        for(original in raw.split(split).map(String::trim).filter(String::isNotEmpty)) {
            if(other.containsMatchIn(original)){own=false;continue}
            if(original.startsWith("我") || original.startsWith("本人"))own=true
            if(!own || uncertain.containsMatchIn(original))continue
            fun add(slot:ProfileSlot,n:Double?,quote:String) { numberFact(slot,n,quote)?.let(possibilities::add) }
            for(m in age.findAll(original))add(ProfileSlot.AGE,numeric(m.groupValues[1]),m.value)
            val compact=shortHeight.find(original)
            if(compact!=null) {
                val metres=numeric(compact.groupValues[1])
                val fraction=numeric(compact.groupValues[2])
                if(metres!=null && fraction!=null)add(ProfileSlot.HEIGHT,metres*100+fraction*(if(compact.groupValues[2].length==1)10 else 1),compact.value)
            }
            for(m in height.findAll(original)) {
                if(compact!=null && m.range.first in compact.range)continue
                val n=numeric(m.groupValues[1])
                add(ProfileSlot.HEIGHT,n?.times(if(m.groupValues[2].lowercase() in setOf("米","m"))100 else 1),m.value)
            }
            if(!Regex("举重|负重|哑铃|杠铃|背包|行李|食材|买了|净含量").containsMatchIn(original)) for(m in weight.findAll(original))
                add(ProfileSlot.WEIGHT,numeric(m.groupValues[1])?.div(if(m.groupValues[2]=="斤")2 else 1),m.value)
            sex.find(original)?.let {
                possibilities+=ProfileFact(ProfileSlot.SEX,if(it.groupValues[1]=="男")"MALE" else "FEMALE",it.value.trim())
            }
            if("活动" in original || level.matches(original)) {
                level.findAll(original).forEach { m->
                    possibilities+=ProfileFact(ProfileSlot.ACTIVITY,ActivityLevel.values().single { it.title==m.value }.name,m.value)
                }
            }
            if(expected!=null && bare.matches(original))add(expected,numeric(original),original)
            // A model can locate an unusual expression. Accept an implicit unit only beside
            // a field label in the speaker's original clause, never from the generated text.
            for(proposal in proposed) {
                val quote=proposal.quote.trim()
                if(quote.isBlank() || !original.contains(quote))continue
                val (slot,label)=when(proposal.field) {
                    "age"->ProfileSlot.AGE to "(?:年龄|今年)"
                    "heightCm"->ProfileSlot.HEIGHT to "(?:身高|个头|净身高)"
                    "weightKg"->ProfileSlot.WEIGHT to "(?:体重|本人净重)"
                    else->continue
                }
                val m=Regex(label+"(?:是|为|有|大约|大概|差不多)?\\s*"+number+"$").find(original) ?: continue
                if(!quote.contains(m.groupValues[1]) || (slot==ProfileSlot.WEIGHT && expected!=ProfileSlot.WEIGHT))continue
                add(slot,numeric(m.groupValues[1]),m.value)
            }
        }
        val groups=possibilities.groupBy { it.slot }
        val ambiguous=groups.filterValues { all->all.map { it.value }.distinct().size>1 }.keys
        return ProfileReading(groups.filterKeys { it !in ambiguous }.values.map { it.first() },ambiguous)
    }

    fun from(profile:Profile?):List<ProfileFact> = profile?.let { p->listOf(
        ProfileFact(ProfileSlot.AGE,p.age.toString(),""),
        ProfileFact(ProfileSlot.HEIGHT,p.heightCm.toString(),""),
        ProfileFact(ProfileSlot.WEIGHT,p.weightKg.toString(),""),
        ProfileFact(ProfileSlot.SEX,p.sex.name,""),ProfileFact(ProfileSlot.ACTIVITY,p.activity.name,"")) } ?: emptyList()

    fun profile(facts:List<ProfileFact>):Profile? {
        val f=facts.associate { it.slot to it.value }
        if(f.size!=ProfileSlot.values().size)return null
        return Profile(f.getValue(ProfileSlot.AGE).toInt(),f.getValue(ProfileSlot.HEIGHT).toDouble(),
            f.getValue(ProfileSlot.WEIGHT).toDouble(),EquationSex.valueOf(f.getValue(ProfileSlot.SEX)),
            ActivityLevel.valueOf(f.getValue(ProfileSlot.ACTIVITY))).takeIf { it.isValid() }
    }
}
