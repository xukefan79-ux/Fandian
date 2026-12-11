package com.fandian.mobile

import retrofit2.http.*

data class RoomSummary(val id:String,val title:String,val phase:String,val expiresAt:Long)
data class RoomChoice(val id:Long,val shop:String,val dish:String,val spec:String,val votes:Int) {
    val description get()=listOf(shop,spec).filter(String::isNotBlank).joinToString(" · ")
}
data class RoomView(val id:String,val title:String,val phase:String,val expiresAt:Long,val owner:Boolean,
    val joinCode:String?,val members:Int,val ballots:Int,val myChoice:Long?,val choices:List<RoomChoice>,
    val tiedChoices:List<Long>,val winnerId:Long?,val chosenCard:Int?)
data class RoomName(val title:String)
data class RoomJoin(val code:String)
data class RoomProposal(val shop:String,val dish:String,val spec:String)
data class RoomBallot(val choiceId:Long,val expectedChoiceId:Long?)
data class RoomClose(val expectedBallots:Int,val acceptPartial:Boolean)
data class DrawCard(val number:Int)

interface MealRoomApi {
    @GET("api/rooms") suspend fun rooms():List<RoomSummary>
    @GET("api/rooms/{id}") suspend fun room(@Path("id") id:String):RoomView
    @PUT("api/rooms/{id}") suspend fun newRoom(@Path("id") id:String,@Body name:RoomName):RoomView
    @POST("api/rooms/join") suspend fun joinRoom(@Body code:RoomJoin):RoomView
    @POST("api/rooms/{id}/candidates") suspend fun nominate(@Path("id") id:String,@Body item:RoomProposal):RoomView
    @POST("api/rooms/{id}/start") suspend fun startVoting(@Path("id") id:String):RoomView
    @PUT("api/rooms/{id}/vote") suspend fun castVote(@Path("id") id:String,@Body vote:RoomBallot):RoomView
    @POST("api/rooms/{id}/close") suspend fun finishVoting(@Path("id") id:String,@Body request:RoomClose):RoomView
    @POST("api/rooms/{id}/draw") suspend fun pickCard(@Path("id") id:String,@Body card:DrawCard):RoomView
}
