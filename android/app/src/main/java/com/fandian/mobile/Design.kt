package com.fandian.mobile

import android.graphics.Bitmap
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.RestaurantMenu
import androidx.compose.material.icons.outlined.SpaceDashboard
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val warmLight = lightColorScheme(
    primary = Color(0xFF186344), onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE0F1E5), onPrimaryContainer = Color(0xFF154F36),
    secondary = Color(0xFF864517), secondaryContainer = Color(0xFFFFEDD9),
    onSecondaryContainer = Color(0xFF503410),
    background = Color(0xFFF6F7F2), onBackground = Color(0xFF172920),
    surface = Color(0xFFFFFFFF), onSurface = Color(0xFF172920),
    surfaceVariant = Color(0xFFE9EEE8), onSurfaceVariant = Color(0xFF52645A),
    outline = Color(0xFF728177), outlineVariant = Color(0xFFE2E8E0),
    error = Color(0xFFA63C35), errorContainer = Color(0xFFFFDAD6), onErrorContainer = Color(0xFF641C1B)
)

private val warmDark = darkColorScheme(
    primary = Color(0xFFA6D4B4), onPrimary = Color(0xFF153B28),
    primaryContainer = Color(0xFF2C4838), onPrimaryContainer = Color(0xFFDBEFCF),
    secondary = Color(0xFFECC488), secondaryContainer = Color(0xFF574322),
    onSecondaryContainer = Color(0xFFFFE4B9),
    background = Color(0xFF171D19), onBackground = Color(0xFFE9EEE3),
    surface = Color(0xFF202922), onSurface = Color(0xFFE9EEE3),
    surfaceVariant = Color(0xFF2B372E), onSurfaceVariant = Color(0xFFC0CBBE),
    outline = Color(0xFFA0AB9E), outlineVariant = Color(0xFF435248),
    error = Color(0xFFFFB4AB), errorContainer = Color(0xFF752724), onErrorContainer = Color(0xFFFFDAD6)
)

private val appTypography = Typography(
    headlineLarge = TextStyle(fontSize = 29.sp, lineHeight = 37.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.8).sp),
    headlineMedium = TextStyle(fontSize = 23.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold),
    titleLarge = TextStyle(fontSize = 20.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold),
    titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 23.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 21.sp),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 18.sp),
    labelLarge = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = TextStyle(fontSize = 12.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium)
)

@Composable
fun FandianTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) warmDark else warmLight,
        typography = appTypography,
        shapes = Shapes(
            small = RoundedCornerShape(10.dp), medium = RoundedCornerShape(16.dp),
            large = RoundedCornerShape(22.dp), extraLarge = RoundedCornerShape(30.dp)
        ),
        content = content
    )
}

enum class Destination(val title: String, val icon: ImageVector) {
    TODAY("今天", Icons.Outlined.Home),
    MENU("找吃的", Icons.Outlined.Explore),
    PHOTO("记餐", Icons.Outlined.Add),
    DIARY("日记", Icons.AutoMirrored.Outlined.ReceiptLong),
    ME("我的", Icons.Outlined.PersonOutline)
}

// Inspired by the Apache-2.0 Jetsnack navigation shell. The middle action opens
// a modal composer and never claims tab selection or replaces a screen.
@Composable
fun MealNavigation(current:Destination, navigate:(Destination)->Unit) {
    val c=MaterialTheme.colorScheme
    Surface(color=c.surface,shadowElevation=4.dp) {
        Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal=5.dp,vertical=5.dp)
            .selectableGroup(),verticalAlignment=Alignment.CenterVertically) {
            Destination.values().forEach { dest ->
                val isAction=dest==Destination.PHOTO
                val selected=!isAction && current==dest
                val action={ navigate(dest) }
                val tint=if(selected || isAction)c.primary else c.onSurfaceVariant
                val click=if(isAction) Modifier.clickable(role=Role.Button,onClick=action)
                    else Modifier.selectable(selected,role=Role.Tab,onClick=action)
                Column(Modifier.weight(1f).clip(MaterialTheme.shapes.medium).then(click)
                    .heightIn(min=59.dp).testTag("nav-${dest.name}").padding(vertical=2.dp),
                    horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center) {
                    val shape=if(isAction)c.primary else if(selected)c.primaryContainer else Color.Transparent
                    Box(Modifier.size(if(isAction)46.dp else 48.dp, if(isAction)36.dp else 30.dp)
                        .clip(CircleShape).background(shape),contentAlignment=Alignment.Center) {
                        Icon(dest.icon,null,Modifier.size(if(isAction)26.dp else 23.dp),tint=if(isAction)c.onPrimary else tint)
                    }
                    Spacer(Modifier.height(3.dp))
                    Text(dest.title,style=MaterialTheme.typography.labelMedium,color=tint,textAlign=TextAlign.Center,
                        fontWeight=if(selected || isAction) FontWeight.Bold else FontWeight.Medium)
                }
            }
        }
    }
}

@Composable
fun PageHeading(title:String,action:(@Composable ()->Unit)?=null) {
    Row(Modifier.fillMaxWidth().padding(top=8.dp).heightIn(min=48.dp),
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        Text(title,Modifier.weight(1f).semantics { heading() },style=MaterialTheme.typography.headlineLarge)
        action?.invoke()
    }
}

@Composable
fun Muted(text:String,modifier:Modifier=Modifier) {
    Text(text,modifier,style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
fun Panel(modifier:Modifier=Modifier, content:@Composable ColumnScope.()->Unit) {
    Surface(modifier.fillMaxWidth(),shape=MaterialTheme.shapes.large,color=MaterialTheme.colorScheme.surface) {
        Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp),content=content)
    }
}

@Composable
fun Capsule(text:String, warm:Boolean=false) {
    val scheme=MaterialTheme.colorScheme
    Text(text,Modifier.clip(RoundedCornerShape(8.dp)).background(if(warm)scheme.secondaryContainer else scheme.primaryContainer)
        .padding(horizontal=8.dp,vertical=4.dp),color=if(warm)scheme.onSecondaryContainer else scheme.onPrimaryContainer,
        style=MaterialTheme.typography.labelMedium)
}

@Composable
fun Chevron() {
    Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight,null,Modifier.size(22.dp),tint=MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
fun SwitchBar(labels:List<String>, index:Int, modifier:Modifier=Modifier, tag:(Int)->String={labels[it]},
              onSelect:(Int)->Unit) {
    val c=MaterialTheme.colorScheme
    Row(modifier.clip(RoundedCornerShape(18.dp)).background(c.surfaceVariant).padding(4.dp).selectableGroup(),
        horizontalArrangement=Arrangement.spacedBy(4.dp),verticalAlignment=Alignment.CenterVertically) {
        labels.forEachIndexed { i, name ->
            val selected=i==index
            Box(Modifier.weight(1f).clip(RoundedCornerShape(14.dp))
                .background(if(selected)c.surface else Color.Transparent)
                .selectable(selected,role=Role.Tab,onClick={onSelect(i)}).testTag(tag(i))
                .heightIn(min=48.dp).padding(vertical=7.dp,horizontal=4.dp),contentAlignment=Alignment.Center) {
                Text(name,textAlign=TextAlign.Center,color=if(selected)c.primary else c.onSurfaceVariant,
                    fontWeight=if(selected)FontWeight.Bold else FontWeight.Medium,style=MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
fun ListAction(icon:ImageVector,title:String,subtitle:String,modifier:Modifier=Modifier,warm:Boolean=false,action:()->Unit) {
    val c=MaterialTheme.colorScheme
    Row(modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).clickable(role=Role.Button,onClick=action)
        .padding(vertical=12.dp,horizontal=12.dp),verticalAlignment=Alignment.CenterVertically,
        horizontalArrangement=Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp))
            .background(if(warm)c.secondaryContainer else c.primaryContainer),contentAlignment=Alignment.Center){
            Icon(icon,null,Modifier.size(23.dp),tint=if(warm)c.secondary else c.primary)
        }
        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(3.dp)){
            Text(title,style=MaterialTheme.typography.titleMedium)
            if(subtitle.isNotBlank()) QuietText(subtitle)
        }
        Chevron()
    }
}

@Composable
fun spaciousText()=LocalDensity.current.fontScale>1.28f

@Composable
fun ScreenColumn(content: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = 580.dp).fillMaxSize()
                .verticalScroll(rememberScrollState()).padding(horizontal = 18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            content = content
        )
    }
}

@Composable
fun ScreenTitle(title: String, caption: String? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, modifier=Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineLarge, color = MaterialTheme.colorScheme.onBackground)
        caption?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

@Composable
fun SectionTitle(title: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, modifier = Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
        action?.invoke()
    }
}

@Composable
fun QuietText(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
fun NumberText(text: String, size: Int = 28, color: Color = MaterialTheme.colorScheme.onSurface) {
    Text(
        text,
        style = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold,
            fontSize = size.sp, lineHeight = (size + 5).sp, fontFeatureSettings = "tnum"),
        color = color
    )
}

@Composable
fun AssetPhoto(path: String, modifier: Modifier = Modifier, contentDescription: String? = null) {
    val context = LocalContext.current
    val image by produceState<Bitmap?>(null, path) {
        value = null
        value = withContext(Dispatchers.IO) { PhotoFiles.read(context, path) }
    }
    val photo = image
    if (photo == null) {
        Box(modifier.background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.RestaurantMenu, contentDescription, tint = MaterialTheme.colorScheme.primary)
        }
    } else {
        Image(photo.asImageBitmap(), contentDescription, modifier, contentScale = ContentScale.Crop)
    }
}

@Composable
fun EmptyCard(title: String, message: String, button: String? = null, action: (() -> Unit)? = null) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = MaterialTheme.shapes.large,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Icon(Icons.AutoMirrored.Outlined.MenuBook, null, tint = MaterialTheme.colorScheme.primary)
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (button != null && action != null) TextButton(onClick = action) { Text(button) }
        }
    }
}

