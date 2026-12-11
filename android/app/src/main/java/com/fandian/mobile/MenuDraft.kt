package com.fandian.mobile

import java.text.Normalizer
import java.time.LocalDate

enum class MenuOrigin(val title:String) {
    ON_SITE("现场菜单"), SCREENSHOT("菜单截图"), TEXT_MENU("文字菜单"), RECEIPT("消费凭证")
}

data class MenuSource(val spec:String,val origin:String,val observedOn:String) {
    val observation:String get() {
        val label=MenuOrigin.values().firstOrNull { it.name==origin }?.title ?: "用户录入"
        return "$label · $observedOn 核对"
    }
    val display get()="$spec · $observation"
}
data class MenuItem(val name:String,val spec:String,val kind:FoodGroup,val priceCents:Int)
data class MenuRequest(val expectedUpdatedAt:Long,val origin:String,val observedOn:String,val items:List<MenuItem>)
data class MenuDraftRow(val name:String,val spec:String,val kind:FoodGroup,val price:String) {
    fun itemOrNull():MenuItem? {
        val cents=yuan(price)?:return null
        if(name.isBlank() || spec.isBlank() || name.length>80 || spec.length>60)return null
        return MenuItem(name.trim(),MenuDraft.canonicalSpec(spec),kind,cents)
    }
}
data class ParsedMenu(val rows:List<MenuDraftRow>,val otherLines:Int)

internal object MenuDraft {
    private val sensitive=Regex("电话|手机|联系|收货|收餐人|地址|订单[号编]|取餐码|支付|实付|总价|总计|小计|合计|配送费|包装费|餐盒费|优惠券|满减|商家备注|骑手|收件人|1[3-9][0-9]{9}|[0-9]{10,}")
    private val ending=Regex("""(?:[¥￥]\s*|\s+|[·.…]{2,}|[,，|\t])([0-9]{1,3}(?:\.[0-9]{1,2})?)\s*(?:元)?$""")
    private val attached=Regex("""([0-9]{1,3}(?:\.[0-9]{1,2})?)\s*元$""")
    private val portion=Regex("""(?:[\s,|]*[(（]?)([0-9]+\s*(?:毫升|克|ml|g)|大份|中份|小份|标准份|大杯|中杯|小杯)[)）]?\s*$""",RegexOption.IGNORE_CASE)
    private val quantities=Regex("""[×xX*]\s*[0-9]+|(?:数量|件数)\s*[:：]?\s*[0-9]+|[0-9]+\s*[份件]\s+[¥￥0-9]""")
    fun canonicalSpec(value:String):String {
        val compact=value.trim().replace(" ","")
        val match=Regex("""([1-9][0-9]{0,3})(克|毫升|ml|g)""",RegexOption.IGNORE_CASE).matchEntire(compact) ?: return value.trim()
        return match.groupValues[1]+if(match.groupValues[2].lowercase() in setOf("g","克"))"克" else "毫升"
    }
    // Three columns support menu exports with arbitrary named specifications.
    private fun columns(line:String,separator:Char):List<String>? {
        val result=mutableListOf<String>()
        val field=StringBuilder()
        var quoted=false
        var column=0
        while(column<line.length) {
            val c=line[column++]
            when {
                c=='"' && quoted && column<line.length && line[column]=='"' -> {field.append('"');column++}
                c=='"' -> quoted=!quoted
                c==separator && !quoted -> {result+=field.toString().trim();field.setLength(0)}
                else -> field.append(c)
            }
        }
        if(quoted)return null
        result+=field.toString().trim()
        return result
    }
    fun kind(name:String)=when {
        listOf("套餐","双拼","盖浇").any(name::contains)->FoodGroup.SET
        listOf("面","粉","米线").any(name::contains)->FoodGroup.NOODLES
        listOf("饭","粥").any(name::contains)->FoodGroup.RICE
        listOf("饺","馄饨","包子").any(name::contains)->FoodGroup.DUMPLINGS
        listOf("汤","茶","奶","汁","咖啡").any(name::contains)->FoodGroup.SOUP
        else->FoodGroup.SIDE
    }
    fun parse(text:String):ParsedMenu {
        val rows=mutableListOf<MenuDraftRow>()
        var skipped=0
        for(raw in text.lineSequence().filter { it.isNotBlank() }) {
            val line=Normalizer.normalize(raw.trim(),Normalizer.Form.NFKC)
                .replace(Regex("(?<=[\\p{IsHan}]) +(?=[\\p{IsHan}])"),"")
            if(rows.size>=50 || sensitive.containsMatchIn(line) || quantities.containsMatchIn(line)){skipped++;continue}
            val separator=listOf('\t',',','|').firstOrNull { it in line }
            if(separator!=null) {
                val fields=columns(line,separator)
                if(fields!=null && fields.size==3){
                    val (name,spec,price)=fields
                    val rawPrice=price.removePrefix("¥").removeSuffix("元").trim()
                    if(name.isNotBlank() && name.length<=80 && spec.length<=60 && yuan(rawPrice)!=null){
                        rows+=MenuDraftRow(name,canonicalSpec(spec.ifBlank { "规格未注明" }),kind(name),rawPrice)
                    } else skipped++
                    continue
                }
            }
            val money=ending.find(line) ?: attached.find(line)
            if(money==null){skipped++;continue}
            val label=line.substring(0,money.range.first).trim().trimEnd(',','|','·','.').trimEnd()
            val unit=portion.find(label)
            val spec=unit?.groupValues?.get(1)?.replace(" ","") ?: "规格未注明"
            val name=(unit?.let { label.substring(0,it.range.first) } ?: label).trim().trimEnd(',','|').trimEnd()
            if(name.isBlank() || name.length>80 || name.none(Char::isLetter) || name.contains('¥')){skipped++;continue}
            rows+=MenuDraftRow(name,canonicalSpec(spec),kind(name),money.groupValues[1])
        }
        return ParsedMenu(rows,skipped)
    }
    fun validDate(value:String):Boolean=runCatching { LocalDate.parse(value).let {
        it.year>=1970 && !it.isAfter(LocalDate.now(CampusZone))
    }}.getOrDefault(false)
}
