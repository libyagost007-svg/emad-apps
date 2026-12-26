import sys; sys.path[:0]=["/tmp/lab","/tmp/lab"]
import cv2,numpy as np,read as R,cedit as E,re
for n in ('chat','ruled','heading'):
    b=cv2.imread(f'/tmp/lab/{n}.jpg')[...,::-1].copy(); p,M,v=R.flat(b)
    if '+' in sys.argv: k=min(2.5,max(1,2400/max(p.shape[:2]))); p=cv2.resize(p,None,fx=k,fy=k,interpolation=cv2.INTER_LINEAR)
    pg=E.Page(p); no=[]; t=0; hot=0
    for l in pg.lines:
        for j,x in enumerate(l.words):
            if len(re.sub('[^\u0621-\u064a]','',x.text))<3: continue
            t+=1; r,why=E.compose(pg,l,{j:'طرابلس' if 'بنغاز' in x.text else 'بنغازي'}); hot+='بنغاز' in x.text
            if why: no.append((x.text,why))
    print(n,p.shape,'words',t,'بنغازي',hot,'refused',len(no),no[:9],v)
