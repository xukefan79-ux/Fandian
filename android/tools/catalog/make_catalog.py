import numpy as np,onnxruntime as ort, csv, json, os
from pathlib import Path
from tokenizers import Tokenizer

os.chdir(Path(__file__).resolve().parent)
dest=Path('../../app/src/main/assets/food')
assert dest.is_dir()
foods={int(r['fdc_id']):r['description'] for r in csv.DictReader(open('sr-food.csv'))}
rows=[x.split('|') for x in Path('catalog.tsv').read_text().splitlines() if x]
nutri={int(r[1]):{} for r in rows}
for row in csv.DictReader(open('sr-nutrient.csv')):
 i=int(row['fdc_id']);n=int(row['nutrient_id'])
 if i in nutri and n in (1008,1003,1005,1004,1079):nutri[i][n]=float(row['amount'])
so=ort.SessionOptions();so.intra_op_num_threads=2;so.inter_op_num_threads=1
def session(f):return ort.InferenceSession(f,so,providers=['CPUExecutionProvider'])
text=session('mirror-text.onnx')
t=Tokenizer.from_file('tokenizer.json')
def unit(x):return x/np.linalg.norm(x)
def encode(s):
 ids=np.array([t.encode(s).ids],np.int64)
 return unit(text.run(None,{'input_ids':ids})[0][0])
out=[];vectors=[];drink=False
for name,fdc,amt,aliases,ref in rows:
 if name=='白水':drink=True
 if name=='白糖':drink=False
 f=int(fdc);n=nutri[f]
 item={'name':name,'fdc':f,'portion':int(amt),'aliases':aliases.split(','),'drink':drink,'source':foods.get(f,''),'kcal':n.get(1008),'protein':n.get(1003),'carbs':n.get(1005),'fat':n.get(1004),'fiber':n.get(1079)}
 if f and any(v is None for v in item.values()):raise ValueError(name)
 out.append(item)
 for concept in ref.split(';'):
  rep=unit(np.mean([encode(prefix+concept) for prefix in ['a photo of ','a close-up photo of ']],axis=0))
  vectors.append((len(out)-1,rep))
(dest/'catalog.json').write_text(json.dumps(out,ensure_ascii=False,indent=1))
with open(dest/'categories.bin','wb') as f:
 for i,v in vectors:
  f.write(int(i).to_bytes(4,'little'));f.write(v.astype('<f4').tobytes())
print('Categories, prompts',len(out)-1,len(vectors))
