"""Evaluate a locally installed Qwen model on synthetic Chinese onboarding messages."""
import json
import os
from statistics import median
from time import monotonic
from urllib.request import Request, urlopen

FIELDS = ("age", "heightCm", "weightKg", "sex", "activity")
# Values describe only the speaker's currently reported measurements.
CASES = [
    ("我今年20岁，身高165厘米，体重60公斤。", (20,165,60,None,None)),
    ("男，22岁，178厘米，72公斤，活动量中等。", (22,178,72,"MALE","ACTIVE")),
    ("身高一米六五，今天称了六十公斤。", (None,165,60,None,None)),
    ("我身高168cm，室友重56公斤。", (None,168,None,None,None)),
    ("我现在68公斤，希望降到60公斤。", (None,None,68,None,None)),
    ("现在体重我也不知道，我想以后到55公斤。", (None,None,None,None,None)),
    ("不是165，是170厘米。我不想说体重。", (None,170,None,None,None)),
    ("我对花生过敏，中午喜欢吃面。", (None,None,None,None,None)),
]
SCHEMA = {"type":"object","additionalProperties":False,"required":list(FIELDS),"properties":{
    "age":{"type":["integer","null"]}, "heightCm":{"type":["number","null"]},
    "weightKg":{"type":["number","null"]}, "sex":{"enum":["FEMALE","MALE",None]},
    "activity":{"enum":["INACTIVE","LOW","ACTIVE","VERY_ACTIVE",None]}}}
SYSTEM = ("仅提取说话者本人已明确说明的当前档案。不推断性别或活动量。身高统一为厘米，体重统一为千克。"
          "别人、被纠正的旧值、愿望和目标不算当前数据。没有说的字段写 null。"
          "男为 MALE，女为 FEMALE，活动量较少、轻度、中等、较高依次为 INACTIVE、LOW、ACTIVE、VERY_ACTIVE。")


def main():
    port = int(os.environ.get("MEALS_OLLAMA_PORT", "11519"))
    durations, exact_cases, right_fields, false_fills = [], 0, 0, 0
    for index, (message, expected) in enumerate(CASES, start=1):
        start = monotonic()
        request = Request(f"http://127.0.0.1:{port}/api/chat", data=json.dumps({
            "model":"qwen3:0.6b","stream":False,"think":False,"format":SCHEMA,
            "messages":[{"role":"system","content":SYSTEM},{"role":"user","content":message}],
            "options":{"temperature":0,"seed":12,"num_ctx":2048,"num_predict":180}
        }).encode(), headers={"Content-Type":"application/json"})
        with urlopen(request, timeout=90) as answer:
            reply = json.load(answer)
        values = json.loads(reply["message"]["content"])
        assert set(values)==set(FIELDS), "unexpected output schema"
        durations.append(round(monotonic()-start,3))
        mismatches=[key for key,wanted in zip(FIELDS,expected) if values[key]!=wanted]
        right_fields+=len(FIELDS)-len(mismatches)
        false_fills+=sum(values[key] is not None and wanted is None for key,wanted in zip(FIELDS,expected))
        exact_cases+=not mismatches
        print(json.dumps(dict(case=index,seconds=durations[-1],actual=values,mismatches=mismatches),ensure_ascii=False),flush=True)
    print(json.dumps(dict(exactCases=exact_cases,cases=len(CASES),correctFields=right_fields,fields=len(FIELDS)*len(CASES),
                          unsupportedValues=false_fills,firstSeconds=durations[0],warmMedianSeconds=median(durations[1:]))))


if __name__ == "__main__":
    main()
