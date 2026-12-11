package com.fandian.mobile

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.*
import com.google.gson.Gson
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import retrofit2.HttpException
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException

@Entity(tableName = "server_snapshot")
data class CacheRow(@PrimaryKey val account: String, val payload: String)

@Dao
interface CacheDao {
    @Query("SELECT payload FROM server_snapshot WHERE account = :account") suspend fun read(account: String): String?
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun store(row: CacheRow)
    @Query("DELETE FROM server_snapshot WHERE account = :account") suspend fun remove(account: String)
}

@Database(entities = [CacheRow::class], version = 1, exportSchema = false)
abstract class MealCache : RoomDatabase() { abstract fun data(): CacheDao }

@Entity(tableName = "device_entries", indices = [Index("account", "eatenAt")])
data class DeviceRow(
    @PrimaryKey val id: String, val account: String, val eatenAt: Long,
    val payload: String, val jpeg: ByteArray?
)

@Dao
interface DeviceDao {
    @Query("SELECT payload FROM device_entries WHERE account=:account AND eatenAt>=:since ORDER BY eatenAt DESC")
    suspend fun recent(account: String, since: Long): List<String>
    @Query("SELECT jpeg FROM device_entries WHERE id=:id AND account=:account")
    suspend fun photo(account: String, id: String): ByteArray?
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun add(row: DeviceRow): Long
}

@Database(entities = [DeviceRow::class], version = 1, exportSchema = false)
abstract class DeviceDiary : RoomDatabase() { abstract fun entries(): DeviceDao }

data class Snapshot(
    val shops: List<Shop> = emptyList(), val history: List<Meal> = emptyList(), val settings: Settings = Settings(),
    val week: Statistics? = null, val month: Statistics? = null, val syncedDiary: List<SyncedEntry>? = null,
    val memories:List<DietMemory>? = null
)

data class MealState(
    val session: Session? = null, val snapshot: Snapshot = Snapshot(), val mode: Mode? = null,
    val deviceMeals: List<DeviceMeal> = emptyList(), val savingLocal: Boolean = false,
    val busy: Boolean = false, val offline: Boolean = false, val message: String = "",
    val restoring: Boolean = false, val guest: Boolean = false
) {
    val needsNetwork get() = offline && !guest
    val targets get() = if(guest) GuestMeals.targets(snapshot.settings.person) else snapshot.week?.targets
}

class MealViewModel(private val app: Application) : AndroidViewModel(app) {
    private val gson = Gson()
    private val prefs = app.getSharedPreferences("fandian-server-v1", Context.MODE_PRIVATE)
    private val db = Room.databaseBuilder(app, MealCache::class.java, "fandian-cache.db").build()
    private val cache = db.data()
    private val diary = Room.databaseBuilder(app,DeviceDiary::class.java,"device-diary.db").build()
    private val manager = app.getSystemService(ConnectivityManager::class.java)
    private var callbackRegistered = false
    @Volatile private var currentNetwork: Network? = manager.activeNetwork
    @Volatile private var canConnect = currentNetwork?.let {
        manager.getNetworkCapabilities(it)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    } == true
    private val mutex = Mutex()
    private val state = MutableStateFlow(restoredSession().let { session ->
        val guest=session==null && prefs.getBoolean("guest-active",false)
        MealState(session=session,guest=guest,offline=!networkAvailable(),restoring=session!=null || guest)
    })
    val view = state.asStateFlow()
    private val network = MealNetwork(gson) { state.value.session?.token }
    private val api = network.api
    internal val roomApi:MealRoomApi get() = api
    private var inForeground = false
    private var recovery: Job? = null
    private var retryDelay = 1_000L
    private val connection = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            if (currentNetwork != network) this@MealViewModel.network.discardIdleConnections()
            currentNetwork = network
            canConnect = true
            refresh()
        }
        override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
            if (currentNetwork != network) return
            val previous = canConnect
            canConnect = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            if (!canConnect) state.update { it.copy(offline = true) }
            else if (!previous) refresh()
        }
        override fun onLost(network: Network) {
            // The synchronous activeNetwork query can still return the lost network here.
            // A late callback for the old network must not hide a newer connection.
            if (currentNetwork != network) return
            currentNetwork = null
            canConnect = false
            state.update { it.copy(offline = true) }
        }
    }

    init {
        viewModelScope.launch {
            mutex.withLock {
                if(state.value.guest) {
                    try { loadGuest() }
                    catch(e:Exception) {
                        if(e is CancellationException) throw e
                        prefs.edit().putBoolean("guest-active",false).apply()
                        state.value=MealState(offline=!networkAvailable(),message="本机资料暂时无法读取，可以重试游客入口。")
                    }
                } else state.value.session?.let { session ->
                    val cached = cache.read(scope(session))?.let { runCatching { gson.fromJson(it, Snapshot::class.java) }.getOrNull() }
                    val local = readLocal(scope(session))
                    state.update { it.copy(snapshot = cached ?: Snapshot(), mode = lastMode(session), deviceMeals = local, restoring=false) }
                }
            }
        }
        callbackRegistered = runCatching { manager.registerDefaultNetworkCallback(connection) }.isSuccess
    }

    fun foreground(active: Boolean) {
        inForeground = active
        if (active) refresh() else stopRecovery()
    }

    // The network callback can precede a usable route to the server. Only retry
    // reads while the app is visible. A meal always needs an explicit tap.
    private fun retryRead() {
        if (!inForeground || state.value.session == null || recovery?.isActive == true) return
        recovery = viewModelScope.launch {
            delay(retryDelay)
            recovery = null
            retryDelay = (retryDelay * 2).coerceAtMost(30_000L)
            if (inForeground && state.value.offline) refresh()
        }
    }

    private fun stopRecovery() {
        recovery?.cancel()
        recovery = null
        retryDelay = 1_000L
    }

    fun enterGuest() = action(local=true) {
        if(state.value.session==null) loadGuest()
    }

    private suspend fun loadGuest() {
        val saved=cache.read(GUEST_SPACE)?.let { gson.fromJson(it,Snapshot::class.java) } ?: Snapshot()
        val local=readLocal(GUEST_SPACE)
        prefs.edit().putBoolean("guest-active",true).apply()
        state.update { it.copy(guest=true,snapshot=saved,mode=readMode(GUEST_SPACE),deviceMeals=local,restoring=false) }
    }

    private suspend fun saveGuest(snapshot: Snapshot) {
        cache.store(CacheRow(GUEST_SPACE,gson.toJson(snapshot)))
        state.update { it.copy(snapshot=snapshot) }
    }

    private suspend fun saveGuestShop(shop:Shop) {
        val before=state.value.snapshot
        saveGuest(before.copy(shops=before.shops.filterNot { it.id==shop.id }+shop))
    }

    private fun guestShop(id:Long) = state.value.snapshot.shops.single { it.id==id }

    fun signIn(student: String, password: String) = action {
        openSession(api.signIn(SignIn(student, password)))
    }

    fun register(registration: InviteRegistration) = action {
        check(inviteTransportAvailable)
        try {
            openSession(api.register(registration))
        } catch (e: HttpException) {
            if (e.code() != 404) throw e
            notify("当前服务未开放邀请注册，可以返回登录已有账号。")
        }
    }

    private suspend fun openSession(registered: Session) {
        prefs.edit().putBoolean("guest-active",false).putString("session@${BuildConfig.MEALS_URL}", gson.toJson(registered)).apply()
        val local = readLocal(scope(registered))
        state.update { it.copy(session = registered, guest=false, snapshot=Snapshot(), mode = lastMode(registered), deviceMeals = local) }
        refreshInLock(registered)
    }

    fun signOut() = action(local=state.value.guest) {
        if(state.value.guest) {
            prefs.edit().putBoolean("guest-active",false).apply()
            state.value=MealState(offline=!networkAvailable())
            return@action
        }
        val session = current()
        api.signOut()
        forget()
        cache.remove(scope(session))
    }

    fun chooseMode(mode: Mode) {
        val account=activeSpace() ?: return
        prefs.edit().putString("mode@$account", mode.name).apply()
        state.update { it.copy(mode = mode) }
    }

    fun changeMemory(id:String, base:Long, value:MemoryContent?, allergyConfirmed:Boolean, done:()->Unit) =
        action(local=state.value.guest) {
            val snapshot=state.value.snapshot
            val existing=snapshot.memories.orEmpty()
            val prior=existing.find { it.id==id }
            val sameRetry=prior!=null && prior.revision==base+1 && prior.content==value
            if((prior?.revision ?: 0)!=base && !sameRetry) {
                notify("这条记忆已更改，请核对最新内容。")
                return@action
            }
            if(value!=null) {
                require(value.detail.isNotBlank() && value.detail.length<=80) { "请填写 1 至 80 个字。" }
                require(value.kind!=MemoryKind.ALLERGY || (allergyConfirmed && value.throughDay==null)) { "请单独确认长期过敏信息。" }
                require(value.throughDay==null || runCatching { !java.time.LocalDate.parse(value.throughDay).isBefore(java.time.LocalDate.now(CampusZone)) }.getOrDefault(false)) { "请核对截止日期。" }
            }
            val updated=if(state.value.guest) value?.let { DietMemory(id,base+1,it) } else try {
                if(value!=null) api.saveMemory(id,MemoryChange(base,value,true,allergyConfirmed))
                else { api.forgetMemory(id,base);null }
            } catch(e:HttpException) {
                if(e.code()!=409 && e.code()!=404) throw e
                refreshInLock(current())
                notify("记忆已在另一端更新，请核对后再操作。")
                return@action
            }
            val next=snapshot.copy(memories=existing.filterNot { it.id==id }+listOfNotNull(updated))
            if(state.value.guest)saveGuest(next) else persist(current(),next)
            done()
        }

    fun refresh() {
        viewModelScope.launch {
            mutex.withLock {
                if (!inForeground) return@withLock
                val session = state.value.session ?: return@withLock
                if (!networkAvailable()) {
                    state.update { it.copy(offline = true) }
                    if (!callbackRegistered) retryRead()
                    return@withLock
                }
                try { refreshInLock(session) }
                catch (e: Exception) { handle(e, false) }
            }
        }
    }

    fun confirmPerson(expected:Profile?,next:Profile,done:()->Unit)=action(local=state.value.guest) {
        require(next.isValid()) { "请核对档案数值。" }
        val snapshot=state.value.snapshot
        if(state.value.guest) {
            val actual=snapshot.settings.person
            if(actual!=expected && actual!=next) { notify("档案已更改，请重新核对。");return@action }
            saveGuest(snapshot.copy(settings=snapshot.settings.copy(person=next)))
        } else {
            val session=current()
            val saved=try { api.confirmPerson(PersonChange(expected,next)) } catch(e:HttpException) {
                when(e.code()) {
                    409 -> {
                        val latestSettings=api.profile()
                        persist(session,state.value.snapshot.copy(settings=latestSettings))
                        notify("另一端已修改档案，请核对后继续。")
                    }
                    404,405 -> notify("此账号服务需要升级才能保存对话档案，可使用手动填写。")
                    else -> throw e
                }
                return@action
            }
            persist(session,snapshot.copy(settings=saved))
            done()
            runRefresh(session)
            return@action
        }
        done()
    }

    fun profile(settings: Settings, done: () -> Unit) = action(local=state.value.guest) {
        if(state.value.guest) {
            saveGuest(state.value.snapshot.copy(settings=settings))
            done()
            return@action
        }
        val current = current()
        val saved = api.saveProfile(settings)
        persist(current,state.value.snapshot.copy(settings = saved))
        done()
        runRefresh(current)
    }

    fun create(shop: ShopForm, done: () -> Unit) = action(local=state.value.guest) {
        if(state.value.guest) {
            saveGuestShop(GuestMeals.shop(shop))
            done()
            return@action
        }
        val current = current()
        upsert(current,api.create(shop))
        done()
    }

    fun update(id: Long, shop: ShopForm, done: () -> Unit) = action(local=state.value.guest) {
        if(state.value.guest) {
            saveGuestShop(GuestMeals.shop(shop,guestShop(id)))
            done()
            return@action
        }
        val current = current()
        upsert(current,api.update(id,shop))
        done()
    }

    fun importMenu(shopId:Long, key:String, request:MenuRequest, done:()->Unit) = action(local=state.value.guest) {
        if(state.value.guest) {
            saveGuestShop(GuestMeals.importMenu(guestShop(shopId),request))
            done()
            return@action
        }
        val session=current()
        try {
            upsert(session,api.importMenu(shopId,key,request))
            done()
        } catch(e:HttpException) {
            if(e.code()==409) runRefresh(session)
            if(e.code()==404) notify("当前服务未开放菜单导入，或店铺已移除。草稿仍在本页。")
            else throw e
        }
    }

    fun dish(id: Long, dish: DishForm, done: () -> Unit) = action(local=state.value.guest) {
        if(state.value.guest) {
            saveGuestShop(GuestMeals.addDish(guestShop(id),dish))
            done()
            return@action
        }
        val current = current()
        upsert(current,api.dish(id,dish))
        done()
    }

    fun delete(id: Long, done: () -> Unit) = action(local=state.value.guest) {
        if(state.value.guest) {
            saveGuest(state.value.snapshot.let { it.copy(shops=it.shops.filterNot { shop -> shop.id==id }) })
            done()
            return@action
        }
        val current = current()
        api.remove(id)
        persist(current,state.value.snapshot.copy(shops = state.value.snapshot.shops.filterNot { it.id == id }))
        done()
    }

    fun record(form: MealForm, image: Bitmap, done: () -> Unit) {
        if(state.value.guest) {
            val shop=guestShop(form.storeId)
            val dish=shop.dishes.single { it.id==form.dishId }
            val scale=dish.standardGrams?.takeIf { it>0 }?.let { form.grams.toDouble()/it }
            val row=DeviceMeal(form.requestId,form.eatenAt,dish.name,form.grams,false,form.mealType.title,
                form.foodCents+form.deliveryCents,form.kcal ?: scale?.let { dish.kcal?.times(it) },
                scale?.let { dish.protein?.times(it) },scale?.let { dish.carbs?.times(it) },
                scale?.let { dish.fat?.times(it) },scale?.let { dish.fiber?.times(it) },
                "本机店铺菜单",shop.name,true,menuStoreId=shop.id)
            saveLocal(row,image,done)
        } else recordRemote(form,image,done)
    }

    private fun recordRemote(form: MealForm, image: Bitmap, done: () -> Unit) = action {
        val current = current()
        val imageBytes = withContext(Dispatchers.Default) {
            val buffer = ByteArrayOutputStream()
            check(image.compress(Bitmap.CompressFormat.JPEG, 85, buffer))
            buffer.toByteArray()
        }
        val saved = network.record(form,imageBytes)
        val before = state.value.snapshot
        val committed = (listOf(saved) + before.history).distinctBy { it.id }
        persist(current,before.copy(history = committed))
        runCatching { withContext(Dispatchers.IO) { photoFile(current,saved.id).writeBytes(imageBytes) } }
        done()
        runRefresh(current)
    }

    suspend fun mealPhoto(id: Long): Bitmap? {
        val session = state.value.session ?: return null
        return withContext(Dispatchers.IO) {
            val local = photoFile(session,id)
            BitmapFactory.decodeFile(local.path) ?: runCatching {
                val bytes = api.photo(id).use { it.bytes() }
                local.writeBytes(bytes)
                BitmapFactory.decodeByteArray(bytes,0,bytes.size)
            }.getOrNull()
        }
    }

    fun refs(dish: Dish): List<PhotoRef> {
        val raw = prefs.getString(referenceKey(dish), "")
        return raw.orEmpty().lineSequence().mapNotNull { line ->
            val parts = line.split("|",limit = 2)
            parts.getOrNull(1)?.toIntOrNull()?.let { PhotoRef(parts[0],it) }
        }.toList()
    }

    suspend fun addRef(dish: Dish, bitmap: Bitmap, grams: Int) {
        withContext(Dispatchers.IO) {
            val path = PhotoFiles.persist(app,bitmap)
            val refs = (refs(dish).filterNot { it.grams == grams } + PhotoRef(path,grams)).takeLast(6)
            check(prefs.edit().putString(referenceKey(dish),refs.joinToString("\n") { "${it.path}|${it.grams}" }).commit())
        }
    }

    private suspend fun readLocal(account: String): List<DeviceMeal> = withContext(Dispatchers.IO) {
        val start = java.time.LocalDate.now(CampusZone).minusDays(29).atStartOfDay(CampusZone).toInstant().toEpochMilli()
        try {
            diary.entries().recent(account, start).map { gson.fromJson(it,DeviceMeal::class.java) }
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) {
            notify("暂时无法读出本机日记，请稍后重新打开。")
            emptyList()
        }
    }

    suspend fun devicePhoto(id: String): Bitmap? = withContext(Dispatchers.IO) {
        val account=activeSpace() ?: return@withContext null
        diary.entries().photo(account,id)?.let { BitmapFactory.decodeByteArray(it,0,it.size) }
    }

    // Room inserts the image and its nutrition snapshot in a single atomic operation.
    // This path has no network dependency or pending upload queue.
    fun saveLocal(entry: DeviceMeal, image: Bitmap?, done: () -> Unit) {
        val account=activeSpace() ?: return
        if (state.value.savingLocal || state.value.busy) return
        state.update { it.copy(savingLocal = true, message = "") }
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val bytes = image?.let { picture ->
                        val scale = minOf(1.0, 1024.0 / maxOf(picture.width, picture.height))
                        val small = Bitmap.createScaledBitmap(picture, (picture.width*scale).toInt().coerceAtLeast(1),
                            (picture.height*scale).toInt().coerceAtLeast(1), true)
                        ByteArrayOutputStream().use { stream ->
                            check(small.compress(Bitmap.CompressFormat.JPEG, 83, stream))
                            stream.toByteArray().also { check(it.size < 1800000) }
                        }
                    }
                    check(entry.photo == (bytes != null))
                    diary.entries().add(DeviceRow(entry.id,account,entry.eatenAt,gson.toJson(entry),bytes))
                }
                val entries = readLocal(account)
                if (activeSpace() == account) {
                    check(entries.any { it.id == entry.id })
                    state.update { it.copy(deviceMeals = entries) }
                    done()
                }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { notify("未能确认保存，请检查存储空间后重试。") }
            finally { state.update { it.copy(savingLocal = false) } }
        }
    }

    fun compareOffers(request:OfferRequest,done:(OfferResult)->Unit)=action(local=state.value.guest) { done(if(state.value.guest) GuestMeals.compare(request,System.currentTimeMillis()) else api.compareOffers(request)) }

    fun syncDiary(id:String,change:DiaryChange,onSaved:()->Unit = {}) = action {
        val session=current()
        try {
            val saved=api.saveDirect(id,change)
            val before=state.value.snapshot
            val entries=before.syncedDiary.orEmpty().filterNot { it.id==saved.id }+saved
            persist(session,before.copy(syncedDiary=entries))
            onSaved()
            notify("已同步到账号")
        } catch(e:HttpException) {
            if(change.food.unit=="meal" && e.code()==400 &&
                e.response()?.errorBody()?.source()?.peek()?.readUtf8()?.contains("份量单位")==true) {
                notify("当前服务版本只支持单项同步。这份整餐已保存在本机。")
                return@action
            }
            if(e.code()!=409) throw e
            refreshInLock(session)
            notify("另一端已修改，已加载最新记录。请核对后再修改。")
        }
    }

    fun clearMessage() { state.update { it.copy(message = "") } }
    fun notify(message: String) { state.update { it.copy(message = message) } }

    private fun referenceKey(dish: Dish) = "ref@${activeSpace()}:${dish.id}"
    private fun restoredSession(): Session? = runCatching {
        gson.fromJson(prefs.getString("session@${BuildConfig.MEALS_URL}",null),Session::class.java)
    }.getOrNull()
    private fun scope(session: Session) = "${BuildConfig.MEALS_URL}#${session.userId}"
    private fun activeSpace() = if(state.value.guest) GUEST_SPACE else state.value.session?.let(::scope)
    private fun readMode(account:String) = prefs.getString("mode@$account",null)?.let { Mode.valueOf(it) }
    private fun lastMode(session: Session) = readMode(scope(session))
    private fun current() = checkNotNull(state.value.session)
    private fun networkAvailable(): Boolean {
        if (callbackRegistered) return canConnect && currentNetwork != null
        val active = manager.activeNetwork ?: return false
        return manager.getNetworkCapabilities(active)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    }

    private fun photoFile(session: Session,id: Long): File {
        val dir = File(app.cacheDir,"history-${scope(session).hashCode()}")
        check(dir.exists() || dir.mkdirs())
        return File(dir,"$id.jpg")
    }

    private fun action(local:Boolean=false,body: suspend () -> Unit) {
        if (state.value.busy || state.value.savingLocal) return
        state.update { it.copy(busy = true, message = "") }
        viewModelScope.launch {
            try {
                mutex.withLock {
                    if(state.value.guest && !local) error("此操作需要登录账号")
                    if (!local && !networkAvailable()) throw IOException()
                    body()
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                if(local) notify(if(e is IllegalArgumentException) e.message ?: "请核对输入。" else "本机读写失败，请稍后重试。")
                else handle(e,true)
            }
            finally { state.update { it.copy(busy = false) } }
        }
    }

    private suspend fun refreshInLock(session: Session) = coroutineScope {
        val shops = async { api.stores() }
        val history = async { api.history(30) }
        val settings = async { api.profile() }
        val week = async { api.stats(7) }
        val month = async { api.stats(30) }
        val direct = async {
            try { api.directDiary() } catch(e:HttpException) { if(e.code()==404) null else throw e }
        }
        val memories=async {
            try { api.memories() } catch(e:HttpException) { if(e.code()==404) null else throw e }
        }
        val fresh = Snapshot(shops.await(),history.await(),settings.await(),week.await(),month.await(),direct.await(),memories.await())
        stopRecovery()
        persist(session,fresh)
    }

    private suspend fun runRefresh(session: Session) {
        try { refreshInLock(session) } catch (e: Exception) { handle(e,false) }
    }

    private suspend fun persist(session: Session,snapshot: Snapshot) {
        state.update { it.copy(snapshot = snapshot, offline = !networkAvailable()) }
        try { cache.store(CacheRow(scope(session),gson.toJson(snapshot))) }
        catch (e: android.database.SQLException) { notify("数据已从服务端更新，写入离线缓存失败。") }
    }

    private suspend fun upsert(session: Session,shop: Shop) {
        val before = state.value.snapshot
        persist(session,before.copy(shops = (before.shops.filterNot { it.id == shop.id } + shop).sortedBy { it.id }))
    }

    private fun forget() {
        stopRecovery()
        prefs.edit().remove("session@${BuildConfig.MEALS_URL}").apply()
        state.value = MealState(offline = !networkAvailable())
    }

    private fun handle(e: Exception, visible: Boolean) {
        if (e is CancellationException) throw e
        if (e is HttpException && e.code() == 401 && state.value.session != null) {
            forget()
            notify("登录已失效，请重新登录。")
            return
        }
        if (e is IOException || e is HttpException && e.code() >= 500) {
            state.update { it.copy(offline = true) }
            retryRead()
        }
        if (!visible) return
        val message = if (e is HttpException) runCatching {
            com.google.gson.JsonParser.parseString(e.response()?.errorBody()?.string()).asJsonObject["message"].asString
        }.getOrNull() else null
        val feedback = when {
            e is HttpException && e.code() == 401 -> "账号或密码不正确，请核对后重试。"
            e is HttpException && e.code() >= 500 -> "服务暂时不可用，请稍后重试。"
            !message.isNullOrBlank() -> message
            !networkAvailable() -> "当前没有网络，联网后可重试。"
            e is java.net.SocketTimeoutException -> "等待服务器响应超时，请检查网络后重试。"
            e is IOException -> "无法连接服务器，请检查网络后重试。"
            else -> "操作失败，请重试。"
        }
        notify(feedback)
    }

    override fun onCleared() {
        if (callbackRegistered) runCatching { manager.unregisterNetworkCallback(connection) }
        diary.close()
        db.close()
        super.onCleared()
    }
}
