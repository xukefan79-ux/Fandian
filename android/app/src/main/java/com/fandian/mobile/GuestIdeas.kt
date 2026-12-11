package com.fandian.mobile

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

private data class MealIdea(val name:String,val ingredients:List<String>)

private val breakfastIdeas=listOf(
    MealIdea("燕麦粥配鸡蛋和苹果",listOf("燕麦粥","鸡蛋","苹果")),
    MealIdea("红薯配酸奶和香蕉",listOf("红薯","原味酸奶","香蕉"))
)
private val mainIdeas=listOf(
    MealIdea("鸡肉蔬菜配米饭",listOf("鸡肉炒蔬菜","米饭")),
    MealIdea("番茄鸡蛋面",listOf("面条","番茄","鸡蛋")),
    MealIdea("豆腐西兰花配米饭",listOf("豆腐","西兰花","米饭"))
)

@Composable
internal fun GuestIdeas(meal:MealType,settings:Settings,likes:List<String>,addShop:()->Unit) {
    val context=LocalContext.current
    val catalog=remember(context){FoodAssets.catalog(context)}
    val ideas=remember(meal,settings.preference,settings.avoid,likes) {
        val ordered=if(meal==MealType.BREAKFAST) breakfastIdeas+mainIdeas else mainIdeas+breakfastIdeas
        ordered.filter { idea ->
            val description=idea.name+idea.ingredients.joinToString()
            (settings.preference.isBlank() || description.contains(settings.preference,true)) &&
                settings.avoid.none { description.contains(it,true) }
        }.sortedByDescending { idea -> likes.any { idea.name.contains(it,true) || idea.ingredients.any { part->part.contains(it,true) } } }
    }
    var index by rememberSaveable(meal,settings.preference,settings.avoid,likes){mutableIntStateOf(0)}
    if(ideas.isEmpty()) {
        EmptyCard("暂无符合条件的搭配","添加自己常去的店和菜品，可以按实际菜单推荐。","添加店铺",addShop)
        return
    }
    val idea=ideas[index.mod(ideas.size)]
    val foods=idea.ingredients.mapNotNull(catalog::match)
    SectionTitle("这顿的搭配灵感") {
        if(ideas.size>1) TextButton({index=(index+1)%ideas.size},modifier=Modifier.testTag("change-idea")) { Text("换一份") }
    }
    Surface(color=MaterialTheme.colorScheme.surface,shape=MaterialTheme.shapes.large,modifier=Modifier.fillMaxWidth().testTag("guest-idea")) {
        Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(7.dp)) {
            Text(idea.name,style=MaterialTheme.typography.titleLarge)
            QuietText(foods.joinToString(" · "){it.name+" "+it.portion+it.unit})
            val energy=foods.sumOf { catalog.estimate(it,it.portion).kcal }.roundToInt()
            Text("参考 ${energy} 千卡",style=MaterialTheme.typography.titleMedium,color=MaterialTheme.colorScheme.primary)
            QuietText("根据本机食物库搭配。实际供应和售价以店内菜单为准。")
            TextButton(addShop,modifier=Modifier.align(Alignment.End).testTag("idea-add-shop")) { Text("加入我常吃的店") }
        }
    }
}
