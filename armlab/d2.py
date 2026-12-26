import sys; sys.path[:0]=["/tmp/lab","/tmp/lab"]
import random,numpy as np,cv2,papers2 as Q,read as R,cedit as E
def page(lv,i):
    up=lv.endswith('+'); lv=lv.rstrip('+'); rng=random.Random(i*31+len(lv)); face=Q.FACES[(i*5+len(lv))%len(Q.FACES)]; sty=Q.STY[i%len(Q.STY)]; size=rng.choice([26,30,34,40,48]); a,w=Q.letter(i,face,size,i,sty); b,g=Q.shoot(a,lv,rng,np.random.default_rng(i)); p,M,v=R.flat(b) if lv not in('near','clean') else (b,None,1)
    if up and max(p.shape[:2])<2400: k=min(2.5,2400/max(p.shape[:2])); p=cv2.resize(p,None,fx=k,fy=k,interpolation=cv2.INTER_CUBIC)
    return p,(face,sty,size)
if __name__=='__main__':
    lv,i,word,new=sys.argv[1],int(sys.argv[2]),sys.argv[3],sys.argv[4]; p,inf=page(lv,i); pg=E.Page(p); print(inf)
    for l in pg.lines:
        for j,x in enumerate(l.words):
            if word==x.text: print(x.text,[w.text for w in l.words],E.compose(pg,l,{j:new}),pg.trace)
