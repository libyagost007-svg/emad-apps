import sys,random,numpy as np,cv2,time,re,unicodedata
import pages,read as R
def norm(t): t=unicodedata.normalize('NFKC',t); t=re.sub('[\u064b-\u0652\u0670\u0640\u200c-\u200f]','',t); return t.translate({0x660+i:str(i) for i in range(10)}).replace('،',',').replace('ی','ي').replace('ک','ك')
def place(o,w,S,h):
    """word edges: the widest ink-free gap between neighbours"""
    return None
def run(lv,n=12):
    tot=ok=dn=dk=found=0; T=[]; miss=[]
    for i,k,f,a,w in pages.papers(n):
        b,g=pages.spoil(a,lv,random.Random(i),np.random.default_rng(i)); t=time.time(); p,M,v=R.flat(b); c=R.clean(p); L=[]
        for q in R.zones(c):
            s,X=R.strip(c,q); o,_=R.line(s)
            for t_,x0,x1,cf in R.words(o): y=s.shape[0]/2; A=X@[x0,y,1]; B=X@[x1,y,1]; L.append((t_,A,B,np.linalg.norm(q[3]-q[0]),cf))
        T.append(time.time()-t)
        for t_,bx,_ in w:
            m=g(np.float64([[(bx[0]+bx[2])/2,(bx[1]+bx[3])/2]]))[0]; z=M@[m[0],m[1],1]; z=z[:2]/z[2]; best=None
            for r in L:
                mid=(r[1]+r[2])/2; half=abs(r[2][0]-r[1][0])/2+r[3]*.35
                if abs(z[1]-mid[1])<r[3]*.55 and abs(z[0]-mid[0])<half: best=r if best is None or abs(z[0]-mid[0])<abs(z[0]-(best[1]+best[2])[0]/2) else best
            tot+=1; found+=best is not None; good=best is not None and norm(best[0]).strip('.,:')==norm(t_).strip('.,:'); ok+=good
            if re.search(r'\d',t_): dn+=1; dk+=good
            if not good: miss.append((i,f,t_,best and best[0]))
    print(f'{lv:6} words {ok}/{tot} {100*ok/tot:.1f}%  numbers {dk}/{dn}  found {100*found/tot:.1f}%  {np.median(T):.2f}s',miss[:5],flush=True)
if __name__=='__main__': [run(l) for l in (sys.argv[1:] or pages.LEVELS)]
