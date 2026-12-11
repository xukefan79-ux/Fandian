package com.fandian.mobile

import com.google.gson.Gson
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.ResponseBody
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.*
import java.util.concurrent.TimeUnit

internal val inviteTransportAvailable: Boolean
    get() = BuildConfig.MEALS_URL.startsWith("https://") ||
        (BuildConfig.APPLICATION_ID.endsWith(".lab") && java.net.URI(BuildConfig.MEALS_URL).host == "127.0.0.1")

data class InviteRegistration(val studentNo: String, val password: String, val invite: String)
data class SignIn(val studentNo: String, val password: String)
data class Session(val userId: Long, val studentNo: String, val token: String)
data class DishForm(
    val name: String, val kind: FoodGroup, val priceCents: Int, val standardGrams: Int?,
    val kcal: Double?, val protein: Double? = null, val carbs: Double? = null, val fat: Double? = null,
    val fiber: Double? = null, val ingredients: String = "", val tags: String = "", val available: Boolean = true
)
data class ShopForm(
    val name: String, val mode: Mode, val source: Source, val address: String, val walkMinutes: Int?,
    val deliveryMinutes: Int?, val deliveryCents: Int?, val minimumCents: Int?, val budgetMinCents: Int?,
    val budgetMaxCents: Int?, val tags: String, val exclusions: String, val open: Boolean,
    val platform: String?, val dishes: List<DishForm> = emptyList()
)
data class MealForm(
    val requestId: String, val eatenAt: Long, val mealType: MealType, val mode: Mode, val storeId: Long,
    val dishId: Long, val foodCents: Int, val deliveryCents: Int, val grams: Int, val kcal: Double?,
    val estimateMethod: String
)

data class PersonChange(val expected:Profile?,val person:Profile,val confirmed:Boolean=true)

interface MealApi : MealRoomApi {
    @PUT("api/profile/person") suspend fun confirmPerson(@Body change:PersonChange):Settings
    @GET("api/companion/memories") suspend fun memories():List<DietMemory>
    @PUT("api/companion/memories/{id}") suspend fun saveMemory(@Path("id") id:String,@Body value:MemoryChange):DietMemory
    @DELETE("api/companion/memories/{id}") suspend fun forgetMemory(@Path("id") id:String,@Query("baseRevision") base:Long)

    @POST("api/prices/compare") suspend fun compareOffers(@Body request:OfferRequest):OfferResult
    @GET("api/food-diary") suspend fun directDiary(@Query("days") days:Int=30,@Query("includeParts") includeParts:Boolean=true):List<SyncedEntry>
    @PUT("api/food-diary/{id}") suspend fun saveDirect(@Path("id") id:String,@Body change:DiaryChange):SyncedEntry
    @POST("api/auth/register") suspend fun register(@Body registration: InviteRegistration): Session
    @POST("api/auth/login") suspend fun signIn(@Body credentials: SignIn): Session
    @POST("api/auth/logout") suspend fun signOut()
    @GET("api/profile") suspend fun profile(): Settings
    @PUT("api/profile") suspend fun saveProfile(@Body profile: Settings): Settings
    @GET("api/stores") suspend fun stores(): List<Shop>
    @POST("api/stores") suspend fun create(@Body shop: ShopForm): Shop
    @PUT("api/stores/{id}") suspend fun update(@Path("id") id: Long, @Body shop: ShopForm): Shop
    @PUT("api/stores/{id}/menu-imports/{requestId}") suspend fun importMenu(@Path("id") id:Long,@Path("requestId") requestId:String,@Body request:MenuRequest):Shop
    @POST("api/stores/{id}/dishes") suspend fun dish(@Path("id") id: Long, @Body dish: DishForm): Shop
    @DELETE("api/stores/{id}") suspend fun remove(@Path("id") id: Long)
    @GET("api/meals") suspend fun history(@Query("days") days: Int): List<Meal>
    @GET("api/meals/stats") suspend fun stats(@Query("days") days: Int): Statistics
    @Multipart @POST("api/meals") suspend fun record(@Part("record") record: RequestBody, @Part photo: MultipartBody.Part): Meal
    @GET("api/meals/{id}/photo") suspend fun photo(@Path("id") id: Long): ResponseBody
}

class MealNetwork(private val gson: Gson, token: () -> String?) {
    private val http = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS).readTimeout(18, TimeUnit.SECONDS).writeTimeout(30, TimeUnit.SECONDS)
        .followRedirects(false).followSslRedirects(false)
        .addInterceptor { chain ->
            val given = chain.request()
            val authenticated = token()?.let { given.newBuilder().header("Authorization", "Bearer $it").build() } ?: given
            chain.proceed(authenticated)
        }.build()
    val api: MealApi = Retrofit.Builder().baseUrl(BuildConfig.MEALS_URL)
        .addConverterFactory(GsonConverterFactory.create(gson)).client(http).build().create(MealApi::class.java)

    // Idle sockets still belong to the old route after a network switch.
    // Active uploads are deliberately left alone.
    fun discardIdleConnections() = http.connectionPool.evictAll()

    suspend fun record(form: MealForm, jpeg: ByteArray): Meal {
        val record = gson.toJson(form).toRequestBody("application/json; charset=utf-8".toMediaType())
        val photo = MultipartBody.Part.createFormData("photo","meal.jpg",jpeg.toRequestBody("image/jpeg".toMediaType()))
        return api.record(record,photo)
    }
}
