package com.fandian.mobile
import org.junit.Assert.*
import org.junit.Test

class MenuDraftTest {
    @Test fun ignoreOrderDetailsAndSeparateSpecifications() {
        val result=MenuDraft.parse("番 茄 米 饭 300g ￥12.50\n牛肉面 大份 16元\n配送费 2.00元\n合计 30.50元\n手机号 13800000000\n酸奶 x2 ￥18.00")
        assertEquals(4,result.otherLines)
        assertEquals(listOf(MenuItem("番茄米饭","300克",FoodGroup.RICE,1250),MenuItem("牛肉面","大份",FoodGroup.NOODLES,1600)),result.rows.map { it.itemOrNull() })
    }
    @Test fun csvSpecificationsAndUnknownPortion() {
        val result=MenuDraft.parse("菜名,规格,单价\n\"土豆,鸡肉\",单人套餐,19.90\n果汁\t300ml\t6.00\n紫菜汤 2元")
        assertEquals(1,result.otherLines)
        assertEquals("土豆,鸡肉",result.rows.first().name)
        assertEquals(listOf("单人套餐","300毫升","规格未注明"),result.rows.map { it.spec })
    }
}
