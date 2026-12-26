# change words on every kind of picture, read the page again: is the new word there, are its neighbours whole, is the old ink gone
import sys; sys.path[:0]=["/tmp/lab","/tmp/lab"]
import random,time,collections,numpy as np,cv2,papers2 as Q,read as R,cedit as E; from d2 import page; from t1 import norm
lv=sys.argv[1]; N=int(sys.argv[2]); tag=sys.argv[3]; C=collections.Counter(); bad=[]; nb=[0,0]; cells=[]
N0=lambda t:norm(t).strip('.,:;()•-')
for i in range(N):
    p,inf=page(lv,i); pg=E.Page(p); rng=random.Random(i); done=[]
    for l in pg.lines:
        al=[j for j,x in enumerate(l.words) if len(N0(x.text))>=3 and x.sure>.6 and not E.isl(x.text)]; hot=[j for j in al if 'بنغا' in l.words[j].text]
        if not al: continue
        j=hot[0] if hot else rng.choice(al); t=N0(l.words[j].text); new='طرابلس' if 'بنغا' in t else 'بنغازي'; r,why=E.compose(pg,l,{j:new}); C['tried']+=1
        if why: C[why.split(':')[1]]+=1; bad.append((why,i,inf,t,pg.trace)); continue
        done.append((l,j,new,pg.changed[-1][0],r[0]['fit'],r[0]['face']))
    out=np.clip(pg.out,0,255).astype(np.uint8); P2=E.Page(out)
    for l,j,new,bx,fit,face in done:
        c=np.array([(bx[0]+bx[2])/2,(bx[1]+bx[3])/2]); row=[x for q in P2.lines for x in q.words if abs((x.mid-c)[1])<l.h*.5]; hit=[x for x in row if abs((x.mid-c)[0])<(bx[2]-bx[0])/2+l.h*.3]; ok=any(N0(new) in N0(x.text) for x in hit); C['read' if ok else 'notread']+=1; C['fit>.5']+=fit>.5
        rest=' '.join(N0(x.text) for x in row); ow=[N0(x.text) for k,x in enumerate(l.words) if k!=j and N0(x.text) and x.sure>.8]; nb[0]+=sum(o in rest for o in ow); nb[1]+=len(ow)
        if not ok: bad.append((i,inf,new,[x.text for x in hit],round(fit,2),face))
        if (not ok or rng.random()<.12) and len(cells)<14:
            x0,y0=np.int32(l.q.min(0)-l.h*.3); x1,y1=np.int32(l.q.max(0)+l.h*.3); x0,y0=max(0,x0),max(0,y0); s=np.vstack([p[y0:y1,x0:x1],out[y0:y1,x0:x1]]); cells.append(cv2.resize(s,None,fx=900/s.shape[1],fy=900/s.shape[1]) if s.shape[1]>s.shape[0]*2 else cv2.resize(s,(300,int(300*s.shape[0]/s.shape[1]))))
print(tag,lv,dict(C),'neighbours %d/%d'%tuple(nb),flush=True); [print('    ',b) for b in bad[:int(sys.argv[4]) if len(sys.argv)>4 else 6]]
if cells: W=max(c.shape[1] for c in cells); cv2.imwrite(f'/tmp/s_{tag}_{lv}.png',np.vstack([np.vstack([np.pad(c,((0,0),(0,W-c.shape[1]),(0,0)),constant_values=200),np.zeros((6,W,3),np.uint8)+np.uint8([200,40,40])]) for c in cells])[...,::-1])
