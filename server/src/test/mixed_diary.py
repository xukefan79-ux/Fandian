"""Local 1.2.0 smoke test using an existing QA account. No account creation."""
import time
import uuid
import smoke

def main():
    smoke.server = "http://127.0.0.1:18092"
    first, second = smoke.enter(), smoke.enter()
    def api(method, path, body=None, token=first, expected=200):
        return smoke.api(method, path, body, token, expected=expected)
    try:
        report = api("GET", "/api/intake?days=1")
        path = "/api/food-diary/" + str(uuid.uuid4())
        parts = [dict(name="米饭", amount=213, unit="g", eatenPercent=50),
                 dict(name="自配饮品", amount=200, unit="ml", eatenPercent=100, labelKcal=80.5)]
        kcal = 218.95
        food = dict(name="演示混合餐", amount=1, unit="meal", eatenAt=int(time.time()*1000), occasion="晚餐",
                    kcal=kcal, priceCents=1600, source="PHOTO_ESTIMATE", note="已逐项确认", parts=parts)
        def put(value, rev=0, expected=200):
            return api("PUT",path,dict(baseRevision=rev, food=value),expected=expected)
        for invalid in (dict(food,parts=[]),dict(food,amount=2),dict(food,unit="ml"),
                        dict(food,parts=[dict(parts[1], eatenPercent=0)]),
                        dict(food,parts=[dict(parts[1], labelKcal=-20)])):
            put(invalid,expected=400)
        saved = put(food)
        assert put(food)==saved
        assert api("GET",path,token=second)==saved
        assert saved["food"]["parts"][0]["eatenPercent"]==50
        assert saved["food"]["parts"][1]["labelKcal"]==80.5
        assert not any(x["id"]==saved["id"] for x in api("GET","/api/food-diary",token=second))
        assert sum(x["id"]==saved["id"] for x in api("GET","/api/food-diary?includeParts=true",token=second))==1
        after = api("GET","/api/intake?days=1",token=second)
        assert after["directRecords"]==report["directRecords"]+1
        assert abs(after["kcal"]["total"]-report["kcal"]["total"]-kcal)<.001
        assert after["protein"]["missing"]==report["protein"]["missing"]+1
        put(dict(food,kcal=230),rev=1)
        put(dict(food,kcal=240),rev=1,expected=409)
        print("PASS mixed-unit readback, ratio, label kcal, retry, invalid parts, legacy list, meal count, missing nutrients and edit conflict")
    finally:
        for token in (first,second):
            api("POST","/api/auth/logout",token=token,expected=204)

if __name__=="__main__":
    main()
