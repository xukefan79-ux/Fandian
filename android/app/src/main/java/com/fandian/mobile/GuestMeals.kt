package com.fandian.mobile

import java.util.UUID
import kotlin.math.roundToInt

internal const val GUEST_SPACE = "local-guest-v1"

internal object GuestMeals {
    private fun id():Long = UUID.randomUUID().mostSignificantBits.ushr(1).coerceAtLeast(1)
    private fun version(previous: Long) = maxOf(System.currentTimeMillis(),previous+1)

    fun dish(shopId: Long, form: DishForm) = with(form) {
        Dish(id(),shopId,name,kind,priceCents,standardGrams,kcal,protein,carbs,fat,fiber,ingredients,tags,available)
    }

    fun shop(form: ShopForm, previous: Shop? = null): Shop = with(form) {
        val shopId=previous?.id ?: id()
        Shop(shopId,name,mode,source,address,walkMinutes,deliveryMinutes,deliveryCents,minimumCents,
            budgetMinCents,budgetMaxCents,tags,exclusions,open,platform,null,null,version(previous?.updatedAt ?: 0),
            previous?.dishes ?: dishes.map { dish(shopId,it) })
    }

    fun addDish(shop: Shop, form: DishForm) =
        shop.copy(updatedAt=version(shop.updatedAt),dishes=shop.dishes+dish(shop.id,form))

    fun importMenu(shop: Shop, request: MenuRequest): Shop {
        require(shop.updatedAt==request.expectedUpdatedAt) { "菜单已更新，请重新核对。" }
        require(MenuDraft.validDate(request.observedOn) && request.items.size in 1..50) { "请核对日期和菜品数量。" }
        val menu=shop.dishes.toMutableList()
        val seen=mutableSetOf<Pair<String,String>>()
        for(item in request.items) {
            val spec=MenuDraft.canonicalSpec(item.spec)
            require(seen.add(item.name to spec)) { "同一菜名和规格出现了两次。" }
            val indices=menu.indices.filter { i ->
                val d=menu[i]
                item.name==d.name && spec==(d.menuSource?.spec ?: d.standardGrams?.let { "${it}克" } ?: "规格未注明")
            }
            require(indices.size<=1) { "店内有重名同规格菜品，请先核对。" }
            val index=indices.firstOrNull()
            val source=MenuSource(spec,request.origin,request.observedOn)
            if(index!=null) {
                val existing=menu[index]
                require(existing.menuSource?.let { it.observedOn<=request.observedOn }!=false) { "已有更新日期的报价，请核对。" }
                menu[index]=existing.copy(priceCents=item.priceCents,kind=item.kind,menuSource=source)
            } else {
                val grams=Regex("([1-9][0-9]{0,3})克").matchEntire(spec)?.groupValues?.get(1)?.toInt()
                menu+=dish(shop.id,DishForm(item.name,item.kind,item.priceCents,grams,null)).copy(menuSource=source)
            }
        }
        return shop.copy(updatedAt=version(shop.updatedAt),dishes=menu)
    }

    // Same coefficients and rounding as server Profiles.targets for the supported adult range.
    fun targets(person: Profile?): Targets? {
        val p=person?.takeIf { it.isValid() } ?: return null
        val male=p.sex==EquationSex.MALE
        val c=if(male) arrayOf(
            doubleArrayOf(753.07,6.50,14.10),doubleArrayOf(581.47,8.30,14.94),
            doubleArrayOf(1004.82,6.52,15.91),doubleArrayOf(-517.88,15.61,19.11)
        ) else arrayOf(
            doubleArrayOf(584.90,5.72,11.71),doubleArrayOf(575.77,6.60,12.14),
            doubleArrayOf(710.25,6.54,12.34),doubleArrayOf(511.83,9.07,12.56)
        )
        val (offset,height,weight)=c[p.activity.ordinal]
        val daily=offset-(if(male)10.83 else 7.01)*p.age+height*p.heightCm+weight*p.weightKg
        val resting=10*p.weightKg+6.25*p.heightCm-5*p.age+(if(male)5 else -161)
        return Targets(resting.roundToInt(),daily.roundToInt(),(0.8*p.weightKg).roundToInt(),(0.014*daily).roundToInt())
    }

    fun compare(request: OfferRequest, now: Long): OfferResult {
        val options=request.offers.map { offer ->
            val problems=buildList {
                if(offer.spec!=request.spec)add("规格不同")
                if(offer.itemCents<offer.minimumCents)add("未达起订金额")
                if(offer.validUntil==null)add("有效期未确认") else if(offer.validUntil<now)add("报价已过期")
            }
            PricedOption(offer,offer.itemCents+offer.packingCents+offer.deliveryCents-offer.confirmedDiscountCents,
                problems.isEmpty(),problems)
        }
        val eligible=options.filter { it.eligible }.sortedBy { it.totalCents }
        val fastest=eligible.mapNotNull { it.offer.etaMinutes }.minOrNull()
        return OfferResult(now,options,eligible.filter { it.totalCents==eligible.first().totalCents },
            eligible.filter { fastest!=null && it.offer.etaMinutes==fastest },eligible.filter { it.offer.fulfillment=="PICKUP" })
    }
}
