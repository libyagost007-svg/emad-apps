# changing words on a photographed page: ink lifted, paper rebuilt with its own grain, new word in the matched face, size, weight, softness, colour and baseline
import numpy as np, cv2, functools
from PIL import Image, ImageDraw, ImageFont
import read as R, pages
from numpy.linalg import norm as N
APP='amiri naskh cairo almarai plex markazi tajawal kufi scheherazade readex messiri changa alexandria lemonada reemkufi ruqaa harmattan rubik zain lateef vazir kufam estedad mada mirza baloo'.split(); SKIP=set()
isl=pages.isl; SS=4
@functools.lru_cache(4096)
def fnt(f,s): return ImageFont.truetype(pages.path(f),s,layout_engine=ImageFont.Layout.RAQM)
@functools.lru_cache(700)
def glyphs(t,f,s):
    """ink of a word at size s, and where its right end and baseline sit in it"""
    F=fnt(f,s); d='ltr' if isl(t) else 'rtl'; l,tp,r,b=F.getbbox(t,direction=d,anchor='ls'); p=6; im=Image.new('L',(max(1,r-l)+2*p,max(1,b-tp)+2*p)); ImageDraw.Draw(im).text((p-l,p-tp),t,fill=255,font=F,direction=d,anchor='ls'); return np.asarray(im,np.float32)/255,p-l+F.getlength(t,direction=d),p-tp,F.getlength(t,direction=d)
def smooth(a,m,s): k=(0,0); w=cv2.GaussianBlur(m,k,s)+1e-6; return cv2.GaussianBlur(a*m[...,None],k,s)/w[...,None],w
class Page:
    def __init__(s,im):
        s.im=im.astype(np.float32); s.out=s.im.copy(); s.look=R.clean(im); s.changed=[]; g=s.im@[.3,.59,.11]; s.g=g.astype(np.float32); s.lines=[]
        for q in R.zones(s.look):
            c,T=R.strip(s.look,q); o,inv=R.line(c); ws=R.words(o)
            if ws: s.lines.append(Line(s,q,c,T,ws,inv))
class Line:
    def __init__(s,pg,q,c,T,ws,inv):
        s.pg=pg; s.q=q; s.inv=inv; s.h=N(q[3]-q[0]); s.u=(q[1]-q[0])/N(q[1]-q[0]); g=cv2.cvtColor(c,cv2.COLOR_RGB2GRAY).astype(np.float32); g=255-g if inv else g; pap=cv2.blur(cv2.dilate(g,np.ones((25,25))),(25,25)); ink=np.clip((pap-g)/np.maximum(40,pap-np.percentile(g,2)),0,1); s.k=c.shape[0]/(1.16*s.h)
        H=c.shape[0]; rows=ink[int(H*.05):int(H*.95)]; rule=(rows>.4).mean(1)>.75; rows=rows[~rule]; col=np.where(rows>.28,rows,0).sum(0); cuts=[0.]
        for a,b in zip(ws,ws[1:]):
            x0,x1=int(a[2]),max(int(a[2])+1,int(np.ceil(b[1]))); z=col[x0:x1+1]; e=z<=max(.6,z.min()+.3); best=(0,(x0+x1)/2); i=0
            while i<len(e):
                if e[i]:
                    j=i
                    while j<len(e) and e[j]: j+=1
                    best=max(best,(j-i,x0+(i+j-1)/2)); i=j
                else: i+=1
            cuts.append(best[1])
        cuts.append(c.shape[1]-1.); s.words=[]
        for w,a,b in zip(ws,cuts,cuts[1:]):
            z=np.nonzero(col[int(a):int(b)+1]>.5)[0]
            if len(z): s.words.append(Word(s,w[0],w[3],(T@[a,H/2,1]),(T@[b,H/2,1]),T@[int(a)+z[0],H/2,1],T@[int(a)+z[-1]+1,H/2,1]))
class Word:
    def __init__(s,l,t,cf,a,b,i,j): s.line=l; s.text=t; s.sure=cf; s.a=a; s.b=b; s.i=i; s.j=j; s.mid=(i+j)/2; s.w=N(j-i)
class Region:
    """a piece of the page round a line: its paper without the writing, how much ink each point holds, and the ink's colour"""
    def __init__(s,l):
        pg=l.pg; h=l.h; x0=int(max(0,l.q[:,0].min()-1.2*h)); x1=int(min(pg.im.shape[1],l.q[:,0].max()+1.2*h)); y0=int(max(0,l.q[:,1].min()-.9*h)); y1=int(min(pg.im.shape[0],l.q[:,1].max()+.9*h)); s.x0,s.y0,s.x1,s.y1=x0,y0,x1,y1; s.l=l; px=pg.im[y0:y1,x0:x1]; g=pg.g[y0:y1,x0:x1]; g=255-g if l.inv else g; s.px=px; hp=g-cv2.GaussianBlur(g,(0,0),1.); s.raw=float(np.median(np.abs(hp))*1.4826); q=s.raw/max(12.,float(np.percentile(cv2.dilate(cv2.GaussianBlur(g,(0,0),2.),np.ones((9,9)))-cv2.GaussianBlur(g,(0,0),2.),97))); dn=0. if q<.03 else 1. if q<.06 else 1.5; s.dn=dn; gs=cv2.GaussianBlur(g,(0,0),dn) if dn else g
        k=int(h*.55)|1; pap=cv2.GaussianBlur(cv2.dilate(cv2.GaussianBlur(g,(0,0),1.2+dn),np.ones((k,k))),(0,0),h*.2); d=pap-gs; body=d[(d>np.percentile(d,97)*.6)]; full=max(25,np.median(body)) if len(body) else 60; s.full=full
        m=(d<full*.22).astype(np.uint8); m=cv2.erode(m,cv2.getStructuringElement(cv2.MORPH_ELLIPSE,(5,5))).astype(np.float32)
        a,w=smooth(px,m,h*.13); b,_=smooth(px,m,h*.6); t=np.clip(w*4,0,1)[...,None]; s.bg=a*t+b*(1-t); s.blank=m
        # ink colour: the darkest body of the strokes against their own paper
        gb=s.bg@np.float32([.3,.59,.11]); gb=255-gb if l.inv else gb; dd=gb-g; strong=dd>np.percentile(dd[dd>full*.4],80) if (dd>full*.4).sum()>30 else dd>full*.8
        s.ink=np.median((px-s.bg)[strong],0) if strong.any() else np.float32([-150]*3); s.a0=((px-s.bg)@s.ink/(s.ink@s.ink)).astype(np.float32); s.a=cv2.GaussianBlur(s.a0,(0,0),dn) if dn else s.a0; s.n=float(np.std(s.a,where=m>0)); s.th=max(.16,min(.42,3.6*s.n)); gx=cv2.Sobel(s.a,cv2.CV_32F,1,0,ksize=1)/2; gy=cv2.Sobel(s.a,cv2.CV_32F,0,1,ksize=1)/2; mg=np.hypot(gx,gy); mg=mg[(s.a>.35)&(s.a<.75)]; s.sga=float(np.clip(1/(2.507*np.percentile(mg,85)),.45,3.5)) if len(mg)>50 else 1.2; s.sg=float(np.sqrt(max(.2,s.sga**2-dn**2))); s.grain=float(np.std((px-s.bg)@np.float32([.3,.59,.11])*1.,where=m>0))
    def leader(s,st,ce,u):
        """a row of even dots under the writing (the empty line of a form)"""
        if hasattr(s,'dots'): return s.dots
        h=s.l.h; sm=[i for i in range(1,len(st)) if 3<=st[i,4]<(h*.2)**2 and max(st[i,2],st[i,3])<h*.2]; off={i:-ce[i][0]*u[1]+ce[i][1]*u[0] for i in sm}; pos={i:ce[i]@u for i in sm}; out=set()
        for i in sm:
            r=sorted((j for j in sm if abs(off[j]-off[i])<h*.05),key=lambda j:pos[j])
            if len(r)<7: continue
            g=np.diff([pos[j] for j in r]); m=np.median(g); 
            if m<h*.7 and (np.abs(g-m)<m*.18).mean()>.7: out|=set(r)
        s.dots=out; return out
    def comps(s,w):
        """points that belong to a word: whole strokes whose middle lies between its two gaps"""
        l=s.l; u=l.u; lo=(w.a-[s.x0,s.y0])@u; hi=(w.b-[s.x0,s.y0])@u; m=(s.a>s.th).astype(np.uint8); n,lb,st,ce=cv2.connectedComponentsWithStats(m,connectivity=8); yy,xx=np.mgrid[:m.shape[0],:m.shape[1]]; pos=xx*u[0]+yy*u[1]; c=(w.mid-[s.x0,s.y0]); off=(xx-c[0])*-u[1]+(yy-c[1])*u[0]; near=np.abs(off)<l.h*.62; inside=(pos>=lo)&(pos<=hi); keep=np.zeros(n,bool); dots=s.leader(st,ce,u)
        for i in range(1,n):
            x,y,ww,hh,ar=st[i]
            if ar<3 or i in dots: continue
            z=lb[y:y+hh,x:x+ww]==i
            if s.dn and (ar<(l.h*.045)**2 or s.a[y:y+hh,x:x+ww][z].max()<.42): continue      # grain, not a dot of a letter
            ins=(z&inside[y:y+hh,x:x+ww]).sum()/ar; nr=(z&near[y:y+hh,x:x+ww]).sum()/ar
            if ww>(hi-lo)+l.h*1.2 or hh>l.h*1.5: continue          # a ruled line or a table edge, not a letter
            keep[i]=ins>.5 and nr>.6
        k=keep[lb]; big=(~keep[lb])&(lb>0)&inside&near
        return k,big
def render(shape,t,f,size,ox,oy,ang,e,sg):
    """how much ink a word lays on each point, drawn four times larger, thickened or thinned, softened like the photo"""
    q=max(8,int(round(size*SS))); a,rx,by,_=glyphs(t,f,q); r=size*SS/q
    if abs(e)>.01: A=(a>.5).astype(np.uint8); d=cv2.distanceTransform(A,cv2.DIST_L2,5)-cv2.distanceTransform(1-A,cv2.DIST_L2,5); a=np.clip(d+.5*np.where(A,0,1)+e*SS,0,1).astype(np.float32)
    p=int(3*sg*SS)+4; a=cv2.copyMakeBorder(a,p,p,p,p,cv2.BORDER_CONSTANT); a=cv2.GaussianBlur(a,(0,0),max(.35,sg)*SS); c,s=np.cos(ang)*r/SS,np.sin(ang)*r/SS; M=np.float64([[c,-s,0],[s,c,0]]); o=M[:,:2]@[rx+p,by+p]; M[:,2]=[ox-o[0],oy-o[1]]
    return cv2.warpAffine(a,M,(shape[1],shape[0]),flags=cv2.INTER_LINEAR)
def box(m): y,x=np.nonzero(m); return x.min(),y.min(),x.max()+1,y.max()+1
GR=48
def grid(a): k=GR/a.shape[0]; return cv2.GaussianBlur(cv2.resize(a,(max(4,int(round(a.shape[1]*k))),GR),interpolation=cv2.INTER_AREA),(0,0),.8)
def ncc(a,b): a=a-a.mean(); b=b-b.mean(); return float((a*b).sum()/(np.sqrt((a*a).sum()*(b*b).sum())+1e-6))
def faces(rg,ws,n=4):
    """which face the line is set in: the same words drawn in every face, compared as shapes"""
    pick=sorted([w for w in ws if w.sure>.8 and len(w.text)>=3 and not isl(w.text)],key=lambda w:-w.w*w.sure)[:n] or sorted(ws,key=lambda w:-w.w)[:2]; tg=[]
    for w in pick:
        k,_=rg.comps(w)
        if k.sum()>20: b=box(k); tg.append((w,np.clip(rg.a*k,0,1)[b[1]:b[3],b[0]:b[2]]))
    res=[]
    for f in APP:
        if f in SKIP: continue
        for v in (f,f+'_b'):
            sc=[];sz=[]
            for w,a in tg:
                g,_,_,_=glyphs(w.text,v,96); b=box(g>.3); g=g[b[1]:b[3],b[0]:b[2]]; sw,sh=a.shape[1]/g.shape[1],a.shape[0]/g.shape[0]; G=grid(g); A=cv2.resize(grid(a),(G.shape[1],GR)); sc.append(ncc(A,G)-1.2*abs(np.log(sw/sh))-.25*abs(np.log((A.sum()+1)/(G.sum()+1)))); sz.append(96*sw)
            res.append((float(np.mean(sc)),v,float(np.median(sz))))
    return sorted(res,reverse=True)
def tune(rg,w,f,size,free=True):
    """size, place, weight and softness that best give back the word as photographed"""
    k,_=rg.comps(w); b=box(k); p=int(rg.l.h*.35); X0,Y0,X1,Y1=max(0,b[0]-p),max(0,b[1]-p),min(k.shape[1],b[2]+p),min(k.shape[0],b[3]+p); kk=cv2.dilate(k.astype(np.uint8),np.ones((5,5)))[Y0:Y1,X0:X1]>0; A=np.where(kk,rg.a[Y0:Y1,X0:X1],0); ang=np.arctan2(rg.l.u[1],rg.l.u[0]); sh=A.shape
    def at(z,e,sg): 
        g,rx,by,_=glyphs(w.text,f,max(8,int(round(z*SS)))); q=box(g>.3); return b[2]-X0+(rx-q[2])/SS,b[3]-Y0-(q[3]-by)/SS
    def err(v):
        z,ox,oy,e,sg=v; r=render(sh,w.text,f,z,ox,oy,ang,e,sg); g=(r*A).sum()/((r*r).sum()+1e-6); return ((A-g*r)**2).sum()/((A*A).sum()+1e-6),g
    x,y=at(size,0,1.); v=[size,x,y,0.,rg.sga]; best,g=err(v); st=[size*.03,1.5,1.5,.35,.4]
    for _ in range(7):
        for i in ((1,2,0,3) if free else (1,2)):
            for d in (st[i],-st[i]):
                while True:
                    n=v[:]; n[i]+=d
                    if n[4]<.3 or n[4]>4 or abs(n[3])>size*.03: break
                    q,gg=err(n)
                    if q<best-1e-6: best,v,g=q,n,gg
                    else: break
        st=[a*.55 for a in st]
    return best,[v[0],v[1]+X0,v[2]+Y0,v[3],v[4]],g
def grain(rg,m):
    return paper(rg,m) if m.any() else np.zeros_like(rg.px)
def paper(rg,m):
    """the paper's own grain for the emptied place, taken from the nearest clean paper"""
    b=box(m); h,w=b[3]-b[1],b[2]-b[0]; res=(rg.px-rg.bg); bl=cv2.erode(rg.blank.astype(np.uint8),np.ones((3,3))); I=cv2.integral(1-bl); H,W=bl.shape; best=None
    for hh in (h,h//2,h//3,h//4,max(6,h//6)):
        for ww in (w,w//2,w//4,max(10,w//8)):
            if hh<5 or ww<8: continue
            for y in range(0,H-hh,max(1,hh//4)):
                for x in range(0,W-ww,max(1,ww//4)):
                    if I[y+hh,x+ww]-I[y,x+ww]-I[y+hh,x]+I[y,x]==0:
                        d=abs(y+hh/2-(b[1]+h/2))+.4*abs(x+ww/2-(b[0]+w/2)); best=min(best or (1e9,),(d,x,y,ww,hh))
            if best: break
        if best: break
    o=np.zeros_like(res)
    if best is None: o[:]=0; n=np.random.default_rng(1).normal(0,rg.grain,m.shape); o+=cv2.GaussianBlur(n,(0,0),.8)[...,None]*1.6; return o
    _,x,y,ww,hh=best; t=res[y:y+hh,x:x+ww]; t=t-cv2.GaussianBlur(t,(0,0),6); t=np.vstack([np.hstack([t,t[:,::-1]]),np.hstack([t[::-1],t[::-1,::-1]])]); ny,nx=-(-m.shape[0]//t.shape[0]),-(-m.shape[1]//t.shape[1]); return np.tile(t,(ny,nx,1))[:m.shape[0],:m.shape[1]]
def voted(pg):
    """the page's own face: several of its lines vote, so that one short word can't mislead"""
    if hasattr(pg,'fam'): return pg.fam
    v={}
    for l in sorted(pg.lines,key=lambda l:-sum(len(w.text) for w in l.words if not isl(w.text)))[:5]:
        rg=region(l)
        for sc,f,_ in faces(rg,l.words): v.setdefault(f,[]).append(sc)
    k=lambda f:max(np.mean(v[f]),np.mean(v[f+'_b'])) if f+'_b' in v else np.mean(v[f]); pg.fam=sorted(((float(k(f)),f) for f in APP if f in v),reverse=True); return pg.fam
def region(l):
    if not hasattr(l,'rg'): l.rg=Region(l)
    return l.rg
def fitline(pg,l,i):
    """face, size, weight, softness of the line, judged on the word itself and its two surest neighbours"""
    w=l.words[i]; rg=region(l); fam=voted(pg); drawn=lambda o:rg.comps(o)[0].sum()>12; own={f:(sc,z) for sc,f,z in faces(rg,l.words)}; num=set(w.text)<=DIG; near=[o for o in sorted(l.words,key=lambda o:abs(l.words.index(o)-i)) if o is not w and o.sure>.8 and len(o.text)>=3 and drawn(o)][:2]; best=None
    top=[f for _,f in fam[:2]]; lf=max(own,key=lambda f:own[f][0]).replace('_b',''); top+=[lf] if lf not in top and own[lf][0]>own[top[0]][0]+.06 else []
    if num: # digits have a face of their own
        own={f:(sc,z) for sc,f,z in faces(rg,[w])}; near=[]; top=list(dict.fromkeys([f.replace('_b','') for f in sorted(own,key=lambda f:-own[f][0])[:6]]+top[:1]))
    for f in top:
        for v in (f,f+'_b'):
            if v not in own: continue
            r=[(o,tune(rg,o,v,own[v][1])) for o in ([w] if w.sure>.5 else [])+near] or [(w,tune(rg,w,v,own[v][1]))]
            c=np.mean([x[1][0] for x in r])+(0 if not num else .0)+1.6*np.mean([abs(x[1][1][3])/x[1][1][0] for x in r])
            if best is None or c<best[0]: best=(c,v,r)
    return best
DIG=set('0123456789.,:/%-')
def cuts(rg,w):
    """a number taken apart into its own printed signs"""
    k,_=rg.comps(w); t=w.text
    if not t or not set(t)<=DIG or not k.any(): return None
    b=box(k); c=np.where(k,rg.a,0)[b[1]:b[3],b[0]:b[2]]; n,lb,st,ce=cv2.connectedComponentsWithStats((c>.3).astype(np.uint8),connectivity=8); r=sorted((st[i,0],st[i,0]+st[i,2]) for i in range(1,n) if st[i,4]>4); m=[]
    for x in r:
        if m and x[0]<m[-1][1]-1: m[-1]=(m[-1][0],max(m[-1][1],x[1]))
        else: m.append(x)
    if len(m)!=len(t): return None
    foot=np.median([max(st[i,1]+st[i,3] for i in range(1,n) if st[i,4]>4 and st[i,0]>=x0 and st[i,0]+st[i,2]<=x1) for ch,(x0,x1) in zip(t,m) if ch.isdigit()] or [c.shape[0]]); return [(ch,b[0]+x0,b[0]+x1,b,b[1]+foot) for ch,(x0,x1) in zip(t,m)]
kind=lambda a,b:('d' if a.isdigit() else 'p')+('d' if b.isdigit() else 'p')
def thick(a):
    m=(cv2.resize(a.astype(np.float32),None,fx=3,fy=3,interpolation=cv2.INTER_CUBIC)>.5).astype(np.uint8); c,_=cv2.findContours(m,cv2.RETR_LIST,cv2.CHAIN_APPROX_NONE); p=sum(cv2.arcLength(x,True) for x in c); return 2*float(m.sum())/max(1,p)/3
def signs(pg,l):
    """every digit already printed on the page at this size, ready to be used again, and the gaps between them"""
    lib={}; gap={}
    for o in sorted(pg.lines,key=lambda o:0 if o is l else 1):
        if abs(o.h/l.h-1)>.15 or o.inv!=l.inv or not any(set(w.text)<=DIG for w in o.words): continue
        rg=region(o)
        if np.linalg.norm(rg.ink-region(l).ink)>45: continue
        for w in o.words:
            c=cuts(rg,w)
            if not c or w.sure<.85: continue
            K=rg.comps(w)[0]
            for x,y in zip(c,c[1:]): gap.setdefault(kind(x[0],y[0]),[]).append(y[1]-x[2])
            for q,(ch,x0,x1,b,ft) in enumerate(c):
                if ch in lib: continue
                L=x0-2 if q==0 else max(x0-2,(c[q-1][2]+x0)//2); Rr=x1+2 if q==len(c)-1 else min(x1+2,(c[q+1][1]+x1+1)//2); Y0,Y1=max(0,b[1]-3),b[3]+3; a=np.where(cv2.dilate(K.astype(np.uint8),np.ones((5,5)))>0,rg.a,0)[Y0:Y1,L:Rr]; a=np.clip(a,0,1.3); a[a<.05]=0; lib[ch]=(a,x0-L,ft-Y0,x1-x0)
    return lib,{k:float(np.median(v)) for k,v in gap.items()}
def compose(pg,l,todo):
    """the whole line again from the photo, with every change on it"""
    rg=region(l); u=l.u; ang=np.arctan2(u[1],u[0]); ws=sorted(l.words,key=lambda w:-(w.mid@u)); base=rg.px.copy(); touched=np.zeros(rg.a.shape,bool); infos=[]; plan=[]; pads=0
    if any(rg.comps(l.words[i])[0].sum()<=12 for i in todo): return None,'لم يُعثر على حدود الكلمة بوضوح'
    for w in ws:
        i=l.words.index(w)
        if i not in todo: plan.append([w,None,0.]); continue
        new=todo[i]; c,f,r=fitline(pg,l,i); ok=[x[1] for x in r if x[1][0]<.45] or [x[1] for x in r]; q=np.array([1/(.03+x[0]) for x in ok]); q/=q.sum(); z,we=[float(sum(a*x[1][j] for a,x in zip(q,ok))) for j in (0,3)]; sg=rg.sg
        k,other=rg.comps(w); mine=[x[1] for x in r if x[0] is w]; q1=[]; sw=[]
        for o,x in r:
            ko=rg.comps(o)[0]; rr=render(k.shape,o.text,f,x[1][0],x[1][1],x[1][2],ang,we,rg.sga); q1.append(np.percentile(rg.a[ko],85)/max(.2,np.percentile(rr[rr>.16],85)) if (rr>.16).any() else 1); sw.append(thick(np.where(ko,rg.a,0))-thick(rr*q1[-1]))
        if c>.09 and sw: we=float(np.clip(we+np.median(sw)/2,-z*.03,z*.03))      # a face that is only close: same stroke thickness as the page
        ink=rg.ink*float(np.clip(np.median(q1),.7,1.6)); ref=min(r,key=lambda x:x[1][0])[1][1]; xr=(w.j-[rg.x0,rg.y0])@u; ox=(mine[0][1][1] if mine and mine[0][0]<.3 else None); oy=mine[0][1][2] if ox is not None else None
        g,rx,_,ad=glyphs(new,f,int(round(z*SS))); gb=box(g>.3); wide=(gb[2]-gb[0])/SS; right=(gb[2]-rx)/SS
        if ox is None: ox=box(k)[2]-right; oy=ref[2]+(ox-ref[1])*u[1]/u[0]
        pos=np.nonzero(k); al_=pos[1]*u[0]+pos[0]*u[1]; ow=al_.max()-al_.min()+1; d=wide-ow; own=None
        if set(new)<=DIG and c>.07:
            lib,gap=signs(pg,l)
            if set(new)<=set(lib):
                g_=lambda a,b:gap.get(kind(a,b),gap.get('dd',l.h*.05)); xs=[0.]
                for a_,b_ in zip(new,new[1:]): xs.append(xs[-1]+lib[a_][3]+g_(a_,b_))
                wd=xs[-1]+lib[new[-1]][3]; d=wd-ow; cw=cuts(rg,w); own=(lib,xs,wd,cw[0][4] if cw else None)
        plan.append([w,dict(new=new,f=f,z=z,we=we,sg=sg,ox=ox,oy=oy,ink=ink,k=k,other=other,own=own),float(d)]); infos.append(dict(face=f,fit=round(float(c),3),size=round(z,1),weight=round(we,2),soft=round(sg,2),d=round(float(d),1),own=bool(own)))
    # where each word goes: later words follow the change; a line set to both margins keeps both
    sp=np.median([(a.i-b.j)@u for a,b in zip(ws,ws[1:])]) if len(ws)>1 else l.h*.25; left=min((w.i@u) for o in pg.lines for w in o.words); me=min(w.i@u for w in ws); full=sum(1 for o in pg.lines if len(o.words)>3 and abs(min(w.i@u for w in o.words)-left)<l.h*.25)>=4 and abs(me-left)<l.h*.25
    solo=len(ws)==1 and set(ws[0].text)<=DIG; tot=sum(p[2] for p in plan); first=next(n for n,p in enumerate(plan) if p[1]); gaps=len(plan)-1-first; lim=left if len(ws)>3 else me-l.h*4; over=tot if full else max(0,tot-(me-lim)); each=0
    if over and gaps>0 and abs(tot)>.12*sp:
        each=over/gaps
        if each>sp*.34: return None,'لا يتسع السطر للكلمة الجديدة'
    elif over>l.h*.2 and gaps==0: return None,'لا يتسع السطر للكلمة الجديدة'
    cum=0.; small=abs(tot)<=.12*sp; wipeM=np.zeros(rg.a.shape,bool); moves=[]; el=cv2.getStructuringElement(cv2.MORPH_ELLIPSE,(2*int(1+rg.sg*2)+1,)*2)
    for n,(w,e,d) in enumerate(plan):
        if n>first: cum-=each
        if e: wipeM|=(cv2.dilate(e['k'].astype(np.uint8),el)>0)&~(cv2.dilate(e['other'].astype(np.uint8),np.ones((3,3)))>0); e['sh']=0 if small else cum; cum+=d
        elif n>first and not small and abs(cum)>.4: k,_=rg.comps(w); m=cv2.dilate(k.astype(np.uint8),el)>0; moves.append((m,cum)); wipeM|=m
    if solo: plan[0][1]['sh']=-plan[0][2]/2
    s=np.maximum(cv2.GaussianBlur(wipeM.astype(np.float32),(0,0),.8),wipeM)[...,None]; base=base*(1-s)+(rg.bg+grain(rg,wipeM))*s; touched|=s[...,0]>.004; lay=np.zeros_like(rg.a)
    for m,c in moves: al=cv2.warpAffine((np.clip(rg.a0,0,1.5)*m).astype(np.float32),np.float64([[1,0,-c*u[0]],[0,1,-c*u[1]]]),lay.shape[::-1],flags=cv2.INTER_CUBIC); al[al<.03]=0; base+=al[...,None]*rg.ink; touched|=al>.004
    for w,e,d in plan:
        if not e: continue
        ox,oy=e['ox']-e['sh']*u[0],e['oy']-e['sh']*u[1]
        if e['own']:
            lib,xs,wd,ft=e['own']; rr=np.zeros_like(rg.a); bk=box(e['k']); x=bk[2]-e['sh']-wd; ft=e['oy'] if ft is None else ft
            for ch,dx in zip(e['new'],xs): a,px_,up,cw=lib[ch]; cx=x+dx+cw/2; rr=np.maximum(rr,cv2.warpAffine(a.astype(np.float32),np.float64([[1,0,x+dx-px_],[0,1,ft-up+(cx-(bk[0]+bk[2])/2)*u[1]/u[0]]]),lay.shape[::-1],flags=cv2.INTER_CUBIC))
            rr[rr<.03]=0; ink=rg.ink
        else: rr=render(lay.shape,e['new'],e['f'],e['z'],ox,oy,ang,e['we'],e['sg']); ink=e['ink']
        base+=rr[...,None]*ink; touched|=rr>.004; yb,xb=np.nonzero(rr>.15); pg.changed=[c for c in pg.changed if c[1] is not l or c[2]!=e['new']]+[((xb.min()+rg.x0,yb.min()+rg.y0,xb.max()+rg.x0,yb.max()+rg.y0),l,e['new'])]
    Z=pg.out[rg.y0:rg.y1,rg.x0:rg.x1]; Z[touched]=np.clip(base,0,255)[touched]; return infos,None
def change_all(pg,ch):
    """ch: [(old word, new word)…]; several on one line are set together"""
    by={}; miss=[]
    for o,n in ch:
        z=find(pg,o)
        if z: by.setdefault(id(z[0]),(z[0],{}))[1][z[1]]=n
        else: miss.append(o)
    return [(list(t.values()),compose(pg,l,t)) for l,t in by.values()],miss
def find(pg,t):
    import t1
    for l in pg.lines:
        for i,w in enumerate(l.words):
            if t1.norm(w.text).strip(':,.')==t1.norm(t).strip(':,.'): return l,i
