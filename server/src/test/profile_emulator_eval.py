"""Run after forwarding a test emulator's local llama-server port to this computer."""
import argparse
import json,statistics,time,subprocess
from urllib.request import Request,urlopen
from profile_evidence_eval import HOLDOUT,FIELDS,SCHEMA,SYSTEM,guarded

parser=argparse.ArgumentParser()
parser.add_argument('--port',type=int,required=True,help='Local ADB forward to the Android llama-server')
parser.add_argument('--adb',default='adb')
parser.add_argument('--serial',required=True)
args=parser.parse_args()
assert args.serial.startswith('emulator-')
port=args.port
adb=[args.adb,'-s',args.serial]
assert subprocess.check_output(adb+['shell','cmd','connectivity','airplane-mode'],text=True).strip()=='enabled'
assert not subprocess.check_output(adb+['reverse','--list'],text=True).strip()
pid=int(subprocess.check_output(adb+['shell','pidof','llama-server'],text=True))
comm=subprocess.check_output(adb+['shell','readlink','/proc/'+str(pid)+'/exe'],text=True).strip()
assert comm=='/data/local/tmp/fandian-llm-b13171/llama-server'
url='http://127.0.0.1:'+str(port)
with urlopen(url+'/health',timeout=10) as r:assert json.load(r)['status']=='ok'
times=[];exact=right=unsupported=0
for i,(text,expected) in enumerate(HOLDOUT,1):
    data={'model':'qwen3-0.6b.gguf','stream':False,'temperature':0,'seed':12,'max_tokens':250,
          'chat_template_kwargs':{'enable_thinking':False},'messages':[{'role':'system','content':SYSTEM},{'role':'user','content':text}],
          'response_format':{'type':'json_schema','json_schema':{'name':'profile_fields','schema':SCHEMA}}}
    start=time.monotonic()
    req=Request(url+'/v1/chat/completions',headers={'Content-Type':'application/json'},data=json.dumps(data).encode())
    with urlopen(req,timeout=110) as r:response=json.load(r)
    elapsed=time.monotonic()-start
    facts=json.loads(response['choices'][0]['message']['content'])['facts']
    out=guarded(text,facts)
    wrong=[k for k,x in zip(FIELDS,expected) if out[k]!=x]
    unsupported+=sum(out[k] is not None and x is None for k,x in zip(FIELDS,expected))
    exact+=not wrong;right+=len(FIELDS)-len(wrong);times.append(elapsed)
    print(json.dumps(dict(case=i,seconds=round(elapsed,3),actual=out,mismatches=wrong),ensure_ascii=False),flush=True)
print(json.dumps(dict(exactCases=exact,cases=len(HOLDOUT),correctFields=right,fields=len(HOLDOUT)*len(FIELDS),unsupportedValues=unsupported,medianSeconds=round(statistics.median(times),3),maxSeconds=round(max(times),3))),flush=True)
