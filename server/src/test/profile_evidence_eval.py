"""Local prototype. Each field must cite an exact fragment of a current first-person claim."""
import json
import re
import os
from urllib.request import Request,urlopen
from profile_model_eval import CASES, FIELDS

HOLDOUT=[
 ("我19岁，身高1.72米，体重128斤。",(19,172,64,None,None)),
 ("我是女生，活动量轻度，其他暂时不填。",(None,None,None,"FEMALE","LOW")),
 ("我是男生。我弟弟今年19岁，体重50公斤。",(None,None,None,"MALE",None)),
 ("我以前70公斤，现在63公斤，想减到58公斤。",(None,None,63,None,None)),
 ("室友说她身高160厘米。我今年23岁。",(23,None,None,None,None)),
 ("体重65公斤左右，身高一时想不起来。",(None,None,65,None,None)),
 ("我希望到一米八，现在还没量身高。",(None,None,None,None,None)),
 ("我今年21岁。我喜欢跑步，但没有评估活动量。",(21,None,None,None,None))]
SCHEMA={"type":"object","required":["facts"],"properties":{"facts":{"type":"array","items":{"type":"object",
 "required":["field","quote"],"properties":{"field":{"type":"string","enum":list(FIELDS)},"quote":{"type":"string"}}}}}}
SYSTEM=("你是中文档案摘录员。只摘录本人明确说明的当前年龄、身高、体重、性别、活动等级。每条仅含 field 和 quote。"
"quote 必须逐字复制原句中能证明该项的最短词组，保留单位。如“20岁”“身高1.7米”“男生”“活动量中等”。"
"不得添加数字，不要换算。别人、目标、过去值、被否定或更正的值全部跳过。没有符合的字段时返回空的 facts 数组。")
OTHER=re.compile("室友|舍友|弟弟|哥哥|姐姐|妹妹|同学|朋友|家人|爸爸|妈妈|对象|我爸|我妈|他|她")
NONCURRENT=re.compile("目标|想减到|想增到|希望|想到|以后到|以前|原来|过去|曾经|不是|没量|记不清|不确定|猜|不清楚|不知道|多少|大概会")
def own_clauses(text):
    owner=True
    result=[]
    for clause in re.split(r'[，,。；;！!?？]',text):
        if not clause: continue
        if OTHER.search(clause):
            owner=False
            continue
        if clause.startswith(('我','本人','现在','目前')): owner=True
        if owner and not NONCURRENT.search(clause):result.append(clause)
    return result
def chinese(s):
    if re.fullmatch(r'\d+(?:\.\d+)?',s): return float(s)
    table={ch:i for i,ch in enumerate("零一二三四五六七八九")}; table['两']=2
    if "十" in s:
        a,b=s.split("十",1)
        if (a and a not in table) or (b and b not in table):return None
        return 10*(table[a] if a else 1)+(table[b] if b else 0)
    if all(c in table for c in s) and s:return int(''.join(str(table[c]) for c in s))
    return None
NUM=r'(\d+(?:\.\d+)?|[一二两三四五六七八九十零]+)'
def match(field,quote):
    if field=="sex":
        terms=[v for w,v in [('男','MALE'),('女','FEMALE')] if w in quote]
        return terms[0] if len(terms)==1 else None
    if field=="activity":
        return next((v for w,v in [('较少','INACTIVE'),('轻度','LOW'),('中等','ACTIVE'),('较高','VERY_ACTIVE')] if w in quote),None)
    text=quote.lower().replace(' ','')
    if field=='age': pattern=NUM+'岁'
    elif field=='weightKg':pattern=NUM+'(公斤|千克|kg|斤)'
    else:
        short=re.search(r'([一二])米([零一二三四五六七八九]{1,2})(?![一二三四五六七八九十])',text)
        if short:return round(chinese(short[1])*100+chinese(short[2])*(10 if len(short[2])==1 else 1),2)
        pattern=NUM+'(厘米|公分|cm|米|m)'
    hits=list(re.finditer(pattern,text))
    if len(hits)!=1:return None
    m=hits[0];value=chinese(m[1])
    if value is None:return None
    if field=='heightCm' and m[2] in ('米','m'):value*=100
    if field=='weightKg' and m[2]=='斤':value/=2
    lo,hi={'age':(19,100),'heightCm':(120,230),'weightKg':(35,250)}[field]
    return round(value,2) if lo<=value<=hi else None
def guarded(text,facts):
    clauses=own_clauses(text)
    values={k:set() for k in FIELDS}
    for item in facts:
        key=item['field'];quote=item['quote'].strip()
        if key not in values or not quote:continue
        for clause in clauses:
            if quote not in clause:continue
            if key=='activity' and '活动' not in clause:continue
            v=match(key,quote)
            if v is not None:values[key].add(v)
    return {k:(next(iter(s)) if len(s)==1 else None) for k,s in values.items()}
def main():
    port=int(os.environ.get('MEALS_OLLAMA_PORT','11519'))
    for label,cases in [('original',CASES),('heldOut',HOLDOUT)]:
        exact=right=unsupported=0
        for i,(text,wanted) in enumerate(cases,1):
            req=Request(f'http://127.0.0.1:{port}/api/chat',headers={'Content-Type':'application/json'},data=json.dumps({
             'model':'qwen3:0.6b','stream':False,'think':False,'format':SCHEMA,
             'messages':[{'role':'system','content':SYSTEM},{'role':'user','content':text}],
             'options':{'seed':12,'temperature':0,'num_ctx':2048,'num_predict':250}
            }).encode())
            with urlopen(req,timeout=60) as response: facts=json.loads(json.load(response)['message']['content'])['facts']
            out=guarded(text,facts)
            wrong=[k for k,x in zip(FIELDS,wanted) if out[k]!=x]
            right+=5-len(wrong);exact+=not wrong
            unsupported+=sum(out[k] is not None and x is None for k,x in zip(FIELDS,wanted))
            print(json.dumps(dict(set=label,case=i,facts=facts,actual=out,mismatches=wrong),ensure_ascii=False),flush=True)
        print(json.dumps(dict(set=label,exactCases=exact,cases=len(cases),correctFields=right,fields=len(cases)*5,unsupportedValues=unsupported)),flush=True)
if __name__=='__main__':main()
