"""Exercise menu imports against the isolated QA database and one existing account."""
import datetime, uuid
from concurrent.futures import ThreadPoolExecutor
import smoke

def main():
    smoke.server="http://127.0.0.1:18092"
    owner, second=smoke.enter(),smoke.enter()
    try:
        def api(method,path,body=None,expected=200,token=owner):
            return smoke.api(method,path,body,token=token,expected=expected)
        name="演示 · 导入回归 "+uuid.uuid4().hex[:8]
        shop=api("POST","/api/stores",dict(name=name,mode="DINE_IN",source="OFFLINE",address="仅测试",walkMinutes=180,open=True,dishes=[]),201)
        before=api("GET","/api/intake?days=1")
        today=datetime.datetime.now(datetime.timezone(datetime.timedelta(hours=8))).date()
        rows=[dict(name="酸菜面",spec="300 g",kind="NOODLES",priceCents=1250),dict(name="酸菜面",spec="大份",kind="NOODLES",priceCents=1550)]
        payload=dict(origin="SCREENSHOT",observedOn=str(today),expectedUpdatedAt=shop["updatedAt"],items=rows)
        endpoint="/api/stores/"+str(shop["id"])+"/menu-imports/"
        key=str(uuid.uuid4())
        def submit(body,expected=200,k=key):
            return api("PUT",endpoint+k,body,expected)
        submit(dict(payload,items=[rows[0],dict(rows[0],spec="300克")]),400)
        submit(dict(payload,items=[rows[0],dict(rows[1],priceCents=-1)]),400)
        api("PUT",endpoint+key,payload,401,token=None)
        with ThreadPoolExecutor(max_workers=3) as pool:
            saved=list(pool.map(lambda _:submit(payload),range(3)))
        assert all(r==saved[0] for r in saved)
        stored=saved[0]; assert len(stored["dishes"])==2
        assert stored["dishes"][0]["standardGrams"]==300 and stored["dishes"][0]["menuSource"]==dict(spec="300克",origin="SCREENSHOT",observedOn=str(today))
        assert next(s for s in api("GET","/api/stores",token=second) if s["id"]==shop["id"])==stored
        submit(dict(payload,origin="ON_SITE"),409)
        updated=dict(payload,expectedUpdatedAt=stored["updatedAt"],items=[dict(rows[0],priceCents=1150)])
        submit(dict(updated,observedOn=str(today-datetime.timedelta(days=1))),409,str(uuid.uuid4()))
        prior_day=str(today-datetime.timedelta(days=1))
        drink=dict(name="原味酸奶",spec="200 ML",kind="SOUP",priceCents=450)
        submit(dict(updated,observedOn=prior_day,items=[drink,rows[0]]),409,str(uuid.uuid4()))
        after_rollback=next(s for s in api("GET","/api/stores",token=second) if s["id"]==shop["id"])
        assert after_rollback==stored
        submit(dict(updated,items=[drink,dict(drink,spec="200毫升")]),400,str(uuid.uuid4()))
        new=submit(dict(updated,items=updated["items"]+[drink]),k=str(uuid.uuid4()))
        assert len(new["dishes"])==3 and new["dishes"][0]["id"]==stored["dishes"][0]["id"] and new["dishes"][0]["priceCents"]==1150
        yogurt=next(d for d in new["dishes"] if d["name"]=="原味酸奶")
        assert yogurt["menuSource"]["spec"]=="200毫升" and yogurt.get("standardGrams") is None
        submit(updated,409,str(uuid.uuid4()))
        assert api("GET","/api/intake?days=1")==before
        print("PASS scoped readback, concurrent retry, distinct specs, canonical grams and millilitres, correction, old date, stale updates, validation rollback, unchanged intake")
    finally:
        for token in (owner,second):smoke.api("POST","/api/auth/logout",token=token,expected=204)
if __name__=="__main__":main()
