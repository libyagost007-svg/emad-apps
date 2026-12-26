# the app's own C++ engine behind the same names as the trial's edit.py, so that both take the same tests
import ctypes as C,numpy as np,json,read as R,pages
from PIL import Image,ImageDraw,ImageFont
L=C.CDLL(''+__import__('os').environ.get('SO','/tmp/lab/new.so')+''); L.s_new.restype=C.c_void_p; L.s_buf.restype=C.POINTER(C.c_float); L.s_read.restype=C.c_char_p; L.s_struct.restype=C.c_char_p; L.s_px.restype=C.POINTER(C.c_uint8); BUF=np.ctypeslib.as_array(L.s_buf(),(8000000,))
APP='amiri naskh cairo almarai plex markazi tajawal kufi scheherazade readex messiri changa alexandria lemonada reemkufi ruqaa harmattan rubik zain lateef vazir kufam estedad mada mirza baloo'.split(); SKIP=set(); DIG=set('0123456789.,:/%-'); isl=pages.isl
A=C.CFUNCTYPE(C.c_int,C.POINTER(C.c_float),C.c_int,C.c_int,C.POINTER(C.c_float)); B=C.CFUNCTYPE(C.c_int,C.POINTER(C.c_float),C.c_int,C.c_int,C.POINTER(C.c_float),C.POINTER(C.c_int)); G=C.CFUNCTYPE(C.c_int,C.POINTER(C.c_uint32),C.c_int,C.c_int,C.c_int,C.POINTER(C.c_int),C.POINTER(C.c_float))
@A
def f_lines(p,w,h,o): a=np.ctypeslib.as_array(p,(1,3,h,w)); r=R.D.run(None,{R.D.get_inputs()[0].name:a.copy()})[0][0,0]; np.ctypeslib.as_array(o,(h,w))[:]=r; return 1
@B
def f_read(p,X,W,o,K): a=np.ctypeslib.as_array(p,(1,1,64,X)); lp,ln=R.R.run(None,{'image':a.copy(),'widths':np.array([W],np.int64)}); n=int(ln[0]); K[0]=lp.shape[2]; np.ctypeslib.as_array(o,(n*lp.shape[2],))[:]=lp[0][:n].ravel(); return n
from fontTools.ttLib import TTFont
CM={}
def has(f,t):
    if f not in CM: CM[f]=set(TTFont(pages.path(APP[f//2]+('_b' if f&1 else ''))).getBestCmap())
    return all(c.isspace() or '\u200b'<=c<='\u200f' or c=='\u0640' or ord(c) in CM[f] for c in t)
F={}; CNT=[0]
def font(f,s):
    if (f,s) not in F: F[f,s]=ImageFont.truetype(pages.path(APP[f//2]+('_b' if f&1 else '')),s,layout_engine=ImageFont.Layout.RAQM)
    return F[f,s]
@G
def f_glyph(u,n,f,s,wh,m):
    try:
        CNT[0]+=1; t=''.join(chr(u[i]) for i in range(n))
        if not has(f,t): return 0
        ft=font(f,s); d='ltr' if isl(t) else 'rtl'; l,tp,r,b=ft.getbbox(t,direction=d,anchor='ls'); p=14; W,H=max(1,r-l)+2*p,max(1,b-tp)+2*p; im=Image.new('L',(W,H)); ImageDraw.Draw(im).text((p-l,p-tp),t,fill=255,font=ft,direction=d,anchor='ls'); BUF[:W*H]=np.asarray(im,np.float32).ravel()/255; wh[0]=W; wh[1]=H; ad=ft.getlength(t,direction=d); m[0]=p-l+ad; m[1]=p-tp; m[2]=ad; return 1
    except Exception as e: print('glyph',e); return 0
abc=(C.c_char_p*len(R.ABC))(*[x.encode() for x in R.ABC])
class Word: pass
class Line: pass
class Page:
    def __init__(s,im):
        s.im=im; s.out=im.astype(np.float32).copy(); s.changed=[]; r=R.rgba(im); s.h=C.c_void_p(L.s_new(r.ctypes.data_as(C.c_void_p),r.shape[1],r.shape[0],f_lines,f_read,f_glyph,abc,len(R.ABC))); [L.s_skip(s.h,APP.index(k)) for k in SKIP if k in APP]; s.lines=[]
        for li,d in enumerate(json.loads(L.s_read(s.h))):
            l=Line(); l.id=li; l.pg=s; q=np.array(d['q']).reshape(4,2); l.q=q; l.h=float(np.linalg.norm(q[3]-q[0])); l.inv=d['inv']; l.words=[]
            for w in d['w']: x=Word(); x.line=l; x.text=w['t']; x.sure=w['s']; p=np.array(w['p']).reshape(4,2); x.a,x.b,x.i,x.j=p; x.mid=(x.i+x.j)/2; l.words.append(x)
            s.lines.append(l)
    def __del__(s): L.s_free(s.h)
def tr(pg):
    L.s_trace.restype=C.c_char_p; return L.s_trace(pg.h).decode()
def compose(pg,l,todo,tw=None):
    n=len(todo); o=(C.c_int*400)(); k=list(todo); t=(C.c_char_p*n)(*[todo[i].encode() for i in k]); v=(C.c_int*(4*n))(*sum([list((tw or {}).get(i,(0,0,0,0))) for i in k],[])); r=L.s_change(pg.h,l.id,n,(C.c_int*n)(*k),t,v,o)
    pg.trace=tr(pg) if hasattr(L,'s_trace') else ''
    if r: return None,(pg.trace.split()[0] if pg.trace else str(L.s_cause()))+':'+['','UNCLEAR','NO_ROOM','NO_LETTER'][r]
    x,y,w,h,c=o[:5]; a=np.ctypeslib.as_array(L.s_px(),(h,w,4)); z=pg.out[y:y+h,x:x+w]; m=a[...,3]>0; z[m]=a[m][:,:3]; inf=[]
    for q in range(c): e=o[5+q*8:13+q*8]; pg.changed.append(((e[1],e[2],e[3],e[4]),l,todo[e[0]])); inf.append(dict(face=APP[e[5]//2]+('_b' if e[5]&1 else ''),fit=e[6]/1000,own=bool(e[7])))
    return inf,None
class glyphs: cache_clear=staticmethod(lambda:0)
def find(pg,t):
    import t1
    for l in pg.lines:
        for i,w in enumerate(l.words):
            if t1.norm(w.text).strip(':,.')==t1.norm(t).strip(':,.'): return l,i
def change_all(pg,ch,go=None):
    by={}; miss=[]
    for o,n in ch:
        z=find(pg,o)
        if z: by.setdefault(id(z[0]),(z[0],{}))[1][z[1]]=n
        else: miss.append(o)
    return [(list(t.values()),compose(pg,l,t)) for l,t in by.values()],miss
