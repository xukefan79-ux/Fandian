"""Use the existing local QA identity. All modifications target fresh synthetic memory IDs."""
from concurrent.futures import ThreadPoolExecutor
from datetime import date, timedelta
from uuid import uuid4
import smoke


def main():
    smoke.server = 'http://127.0.0.1:18093'
    first, second = smoke.enter(), smoke.enter()
    path = '/api/companion/memories'
    key = str(uuid4())
    one = path + '/' + key
    def payload(kind, detail, base, **more):
        return dict(baseRevision=base, confirmed=True, allergyConfirmed=False,
                    content=dict(kind=kind, detail=detail, throughDay=None)) | more
    def put(session, value, code=200):
        return smoke.api('PUT', one, value, token=session, expected=code)
    def get(session):
        return [x for x in smoke.api('GET', path, token=session) if x['id']==key]
    try:
        smoke.api('GET', path, expected=401)
        original = payload('LIKE', '测试番茄', 0)
        put(first, original | dict(confirmed=False), 400)
        put(first, original | dict(baseRevision=None), 400)
        put(first, payload('ALLERGY','测试花生',0), 400)
        put(first, payload('THIS_MEAL','测试想吃面',0), 400)
        assert get(second)==[]
        with ThreadPoolExecutor(max_workers=4) as pool:
            rows=list(pool.map(lambda token:put(token,original), [first,second,first,second]))
        assert rows.count(rows[0])==4 and rows[0]['revision']==1 and get(second)==[rows[0]]
        update=payload('ALLERGY','测试花生',1,allergyConfirmed=True)
        revised=put(second,update)
        assert revised['revision']==2 and get(first)==[revised]
        assert put(second,update)==revised
        put(first,payload('AVOID','旧端内容',1),409)
        smoke.api('DELETE',one+'?baseRevision=1',token=first,expected=409)
        stage=payload('GOAL','这周多吃蔬菜',2)
        stage['content']['throughDay']=(date.today()-timedelta(days=2)).isoformat()
        put(first,stage,400)
        stage['content']['throughDay']=(date.today()+timedelta(days=7)).isoformat()
        saved=put(first,stage)
        assert saved['revision']==3 and get(second)==[saved]
        for token in [second,first]:
            smoke.api('DELETE',one+'?baseRevision=3',token=token,expected=204)
        put(first,original,409)
        assert get(first)==[] and get(second)==[]
        print('PASS confirmation, allergy reconfirmation, temporary exclusion, concurrent retry, independent sessions, stale edit and forget, deadline, forgotten content stays absent')
    finally:
        for token in [first,second]:
            smoke.api('POST','/api/auth/logout',token=token,expected=204)


if __name__ == '__main__':
    main()
