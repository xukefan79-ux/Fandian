package com.fandian.mobile

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class GuestMealsTest {
    @Test fun acceptOnlyComparableCurrentOffers() {
        val base=Offer("测试自取","PICKUP","小份","现场",500L,1100L,1200,100,0,1000,200,10)
        val request=OfferRequest("小份",listOf(base,base.copy(platform="并列"),base.copy(platform="过期",validUntil=999),
            base.copy(platform="未知",validUntil=null),base.copy(platform="门槛",minimumCents=1300),base.copy(spec="大份")))
        val result=GuestMeals.compare(request,1000)
        assertEquals(listOf(1100,1100),result.cheapest.map { it.totalCents })
        assertEquals(result.cheapest,result.fastest)
        assertEquals(result.cheapest,result.pickup)
        assertEquals(4,result.options.count { !it.eligible })
        assertTrue(GuestMeals.compare(request.copy(spec="中份"),1000).cheapest.isEmpty())
    }

    @Test fun menuUpdateIsAtomicAndKeepsUnits() {
        val shop=GuestMeals.shop(ShopForm("样例",Mode.DINE_IN,Source.OFFLINE,"",4,null,null,null,null,null,"","",true,null))
        val day=LocalDate.now(CampusZone).toString()
        val item=MenuItem("米饭","200g",FoodGroup.RICE,500)
        val request=MenuRequest(shop.updatedAt,"ON_SITE",day,listOf(item,item.copy(spec="200ml"),item.copy(spec="-1克")))
        val saved=GuestMeals.importMenu(shop,request)
        assertEquals(listOf(200,null,null),saved.dishes.map { it.standardGrams })
        assertTrue(runCatching { GuestMeals.importMenu(saved,request) }.isFailure)
        val update=request.copy(expectedUpdatedAt=saved.updatedAt,items=listOf(item.copy(priceCents=650)))
        val updated=GuestMeals.importMenu(saved,update)
        assertEquals(saved.dishes.map { it.id },updated.dishes.map { it.id })
        assertTrue(runCatching { GuestMeals.importMenu(updated,update.copy(expectedUpdatedAt=updated.updatedAt,
            items=listOf(item,item.copy(spec="200克")))) }.isFailure)
        assertEquals(650,updated.dishes.first().priceCents)
    }

    @Test fun adultProfileAndMissingInputs() {
        val person=Profile(20,165.0,60.0,EquationSex.FEMALE,ActivityLevel.LOW)
        assertEquals(Targets(1370,2253,48,32),GuestMeals.targets(person))
        assertNull(GuestMeals.targets(null))
        assertNull(GuestMeals.targets(person.copy(age=12)))
    }
}
