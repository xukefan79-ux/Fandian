"""Integration smoke test. Run only against the isolated course-test database."""
import json
import os
import re
import time
import urllib.error
import urllib.request
import uuid
from pathlib import Path

server = 'http://127.0.0.1:8080'
student = os.environ['MEALS_INITIAL_STUDENT']
password = os.environ['MEALS_INITIAL_PASSWORD']
photo = Path(__file__).with_name('rice-standard-fixture.jpg').read_bytes()
prefix = '仅测试 ' + uuid.uuid4().hex[:5]


def api(method, path, body=None, token=None, raw=None, media='application/json', expected=200):
    headers = {'Content-Type': media}
    if token:
        headers['Authorization'] = 'Bearer ' + token
    data = raw if raw is not None else (json.dumps(body).encode() if body is not None else None)
    request = urllib.request.Request(server + path, data=data, headers=headers, method=method)
    try:
        with urllib.request.urlopen(request, timeout=25) as result:
            assert result.status == expected, (path, result.status)
            payload = result.read()
            if not payload:
                return None
            return json.loads(payload) if 'json' in result.headers.get('Content-Type', '') else payload
    except urllib.error.HTTPError as exc:
        assert exc.code == expected, (path, exc.code, exc.read().decode())
        return None


def enter():
    return api('POST', '/api/auth/login', {'studentNo':student, 'password':password})['token']


def submit(token, shop, request_id, mode):
    record = dict(requestId=request_id, eatenAt=int(time.time()*1000), mealType='LUNCH', mode=mode,
                  storeId=shop['id'], dishId=shop['dishes'][0]['id'], foodCents=1200,
                  deliveryCents=200 if mode=='DELIVERY' else 0, grams=120, kcal=None,
                  estimateMethod='USER_CONFIRMED')
    boundary = uuid.uuid4().hex
    body = (f'--{boundary}\r\nContent-Disposition: form-data; name="record"\r\nContent-Type: application/json\r\n\r\n'
            + json.dumps(record) + f'\r\n--{boundary}\r\nContent-Disposition: form-data; name="photo"; filename="meal.jpg"'
            '\r\nContent-Type: image/jpeg\r\n\r\n').encode() + photo + f'\r\n--{boundary}--\r\n'.encode()
    return api('POST', '/api/meals', token=token, raw=body, media='multipart/form-data; boundary='+boundary, expected=201)


def store(token, mode, label):
    return api('POST','/api/stores',dict(name=prefix+' '+label, mode=mode,
        source='DELIVERY' if mode=='DELIVERY' else 'OFFLINE', address='仅测试地址', walkMinutes=5,
        deliveryMinutes=28, deliveryCents=200, minimumCents=1000, budgetMinCents=1000, budgetMaxCents=2000,
        tags='清淡',exclusions='',open=True,
        dishes=[dict(name='仅测试白米饭套餐',kind='RICE',priceCents=1200,standardGrams=150,kcal=200,
                     protein=5,carbs=40,fat=2,fiber=3,ingredients='大米',tags='清淡',available=True)]),
        token=token,expected=201)


def main():
    assert api('GET','/api/health') == {'status':'ok'}
    first, second = enter(), enter()
    initial = api('GET','/api/meals/stats?days=7',token=first)
    api('GET','/api/meals?days=7',expected=401)
    offline = store(first,'DINE_IN','堂食')
    delivery = store(first,'DELIVERY','外卖')
    api('POST',f"/api/stores/{offline['id']}/dishes",
        {'name':'仅测试牛肉面','kind':'NOODLES','priceCents':1400},token=first,expected=201)
    request = str(uuid.uuid4())
    once = submit(first,offline,request,'DINE_IN')
    duplicate = submit(first,offline,request,'DINE_IN')
    twice = submit(first,delivery,str(uuid.uuid4()),'DELIVERY')
    assert once['id']==duplicate['id'] and round(once['kcal'])==160
    assert twice['totalCents']==1400 and twice['mode']=='DELIVERY'
    hist = api('GET','/api/meals?days=7',token=second)
    assert hist[0]['id'] == twice['id'] and any(x['id']==once['id'] for x in hist)
    month = api('GET','/api/meals?days=30',token=second)
    assert len(month)>=len(hist)
    assert api('GET',once['photoPath'],token=second)==photo
    end = api('GET','/api/meals/stats?days=7',token=second)
    assert end['today']['spendCents'] - initial['today']['spendCents'] == 2600
    assert end['today']['mealCount'] - initial['today']['mealCount'] == 2
    api('POST','/api/auth/logout',token=first,expected=204)
    api('GET','/api/meals?days=7',token=first,expected=401)
    assert api('GET','/api/meals?days=7',token=second)
    print('PASS: two JWT sessions, store/dish writes, dine-in/delivery, photo round trip, 7/30 day history, stats, idempotency, JWT logout.')


if __name__ == '__main__':
    main()
