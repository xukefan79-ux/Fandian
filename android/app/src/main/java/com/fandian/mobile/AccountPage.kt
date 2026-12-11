package com.fandian.mobile

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

@Composable
fun AccountPage(view:MealState,profile:()->Unit,preferences:()->Unit,shops:()->Unit,memories:()->Unit,rooms:()->Unit,logout:()->Unit){
    val c=MaterialTheme.colorScheme
    val settings=view.snapshot.settings
    val target=view.targets
    var confirming by rememberSaveable { mutableStateOf(false) }
    var privacy by rememberSaveable { mutableStateOf(false) }
    val number=view.session?.studentNo.orEmpty()
    val budget=if(settings.budgetCents>0)"单餐 ${price(settings.budgetCents)}" else "单餐不限"
    ScreenColumn {
        PageHeading("我的")
        Surface(modifier=Modifier.fillMaxWidth(),shape=MaterialTheme.shapes.large,color=c.primaryContainer){
            Column(Modifier.padding(18.dp),verticalArrangement=Arrangement.spacedBy(14.dp)){
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
                    Icon(Icons.Outlined.AccountCircle,null,Modifier.size(44.dp),tint=c.primary)
                    Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(3.dp)){
                        Text(if(view.guest)"本机游客" else "学号  ${number.takeLast(4).padStart(number.length,'•')}",style=MaterialTheme.typography.titleMedium)
                        QuietText(CAMPUS)
                    }
                }
                HorizontalDivider(color=c.primary.copy(.18f))
                if(target!=null) {
                    Text("每日摄入参考",style=MaterialTheme.typography.labelLarge)
                    NumberText("${target.dailyKcal} 千卡",27,c.onPrimaryContainer)
                    Muted("蛋白质 ${target.proteinG} 克   ·   膳食纤维 ${target.fiberG} 克")
                }else Muted("填写营养档案后，这里会显示当天的摄入参考。")
            }
        }
        SectionTitle("用餐设置")
        Surface(Modifier.fillMaxWidth(),shape=MaterialTheme.shapes.large,color=c.surface){
            Column(Modifier.padding(4.dp)){
                ListAction(Icons.Outlined.MonitorHeart,"营养档案","身高、体重和活动量",Modifier.testTag("nutrition-settings"),action=profile)
                ListAction(Icons.Outlined.Bookmarks,"饮食记忆","喜好、忌口、过敏原和阶段目标",Modifier.testTag("my-memories"),action=memories)
                ListAction(Icons.Outlined.Tune,"推荐条件与预算","$budget · ${settings.preference.ifBlank { "口味不限" }}",
                    Modifier.testTag("food-settings"),warm=true,action=preferences)
                ListAction(Icons.Outlined.Storefront,"我的店铺","已添加 ${view.snapshot.shops.size} 家 · 管理菜单和价格",
                    Modifier.testTag("my-stores"),action=shops)
            }
        }
        if(!view.guest) {
            SectionTitle("和同学一起")
            ListAction(Icons.Outlined.Groups,"选餐房间","提名想吃的菜，一起投票",Modifier.testTag("my-rooms"),action=rooms)
        }
        SectionTitle("账号与数据")
        Surface(Modifier.fillMaxWidth(),shape=MaterialTheme.shapes.large,color=c.surface){
            Column(Modifier.padding(4.dp)){
                ListAction(Icons.Outlined.Shield,"记录存在哪里",if(view.guest)"游客资料、照片和切换账号" else "本机日记、云端记录和照片复核",
                    Modifier.testTag("data-location")){privacy=true}
                TextButton({confirming=true},enabled=!view.busy&&!view.needsNetwork,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp).testTag("leave-space")){
                    Text(if(view.guest)"切换到账号登录" else "退出登录")
                }
            }
        }
        QuietText("这顿吃啥  ${BuildConfig.VERSION_NAME}",Modifier.align(Alignment.CenterHorizontally))
        Spacer(Modifier.height(16.dp))
    }
    if(privacy)AlertDialog(onDismissRequest={privacy=false},title={Text("记录存在哪里")},text={
        Column(verticalArrangement=Arrangement.spacedBy(10.dp),modifier=Modifier.verticalScroll(rememberScrollState())){
            if(view.guest) {
                Text("游客的店铺、营养档案、日记和照片只保存在这台设备。切换账号后，返回游客入口仍可查看。卸载应用会清除这份资料。")
            } else {
            Text("仅本机",style=MaterialTheme.typography.titleMedium)
            Text("拍照识别和手动记录默认保存在本机。可在支持同步的服务器上，从记录详情确认上传营养与份量。照片仍保存在手机。")
            Text("云端日记",style=MaterialTheme.typography.titleMedium)
            Text("从店铺菜单保存的餐食、照片及档案会上传。课程服务器使用未加密的 HTTP，请只用测试资料。")
            Text("照片复核",style=MaterialTheme.typography.titleMedium)
            Text("手机默认离线识别。通过 USB 连接已配置的电脑后，只有点「发送并估算」才会将本次餐图和补充文字发给 OpenAI。")
            }
        }
    },confirmButton={TextButton({privacy=false}){Text("知道了")}})
    if(confirming)AlertDialog(onDismissRequest={confirming=false},title={Text(if(view.guest)"切换到账号登录？" else "退出登录？")},
        text={Text(if(view.guest)"游客资料保存在本机。再次点免登录入口可以继续使用。" else "下次需要联网登录。同一账号的本机日记会保留。")},
        confirmButton={TextButton({confirming=false;logout()}){Text(if(view.guest)"去登录" else "退出登录")}},
        dismissButton={TextButton({confirming=false}){Text("取消")}})
}
