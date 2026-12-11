package com.fandian.mobile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RecommendationTest {
    private fun shop(id: Long, mode: Mode = Mode.DINE_IN, walk: Int = 4, fee: Int = 200, min: Int = 900) = Shop(
        id,"测试餐厅 $id",mode,if(mode==Mode.DINE_IN) Source.OFFLINE else Source.DELIVERY,"测试地址",
        walk,25,fee,min,null,null,"","",true,null,null,null,1,
        listOf(Dish(id,id,"测试饭",FoodGroup.RICE,1000,180,360.0,null,null,null,null,"香菜","",true))
    )

    private fun meal(id: Long, shop: Long) = Meal(id,1,"test-$id",id,MealType.LUNCH,Mode.DINE_IN,
        shop,"测试餐厅",Source.OFFLINE,shop,"测试饭",1000,0,1000,180,360.0,null,null,null,null,"USER_CONFIRMED","")

    @Test
    fun twoVisitsToSameStoreDemoteIt() {
        val shops=(1L..4L).map { shop(it) }
        assertEquals(listOf(1L,2L,3L),Recommendation.recommend(shops,Mode.DINE_IN,Settings(),emptyList(),null).map { it.shop.id })
        assertEquals(listOf(2L,3L,4L),Recommendation.recommend(shops,Mode.DINE_IN,Settings(),
            listOf(meal(2,1),meal(1,1)),null).map { it.shop.id })
    }

    @Test
    fun diningModeWalkAndAvoidAreRespected() {
        assertEquals(listOf(1L),Recommendation.recommend(listOf(shop(1),shop(2,walk=11),shop(3,Mode.DELIVERY)),
            Mode.DINE_IN,Settings(),emptyList(),null).map { it.shop.id })
        assertTrue(Recommendation.recommend(listOf(shop(1)),Mode.DINE_IN,Settings(avoid=listOf("香菜")),emptyList(),null).isEmpty())
    }

    @Test fun rememberedLikesFavorMatchesWhileAllergiesNeedIngredients() {
        val cheap=shop(1)
        val other=shop(2)
        val missing=shop(3)
        val tomato=other.copy(dishes=other.dishes.map { it.copy(name="番茄饭",priceCents=1400) })
        val unknown=missing.copy(dishes=missing.dishes.map { it.copy(ingredients="") })
        val memories=listOf(MemoryContent(MemoryKind.LIKE,"番茄"),MemoryContent(MemoryKind.ALLERGY,"花生"))
        val choices=Recommendation.options(listOf(cheap,tomato,unknown),Mode.DINE_IN,Settings(avoid=listOf("花生")),emptyList(),
            null,remembered=memories)
        assertEquals(listOf(2L,1L),choices.map { it.shop.id })
        assertEquals("符合你记下的喜好",choices.first().reason)
    }

    @Test
    fun deliveryIncludesFeeAndMinimum() {
        val choices=listOf(shop(1,Mode.DELIVERY),shop(2,Mode.DELIVERY,fee=700),shop(3,Mode.DELIVERY,min=2000))
        assertEquals(listOf(1L),Recommendation.recommend(choices,Mode.DELIVERY,Settings(budgetCents=1250),emptyList(),null)
            .map { it.shop.id })
    }
}
