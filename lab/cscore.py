import json, re, sys
from collections import Counter
def norm(t):
    t=re.sub(r'\\[[^\\]]*\\]',' ',t); t=re.sub(r'[\\u064B-\\u0652\\u0640]','',t)
    t=re.sub('[إأآا]','ا',t).replace('ى','ي').replace('ة','ه')
    t=re.sub(r'[^\\w\\s]',' ',t); return t.split()
words=json.load(open('cons_words.json',encoding='utf-8'))
exp=Counter(norm(w)[0] for w,_ in words)
hyp=Counter(norm(open(sys.argv[1],encoding='utf-8').read()))
hits=sum(min(hyp[w],c) for w,c in exp.items())
print(f"الحروف المتقاربة: {hits}/{sum(exp.values())} = {hits*100/sum(exp.values()):.0f}%")
