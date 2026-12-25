# the photographed page written again as a clean document: order, headings, sides, colours and tables; nothing of the photo itself
import numpy as np, cv2, read as R, edit as E, pages
from PIL import Image, ImageDraw, ImageFont
OWN='amiri plex cairo almarai markazi ruqaa'.split(); NEAR=dict(naskh='amiri',scheherazade='amiri',mirza='amiri',lateef='amiri',harmattan='amiri',tajawal='almarai',readex='plex',vazir='plex',estedad='plex',rubik='plex',kufi='cairo',messiri='markazi',changa='cairo',alexandria='almarai',mada='plex',zain='almarai',kufam='cairo',baloo='cairo',lemonada='cairo',reemkufi='cairo')
def grid(pg):
    g=cv2.cvtColor(pg.look,cv2.COLOR_RGB2GRAY).astype(np.float32); H,W=g.shape; pap=cv2.blur(cv2.dilate(g,np.ones((31,31))),(31,31)); m=((pap-g)>34).astype(np.uint8); hz=cv2.morphologyEx(cv2.dilate(m,np.ones((5,1))),cv2.MORPH_OPEN,np.ones((1,W//8))); vt=cv2.morphologyEx(cv2.dilate(m,np.ones((1,5))),cv2.MORPH_OPEN,np.ones((int(np.median([l.h for l in pg.lines])*2.2),1)))
    n,_,st,_=cv2.connectedComponentsWithStats(cv2.dilate(hz|vt,np.ones((9,9)))); T=[]
    for x,y,w,h,a in st[1:]:
        if w<W*.25 or h<H*.05: continue
        def lines(q,ax,ln):
            p=q[y:y+h,x:x+w].sum(ax)>ln*.55; o=[]; i=0
            while i<len(p):
                if p[i]: j=i; i=next((k for k in range(i,len(p)) if not p[k]),len(p)); o.append((i+j)//2)
                else: i+=1
            r=[]
            for v in o:
                if r and v-r[-1]<14: r[-1]=(r[-1]+v)//2
                else: r.append(v)
            return r
        ys=lines(cv2.dilate(hz,np.ones((25,1))),1,w); xs=lines(cv2.dilate(vt,np.ones((1,25))),0,h)
        if len(ys)>2 and len(xs)>2: T.append(([v+y for v in ys],[v+x for v in xs]))
    return T
def word(w,todo): return todo.get(id(w),w.text)
def build(pg,todo):
    W=pg.im.shape[1]; k=1654/W; T=grid(pg); L=[]; look=pg.look.astype(np.float32); wt=[]
    for l in pg.lines:
        rg=E.region(l); ws=sorted(l.words,key=lambda w:-w.mid[0]); f=E.faces(rg,l.words)[0]; k_=np.zeros(rg.a.shape,bool)
        for w in ws: k_|=rg.comps(w)[0]
        if k_.sum()<10: continue
        px=look[rg.y0:rg.y1,rg.x0:rg.x1]; ink=np.median(px[k_&(rg.a>.85)],0) if (k_&(rg.a>.85)).any() else np.zeros(3); bg=np.median(px[rg.blank>0],0); raw=np.median(rg.bg[k_],0); th=E.thick(np.where(k_,rg.a,0))
        # printed ink is darker than its photo: pull it back so black is black
        d=dict(ws=ws,y=np.mean([w.mid[1] for w in ws]),x0=min(w.i[0] for w in ws),x1=max(w.j[0] for w in ws),z=f[2],th=th/f[2],ink=ink,bg=bg,raw=raw,inv=l.inv,l=l); L.append(d); wt.append((d['th'],sum(len(w.text) for w in ws)))
    body=np.median(np.repeat([a for a,_ in wt],[b for _,b in wt])); fam=E.voted(pg)[0][1]; fam=fam if fam in OWN else NEAR.get(fam,'amiri'); left=min(d['x0'] for d in L); right=max(d['x1'] for d in L); blocks=[]
    z0=float(np.median([d['z'] for d in L]))
    def color(c): c=np.clip((c-18)*1.0,0,255); return tuple(int(v) for v in (c if c.max()-c.min()>38 else np.full(3,min(40,c.mean()))))
    for d in L:
        t=next((t for t in T if t[0][0]<d['y']<t[0][-1] and t[1][0]<(d['x0']+d['x1'])/2<t[1][-1]),None); d['t']=t; d['bold']=d['th']>body*1.22 or d['z']>z0*1.3 and d['th']>body*1.08; z=d['z']; d['pt']=1.
        m=(d['x0']+d['x1'])/2; d['mid']=min(abs(m-(left+right)/2),abs(m-W/2))<W*.022 and right-d['x1']>W*.03; d['c']=(255,255,255) if d['inv'] else color(d['ink']); d['shade']=tuple(int(v) for v in d['bg']) if d['inv'] else None
    for t in T:   # in a table a whole row is bold or none of it
        for a,b in zip(t[0],t[0][1:]):
            row=[d for d in L if d['t'] is t and a<d['y']<b]; n=sum(sum(len(w.text) for w in d['ws']) for d in row)
            for d in row: d['b2']=sum(sum(len(w.text) for w in e['ws']) for e in row if e['bold'])>n/2
            for d in row: d['bold']=d['b2']
    # sizes come from the width each line really takes, set in the document's own face
    for d in L:
        f=ImageFont.truetype(pages.path(fam+('_b' if d['bold'] else '')),100,layout_engine=ImageFont.Layout.RAQM); u=sum(f.getlength(w.text,direction='ltr' if pages.isl(w.text) else 'rtl') for w in d['ws'])+f.getlength(' ')*(len(d['ws'])-1); d['w0']=(d['x1']-d['x0'])*k/u*100*72/200; d['n']=sum(len(w.text) for w in d['ws'])
    B=[d for d in L if abs(d['z']/z0-1)<=.16]; b_=float(np.median(np.repeat([d['w0'] for d in B],[d['n'] for d in B])))
    for d in L: d['pt']=round((b_ if abs(d['z']/z0-1)<=.16 else d['w0'])*2)/2
    return dict(L=L,T=T,k=k,fam=fam,left=left,right=right)
def draw(D,todo,doubt=False):
    im=Image.new('RGB',(1654,2339),(255,255,255)); dr=ImageDraw.Draw(im); k=D['k']; fnt=lambda b,pt:ImageFont.truetype(pages.path(D['fam']+('_b' if b else '')),pt*200/72,layout_engine=ImageFont.Layout.RAQM); M=150; n=0
    # one straight line of words, set from the right
    def line(d,x,y,mode):
        nonlocal n
        f=fnt(d['bold'],d['pt']); ws=[(word(w,todo),w) for w in d['ws']]; sp=f.getlength(' '); wd=[f.getlength(t,direction='ltr' if pages.isl(t) else 'rtl') for t,_ in ws]; tot=sum(wd)+sp*(len(ws)-1); r=x+tot/2 if mode=='c' else x
        for (t,w),v in zip(ws,wd):
            if doubt and w.sure<.9 and id(w) not in todo: a,b=f.getmetrics(); dr.rectangle((r-v-3,y-a*.75,r+3,y+b*.6),fill=(255,232,150)); n+=1
            dr.text((r-v,y),t,font=f,fill=d['c'],direction='ltr' if pages.isl(t) else 'rtl',anchor='ls'); r-=v+sp
    rows=[]; 
    for d in sorted((d for d in D['L'] if d['t'] is None),key=lambda d:d['y']):
        if rows and abs(rows[-1][0]['y']-d['y'])<d['z']*.5: rows[-1].append(d)
        else: rows.append([d])
    items=[('r',r[0]['y'],r) for r in rows]+[('t',t[0][0],t) for t in D['T']]; items.sort(key=lambda q:q[1]); y=120; prev=None
    for kind,yy,q in items:
        if kind=='r':
            h=max(d['pt'] for d in q)*200/72; gap=0 if prev is None else max(0,(yy-prev)*k); y+=h*1.0 if prev is None else max(h*1.25,round(gap/(h*.5))*h*.5)
            if q[0]['shade']: dr.rectangle((0,y-h*1.5,1654,y+h*1.1),fill=q[0]['shade'])
            for d in q: line(d,827 if d['mid'] else 1654-M-(0 if len(q)==1 or d is max(q,key=lambda z:z['x1']) else (D['right']-d['x1'])*k),y,'c' if d['mid'] else 'r')
            prev=yy
        else:
            ys,xs=q; sx=(1654-2*M)/(xs[-1]-xs[0]); X=[M+(v-xs[0])*sx for v in xs]; rh=np.median(np.diff(ys))*k; y+=max(30,((ys[0]-(prev or ys[0]))*k-10)); y0=y
            cells={}
            for d in D['L']:
                if d['t'] is not q: continue
                m=(d['x0']+d['x1'])/2; r=int(np.searchsorted(ys,d['y'])-1); c=int(np.searchsorted(xs,m)-1); cells.setdefault((r,c),[]).append(d)
            cen={}
            for c in range(len(xs)-1):
                e=[d for (r,c2),v in cells.items() if c2==c for d in v]; cen[c]=bool(e) and np.std([(d['x0']+d['x1'])/2 for d in e])<np.std([d['x1'] for d in e])+2
            head=next((d for (r,c),v in cells.items() if r==0 for d in v),None)
            below=[v[0] for (r,c),v in cells.items() if r==1]
            if head is not None and below:   # shade of the heading row against the paper just under it, as on white
                q_=np.median([d['raw'] for (r,c),v in cells.items() if r==0 for d in v],0)/np.maximum(1,np.median([d['raw'] for d in below],0))
                if (1-q_).max()>.04: dr.rectangle((X[0],y0,X[-1],y0+rh),fill=tuple(int(v) for v in np.clip(255*q_,0,255)))
            for (r,c),v in cells.items():
                for d in v: h=d['pt']*200/72; line(d,(X[c]+X[c+1])/2 if cen[c] else X[c+1]-40,y0+r*rh+rh/2+h*.33,'c' if cen[c] else 'r')
            for r in range(len(ys)): dr.line((X[0],y0+r*rh,X[-1],y0+r*rh),fill=(110,114,130),width=3)
            for v in X: dr.line((v,y0,v,y0+rh*(len(ys)-1)),fill=(110,114,130),width=3)
            y=y0+rh*(len(ys)-1); prev=ys[-1]
    return np.array(im),n
