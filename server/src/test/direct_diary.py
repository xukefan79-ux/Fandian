"""Integration test for the isolated localhost database. Requires a single disposable invitation."""
import os
import secrets
import time
import uuid
from concurrent.futures import ThreadPoolExecutor
import smoke

def main():
    smoke.server = "http://127.0.0.1:18092"
    api = smoke.api
    account = "qa_" + uuid.uuid4().hex[:12]
    register = dict(studentNo=account, password=secrets.token_urlsafe(18), invite=os.environ["MEALS_TEST_INVITE"])
    api("POST","/api/auth/register",dict(register,invite="invalid"),expected=400)
    api("POST","/api/auth/register",dict(register,studentNo=smoke.student),expected=409)
    owner = api("POST","/api/auth/register",register,expected=201)["token"]
    api("POST","/api/auth/register",dict(register,studentNo=account+"b"),expected=400)
    other = smoke.enter()
    mobile = api("POST","/api/auth/login",{k:register[k] for k in ("studentNo","password")})["token"]
    endpoint = "/api/food-diary/" + str(uuid.uuid4())
    food=dict(name="拿铁",amount=300,unit="ml",eatenAt=int(time.time()*1000),occasion="加餐",kcal=176.7,
              priceCents=850,source="MANUAL",note="额外加糖 10 克")
    def save(rev, value, token=owner, expected=200):
        return api("PUT",endpoint,dict(baseRevision=rev,food=value),token,expected=expected)
    api("GET",endpoint,expected=401)
    save(0,dict(food,amount=0),expected=400)
    with ThreadPoolExecutor(max_workers=4) as pool:
        creates=list(pool.map(lambda _: save(0,food),range(4)))
    assert all(r["revision"]==1 for r in creates)
    assert api("GET",endpoint,token=mobile)["food"]["kcal"]==176.7
    api("GET",endpoint,token=other,expected=404)
    save(1,food,other,404)
    corrected = dict(food,kcal=180,source="LABEL")
    assert save(1,corrected,mobile)["revision"]==2
    assert save(1,corrected,mobile)["revision"]==2
    save(1,dict(food,kcal=165),expected=409)
    save(0,food,expected=409)
    report=api("GET","/api/intake?days=1",token=owner)
    assert report["directRecords"]==1 and report["kcal"]==dict(total=180,missing=0)
    assert report["sodiumMg"]==dict(total=0,missing=1) and report["priceCents"]["total"]==850
    rows=api("GET","/api/food-diary?days=7",token=owner)
    assert len(rows)==1 and rows[0]["food"]["source"]=="LABEL"
    api("GET","/api/food-diary?days=31",token=owner,expected=400)
    api("GET","/api/intake?days=2",token=owner,expected=400)
    # Original menu records are also represented exactly once in the new summary.
    shop=smoke.store(owner,"DINE_IN","堂食")
    meal=smoke.submit(owner,shop,str(uuid.uuid4()),"DINE_IN")
    report=api("GET","/api/intake?days=7",token=mobile)
    assert report["menuRecords"]==1 and report["directRecords"]==1
    assert report["kcal"]["total"]==180+meal["kcal"]
    now=int(time.time()*1000)
    offer=dict(platform="美团",fulfillment="DELIVERY",spec="300 克标准份",source="MENU",observedAt=now-1000,
               validUntil=now+60000,itemCents=1200,packingCents=100,deliveryCents=200,
               minimumCents=1000,confirmedDiscountCents=200,etaMinutes=30)
    offers=[offer,dict(offer,platform="自取",fulfillment="PICKUP",deliveryCents=0,etaMinutes=10),
            dict(offer,platform="过期",validUntil=now-500),dict(offer,platform="门槛",minimumCents=2000),
            dict(offer,platform="不同规格",spec="150 克"),dict(offer,platform="未知",validUntil=None)]
    request=dict(spec=offer["spec"],offers=offers)
    compare=api("POST","/api/prices/compare",request,owner)
    assert [o["eligible"] for o in compare["options"]]==[True,True,False,False,False,False]
    assert compare["cheapest"]==compare["pickup"]==compare["fastest"]
    assert compare["cheapest"][0]["totalCents"]==1100 and compare["options"][0]["totalCents"]==1300
    tie=api("POST","/api/prices/compare",dict(spec=offer["spec"],offers=[offer,dict(offer,platform="另一平台")]),owner)
    assert len(tie["cheapest"])==len(tie["fastest"])==2
    no_valid=api("POST","/api/prices/compare",dict(spec=offer["spec"],offers=offers[2:]),owner)
    assert not any(no_valid[k] for k in ("cheapest","fastest","pickup"))
    assert len(api("GET","/api/food-diary",token=owner))==1
    print("PASS price totals, delivery minimum, same portion, validity, ties, time, pickup and comparison without recording.")
    for token in (owner, mobile, other):
        api("POST","/api/auth/logout",token=token,expected=204)
        api("GET",endpoint,token=token,expected=401)
    print("PASS single-use invite, duplicate-account rollback, two users, multiple sessions, concurrent creates, edit retries, conflict, scoped history, totals, unknown nutrients and logout.")
if __name__=="__main__":
    main()
