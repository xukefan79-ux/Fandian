package com.fandian.mobile

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val model = ViewModelProvider(this)[MealViewModel::class.java]
        setContent { FandianTheme { CampusMeals(model) } }
    }

    override fun onResume() {
        super.onResume()
        ViewModelProvider(this)[MealViewModel::class.java].foreground(true)
    }

    override fun onPause() {
        ViewModelProvider(this)[MealViewModel::class.java].foreground(false)
        super.onPause()
    }
}

private enum class Editor { ROOMS, PROFILE_CHAT, MEMORY, IMPORT_MENU, COMPARE, PROFILE, PREFERENCES, STORE, DISH, CAMERA_CALIBRATION, HISTORY_PHOTO, LOCAL_ENTRY, LOCAL_DETAIL }

@Composable
fun CampusMeals(model: MealViewModel) {
    val view by model.view.collectAsState()
    val snack = remember { SnackbarHostState() }
    var current by rememberSaveable { mutableStateOf(Destination.TODAY) }
    var editorName by rememberSaveable { mutableStateOf("") }
    var openedShop by rememberSaveable { mutableStateOf(0L) }
    var chosenDish by rememberSaveable { mutableStateOf(0L) }
    var editStore by rememberSaveable { mutableStateOf(0L) }
    var historyPhoto by rememberSaveable { mutableStateOf(0L) }
    var manualStart by rememberSaveable { mutableStateOf(false) }
    var localId by rememberSaveable { mutableStateOf("") }
    var mealPhrase by rememberSaveable { mutableStateOf("") }
    var adding by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var returnTo by rememberSaveable { mutableStateOf(Destination.MENU) }
    val tabs=key(view.session?.userId,view.guest){ rememberSaveableStateHolder() }
    var refUpdate by remember { mutableIntStateOf(0) }
    val shops = view.snapshot.shops
    val shop = shops.firstOrNull { it.id == openedShop }
    val dish = shop?.dishes?.firstOrNull { it.id == chosenDish }
    val editor = Editor.values().firstOrNull { it.name == editorName }
    fun edit(which: Editor? = null) { editorName = which?.name.orEmpty() }
    fun openShop(id: Long) {
        returnTo=current
        openedShop=id
        chosenDish=0
        current=Destination.MENU
    }
    fun leaveShop() { openedShop=0;chosenDish=0;current=returnTo }
    fun logout() {
        model.signOut()
        edit()
        current=Destination.TODAY
        openedShop=0
        chosenDish=0
        query=""
    }
    fun quick(manual: Boolean) { adding=false; manualStart = manual; edit(Editor.LOCAL_ENTRY) }
    fun localSaved() {
        tabs.removeState("diary")
        current = Destination.DIARY
        edit()
        model.notify("已保存到本机日记")
    }
    fun navigate(to: Destination) {
        if (to == Destination.PHOTO) { adding=true; return }
        adding=false
        if (to == Destination.MENU) {openedShop=0; chosenDish=0}
        current = to
    }
    val hasSpace = view.session!=null || view.guest
    LaunchedEffect(hasSpace) {
        if (!hasSpace) {
            edit()
            current = Destination.TODAY
            openedShop = 0
            chosenDish = 0
            localId = ""
            mealPhrase = ""
            adding=false
            query=""
        }
    }
    LaunchedEffect(view.message) {
        if (view.message.isNotBlank()) {
            snack.showSnackbar(view.message)
            model.clearMessage()
        }
    }
    BackHandler(enabled = hasSpace && (current != Destination.TODAY || openedShop != 0L || editor != null)) {
        when {
            view.savingLocal -> Unit
            editor != null -> edit()
            current == Destination.PHOTO -> current = Destination.MENU
            current == Destination.MENU && openedShop != 0L -> leaveShop()
            else -> { current = Destination.TODAY; openedShop = 0; chosenDish = 0 }
        }
    }
    if(hasSpace && !view.restoring && adding) AddMealSheet(view.guest,{adding=false},::quick){navigate(Destination.MENU)}
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snack,Modifier.padding(bottom=if(editor==Editor.PROFILE_CHAT)72.dp else 0.dp)) },
        bottomBar = { if (hasSpace && !view.restoring && editor == null && current!=Destination.PHOTO && !(current==Destination.MENU && shop!=null)) MealNavigation(current, ::navigate) }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding()) {
            if (!hasSpace) {
                LoginPage(view.busy,view.offline,model::signIn,model::register,model::enterGuest)
                return@Column
            }
            if (view.restoring) {
                Box(Modifier.fillMaxSize(),contentAlignment=androidx.compose.ui.Alignment.Center) {
                    CircularProgressIndicator()
                }
                return@Column
            }
            if (view.needsNetwork) Surface(color = MaterialTheme.colorScheme.secondaryContainer) {
                Text(
                    "离线缓存 · 仍可拍照或手动记到本机",
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    style = MaterialTheme.typography.labelMedium
                )
            }
            when (editor) {
                Editor.ROOMS -> view.session?.let { session ->
                    key(session.userId) { RoomPage(session,view.needsNetwork,model.roomApi){edit()} }
                }
                Editor.PROFILE_CHAT -> key(view.session?.userId,view.guest) { ProfileChatPage(view,model) { edit() } }
                Editor.MEMORY -> MemoryPage(view,model,{ phrase-> mealPhrase=phrase;edit();current=Destination.TODAY }){edit()}
                Editor.IMPORT_MENU -> if(shop!=null) MenuImportPage(shop,view,model,{edit()}) {
                    edit();model.notify("菜单已保存，可在店铺与首页查看")
                } else SimpleBackPage("请先选择店铺"){edit()}
                Editor.COMPARE -> if(shop!=null && dish!=null) {
                    OfferPage(shop,dish,view,model){edit()}
                } else SimpleBackPage("请先选择餐品"){edit()}
                Editor.LOCAL_ENTRY -> QuickFoodPage(manualStart, view.savingLocal, model,
                    back = { if (!view.savingLocal) edit() }, saved = ::localSaved)
                Editor.LOCAL_DETAIL -> LocalDetailPage(view.diaryMeals().firstOrNull { it.id == localId }, model) { edit() }
                Editor.PROFILE, Editor.PREFERENCES -> ProfilePage(
                    view.snapshot.settings, view.targets, editor==Editor.PREFERENCES, view.busy, view.needsNetwork, view.guest,
                    close = { edit() }, chat = {edit(Editor.PROFILE_CHAT)}, save = { model.profile(it) { edit(); model.notify("设置已保存") } }
                )
                Editor.STORE -> ShopEditor(
                    shops.firstOrNull { it.id == editStore }, view.mode ?: Mode.DINE_IN, view.busy, view.needsNetwork,
                    close = { edit() }, onSave = { input ->
                        if (editStore == 0L) model.create(input) {
                            model.chooseMode(input.mode); edit(); query=""; openedShop=0; model.notify("店铺已添加")
                        } else model.update(editStore,input) { edit(); model.notify("店铺已更新") }
                    }
                )
                Editor.DISH -> DishEditor(
                    busy = view.busy, offline = view.needsNetwork, close = { edit() },
                    save = { input -> model.dish(openedShop,input) { edit(); model.notify("餐品已添加") } }
                )
                Editor.CAMERA_CALIBRATION -> {
                    if (dish != null) CalibrationPage(
                        dish, model, close = { edit() }, after = { refUpdate++; edit(); model.notify("实称参考照已保存在本机") }
                    ) else SimpleBackPage("请先选择菜品") { edit() }
                }
                Editor.HISTORY_PHOTO -> HistoryPhotoPage(historyPhoto,model) { edit() }
                null -> when (current) {
                    Destination.TODAY -> tabs.SaveableStateProvider("today"){ TodayPage(
                        view,model::chooseMode, initialMealPhrase=mealPhrase,clearMealPhrase={mealPhrase=""}, showProfile = { edit(Editor.PROFILE) }, ::openShop,
                        add = { editStore = 0; edit(Editor.STORE) }, openDirectory = { navigate(Destination.MENU) },
                        history = { current = Destination.DIARY }, quick = ::quick,
                        chatProfile={edit(Editor.PROFILE_CHAT)}, preferences={edit(Editor.PREFERENCES)},photoFor={model.refs(it).lastOrNull()?.path.orEmpty()},
                        detail={row ->
                            row.localId?.let {localId=it;edit(Editor.LOCAL_DETAIL)}
                            row.cloudId?.let {historyPhoto=it;edit(Editor.HISTORY_PHOTO)}
                        }
                    ) }
                    Destination.ME -> tabs.SaveableStateProvider("me"){
                        AccountPage(view,{edit(Editor.PROFILE)},{edit(Editor.PREFERENCES)},{navigate(Destination.MENU)},{edit(Editor.MEMORY)},{edit(Editor.ROOMS)},::logout)
                    }
                    Destination.MENU -> if (shop == null) tabs.SaveableStateProvider("shops"){ DirectoryPage(
                        view, model::chooseMode, ::openShop, add = { editStore = 0; edit(Editor.STORE) },
                        preferences={edit(Editor.PREFERENCES)},query=query,search={query=it},
                        photoFor={model.refs(it).lastOrNull()?.path.orEmpty()}
                    ) } else ShopPage(
                        shop, view.busy, view.needsNetwork,guest=view.guest,
                        back = ::leaveShop,
                        edit = { editStore = shop.id; edit(Editor.STORE) },
                        add = { edit(Editor.DISH) },
                        delete = { model.delete(shop.id) { openedShop = 0; chosenDish = 0; model.notify("店铺已移除，历史记录保留") } },
                        select = { chosenDish = it.id; current = Destination.PHOTO },
                        calibrate = { chosenDish = it.id; edit(Editor.CAMERA_CALIBRATION) },
                        importMenu = {edit(Editor.IMPORT_MENU)},
                        compare = { chosenDish=it.id;edit(Editor.COMPARE) },
                        photoFor = { model.refs(it).lastOrNull()?.path.orEmpty() }
                    )
                    Destination.PHOTO -> if (shop == null || dish == null) {
                        QuickFoodPage(false,view.savingLocal,model,back = { current = Destination.TODAY },saved = ::localSaved)
                    } else key(refUpdate, dish.id) {
                        MealPhotoPage(
                            shop, dish, view, model, back = { current = Destination.MENU },
                            saved = { tabs.removeState("diary"); openedShop=0; chosenDish=0; current = Destination.DIARY; model.notify(if(view.guest)"已保存到本机日记" else "已保存到云端日记") }
                        )
                    }
                    Destination.DIARY -> tabs.SaveableStateProvider("diary"){ HistoryPage(
                        view, refresh = model::refresh,
                        openPhoto = { historyPhoto = it; edit(Editor.HISTORY_PHOTO) },
                        newEntry = { adding=true },
                        openLocal = { localId = it; edit(Editor.LOCAL_DETAIL) }
                    ) }
                }
            }
        }
    }
}

@Composable
fun SimpleBackPage(title: String, close: () -> Unit) {
    ScreenColumn { EditorHeader(title,close) }
}
