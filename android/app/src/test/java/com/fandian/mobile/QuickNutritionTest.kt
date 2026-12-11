package com.fandian.mobile

import com.google.gson.Gson
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.time.LocalDate

class QuickNutritionTest {
    private val catalog=FoodCatalog(Gson().fromJson(File("src/main/assets/food/catalog.json").readText(),
        Array<FoodRef>::class.java).toList())
    @Test fun catalogAliasesAndRealNutrients() {
        assertEquals(71,catalog.foods.size)
        assertEquals(71,catalog.foods.map { it.name }.distinct().size)
        assertEquals("米饭",catalog.match(" 白米饭 ")?.name)
        assertNull(catalog.match("不能猜的菜"))
        assertTrue(catalog.match("牛奶")!!.drink)
        assertEquals(260.0,catalog.estimate(catalog.match("米饭")!!,200).kcal,0.01)
        assertEquals(0.0,catalog.estimate(catalog.match("水")!!,300).kcal,0.01)
    }
    @Test fun latteMilkDisplacesCoffeeSugarAndOilAreAdditive() {
        val latte=catalog.estimate(catalog.match("拿铁")!!,300,225,10)
        assertEquals(0.75 + 137.25 + 38.7,latte.kcal,0.02)
        assertEquals(2.69,catalog.estimate(catalog.match("米饭")!!,100,oil=10).protein,0.01)
        assertEquals(218.4,catalog.estimate(catalog.match("米饭")!!,100,oil=10).kcal,0.01)
        assertThrows(IllegalArgumentException::class.java) { catalog.estimate(catalog.match("拿铁")!!,100,101) }
        assertThrows(IllegalArgumentException::class.java) { catalog.estimate(catalog.match("米饭")!!,0) }
    }
    @Test fun mergeDoesNotChangeCloudDataOrDoubleCount() {
        val date=LocalDate.of(2026,12,11)
        fun meal(days:Long,energy:Double?)=DeviceMeal(newId(),date.minusDays(days).atStartOfDay(CampusZone).toInstant().toEpochMilli(),
            "测试",100,false,"加餐",200,energy,null,null,null,null,"","",false)
        val old=IntakeRange(1,1500,320.0)
        val stats=Statistics(7,date.toString(),"2026-12-07",3500,true,old,old,old,null)
        val state=MealState(snapshot=Snapshot(settings=Settings(dailyBudgetCents=5000),week=stats,month=stats),
            deviceMeals=listOf(meal(0,100.0),meal(0,null),meal(4,80.0),meal(6,20.0),meal(8,40.0)))
        val result=state.combinedStats(7,date)!!
        assertEquals(3,result.today.mealCount)
        assertEquals(420.0,result.today.kcal,0.01)
        assertEquals(1,result.today.unknownKcal)
        assertEquals(3100,result.todayRemainingBudgetCents)
        assertEquals(4,result.week.mealCount)
        assertEquals(5,result.period.mealCount)
        assertEquals(6,state.combinedStats(30,date)!!.period.mealCount)
        assertEquals(result,state.combinedStats(7,date))
        assertEquals(old,state.snapshot.week!!.today)
        assertEquals(0,state.combinedStats(7,date.plusDays(1))!!.today.mealCount)
    }
    @Test fun weighedReferencesExcludeOtherCategoriesAndDrinks() {
        val food=catalog.match("米饭")!!
        fun row(amount:Int,area:Double)=DeviceMeal(newId(),10L,"米饭",amount,false,"午餐",null,null,null,null,null,null,
            "","",true,PlateReading(area,0x00322311,5.0))
        val rows=listOf(row(100,0.2),row(200,0.6),row(800,0.4).copy(weighedPlate=null))
        val plate=PlateReading(0.4,0x00322311,5.0)
        assertEquals(150,calibratedGrams(plate,food,catalog,rows))
        assertNull(calibratedGrams(plate,catalog.match("鸡蛋")!!,catalog,rows))
        assertNull(calibratedGrams(plate,catalog.match("拿铁")!!,catalog,rows))
    }
    @Test fun reviewMustBeCompleteAndAdjustable() {
        val review=VisionReview("鸡肉饭",false,240,350.0,21.0,46.0,9.0,1.2,"请核对饭量")
        assertEquals(175.0,VisionReview.parse(review.json())!!.at(120).kcal,0.01)
        assertNull(VisionReview.parse("{}"))
        assertNull(VisionReview.parse(review.copy(amount=0).json()))
        assertNull(VisionReview.parse(review.copy(kcal=9000.0).json()))
        assertNull(VisionReview.parse(review.copy(carbs=-1.0).json()))
    }
    @Test fun mixedUnitsAndIncompleteMacros() {
        val rice=MealPart("米饭",213,"g",50)
        val juice=MealPart("自配饮品",200,"ml",50,80.5)
        val estimated=catalog.trayTotals(listOf(rice,juice))
        assertEquals(178.7,estimated.kcal!!,.001)
        assertNull(estimated.macros)
        val unknown=catalog.trayTotals(listOf(rice,juice.copy(labelKcal=null)))
        assertEquals(138.45,unknown.knownEnergy,.001)
        assertEquals(1,unknown.missingEnergy)
        assertNull(unknown.kcal)
        assertNull(catalog.trayTotals(emptyList()).kcal)
        assertEquals(35.0,catalog.match("胡萝卜")!!.kcal,.001)
    }
    @Test fun separateWholePhotoAndCropMeasurements() {
        val rice=catalog.match("米饭")!!
        val reading=PlateReading(.4,0x00322311,5.0)
        val history=listOf(DeviceMeal("tray",0L,"整餐",1,false,"午餐",null,null,null,null,null,null,"","",true,
            weighedItems=listOf(WeighedItem("米饭",213,reading,"object-45"))))
        assertNull(calibratedGrams(reading,rice,catalog,history))
        assertNull(calibratedGrams(reading,rice,catalog,history,"point"))
        assertEquals(213,calibratedGrams(reading,rice,catalog,history,"object-45"))
    }
}
