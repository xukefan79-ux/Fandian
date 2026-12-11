"""Twenty distinct, pre-seeded synthetic identities on a loopback-only QA database."""
from concurrent.futures import ThreadPoolExecutor
from uuid import uuid4
import smoke


def main():
    smoke.server = 'http://127.0.0.1:18096'
    assert smoke.student == 'room-fixture-00'
    def login(i):
        return smoke.api('POST','/api/auth/login',dict(studentNo=f'room-fixture-{i:02}',password=smoke.password))['token']
    with ThreadPoolExecutor(max_workers=6) as pool:
        tokens=list(pool.map(login,range(21)))
    def api(method,path,body=None,user=0,expected=200):
        return smoke.api(method,'/api/rooms'+path,body,token=tokens[user],expected=expected)
    def parallel(jobs):
        with ThreadPoolExecutor(max_workers=12) as pool:
            return list(pool.map(lambda f:f(),jobs))
    room='/'+str(uuid4())
    def submit(item,**kw):
        return api('POST',room+'/candidates',item,**kw)
    def pick(user,choice,old=None,expected=200):
        return api('PUT',room+'/vote',dict(choiceId=choice,expectedChoiceId=old),user,expected)
    try:
        smoke.api('GET','/api/rooms',expected=401)
        created=parallel([lambda:api('PUT',room,dict(title='周五测试午餐'))]*4)
        assert all(view==created[0] for view in created)
        code=created[0]['joinCode']
        api('GET',room,user=1,expected=404)
        api('PUT',room,dict(title='周五测试午餐'),user=1,expected=409)
        api('POST','/join',dict(code='0000000000000000'),user=1,expected=404)
        parallel([lambda u=u:api('POST','/join',dict(code=code),user=u) for u in range(1,20)])
        assert api('POST','/join',dict(code=code),user=1)['members']==20
        api('POST','/join',dict(code=code),user=20,expected=409)
        assert all(x['id']!=room[1:] for x in api('GET','',user=20))
        assert any(x['id']==room[1:] for x in api('GET','',user=5))
        a=dict(shop='测试窗口Ａ',dish='牛肉面',spec='大  份')
        b=dict(shop='测试窗口A',dish='牛肉面',spec='大 份')
        parallel([lambda u=u:submit(a if u%2 else b,user=u) for u in range(20)])
        assert len(api('GET',room)['choices'])==1
        api('POST',room+'/start',expected=409)
        submit(dict(b,spec='小份'));submit(dict(b,shop='另一窗口'))
        choices=[c['id'] for c in api('GET',room)['choices']]
        assert len(choices)==3
        api('POST',room+'/start',user=5,expected=403)
        assert api('POST',room+'/start')['phase']=='VOTING'
        submit(dict(b,spec='中份'),expected=409)
        assert len(submit(b)['choices'])==3
        api('POST',room+'/draw',dict(number=1),expected=409)
        api('POST',room+'/close',dict(expectedBallots=0,acceptPartial=True),expected=409)
        pick(19,999999999,expected=400)
        pick(0,choices[1]);pick(0,choices[0],choices[1])
        pick(0,choices[2],choices[1],409)
        parallel([lambda u=u:pick(u,choices[0] if u<10 else choices[1]) for u in range(1,20)])
        assert pick(0,choices[0])['ballots']==20
        api('POST',room+'/close',dict(expectedBallots=19),expected=409)
        api('POST',room+'/close',dict(expectedBallots=20),user=1,expected=403)
        tie=api('POST',room+'/close',dict(expectedBallots=20))
        assert tie['phase']=='DRAW' and tie['winnerId'] is None
        assert set(tie['tiedChoices'])==set(choices[:2])
        assert 'sealed' not in str(tie).lower()
        api('POST',room+'/draw',dict(number=3),expected=400)
        draws=parallel([lambda u=u:api('POST',room+'/draw',dict(number=u%2+1),user=u) for u in range(20)])
        assert len({(r['winnerId'],r['chosenCard']) for r in draws})==1
        assert draws[0]['winnerId'] in choices[:2] and all(r['phase']=='DONE' for r in draws)
        for u in range(20):
            view=api('GET',room,user=u)
            assert view['winnerId']==draws[0]['winnerId'] and view['ballots']==20
            assert view['myChoice']==choices[0 if u<10 else 1]
        api('GET',room,user=20,expected=404)
        pick(0,choices[2],choices[0],409)
        # New independent election. Finish early only after the host confirms the latest count.
        room='/'+str(uuid4())
        code=api('PUT',room,dict(title='提前结束测试'))['joinCode']
        api('POST','/join',dict(code=code),user=1)
        submit(a);submit(dict(b,dish='米饭'))
        choices=[c['id'] for c in api('POST',room+'/start')['choices']]
        pick(0,choices[0])
        api('POST',room+'/close',dict(expectedBallots=1),expected=409)
        done=api('POST',room+'/close',dict(expectedBallots=1,acceptPartial=True))
        assert done['winnerId']==choices[0] and done['phase']=='DONE' and not done['tiedChoices']
        assert api('POST',room+'/close',dict(expectedBallots=1,acceptPartial=True))==done
        api('POST',room+'/draw',dict(number=1),expected=409)
        print('PASS 20 members; 21st excluded; normalized proposals merged; different specs and shops retained; duplicate votes, stale edits, early close, tied-only draw, concurrent reveals, same result at 20 clients, outsider isolation.')
    finally:
        for token in tokens:smoke.api('POST','/api/auth/logout',token=token,expected=204)


if __name__=='__main__':
    main()
