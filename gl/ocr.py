import sys,re,json,time,numpy as np,cv2,unicodedata,onnxruntime as ort,os
from rapidfuzz.distance import Levenshtein as Lv
from bidi.algorithm import get_display
import pages
def sess(p,n=int(os.environ.get("TH","4"))): o=ort.SessionOptions(); o.intra_op_num_threads=n; o.log_severity_level=3; return ort.InferenceSession(p,o)
DET=sess('m/lines.onnx')
def det(im,long=1280,thr=.3,box=.55,un=1.6):
    H,W=im.shape[:2]; r=min(1,long/max(H,W)); w,h=max(32,round(W*r/32)*32),max(32,round(H*r/32)*32); a=cv2.resize(im,(w,h),interpolation=cv2.INTER_AREA if r<1 else cv2.INTER_LINEAR)[...,::-1].astype(np.float32)/255; a=(a-[.485,.456,.406])/[.229,.224,.225]; p=DET.run(None,{'x':a.transpose(2,0,1)[None].astype(np.float32)})[0][0,0]
    n,lb,st,_=cv2.connectedComponentsWithStats((p>thr).astype(np.uint8)); out=[]
    for i in range(1,n):
        if st[i,4]<12: continue
        x,y,ww,hh=st[i,:4]; m=lb[y:y+hh,x:x+ww]==i; s=p[y:y+hh,x:x+ww][m].mean()
        if s<box: continue
        ys,xs=np.where(m); (cx,cy),(a1,b1),an=cv2.minAreaRect(np.stack([xs+x,ys+y],1).astype(np.float32)); a1+=1;b1+=1; d=a1*b1*un/(2*(a1+b1)); q=cv2.boxPoints(((cx,cy),(a1+2*d,b1+2*d),an)); q=order(q)*[W/w,H/h]
        if min(np.linalg.norm(q[0]-q[3]),np.linalg.norm(q[0]-q[1]))<6: continue
        out.append((q,float(s)))
    return out
def order(q):
    # start at top-left along the long, mostly horizontal side
    c=q.mean(0); q=q[np.argsort(np.arctan2(q[:,1]-c[1],q[:,0]-c[0]))]; e=[np.linalg.norm(q[(i+1)%4]-q[i]) for i in range(4)]; i=int(np.argmin(q.sum(1))); q=np.roll(q,-i,0)
    if np.linalg.norm(q[1]-q[0])<np.linalg.norm(q[3]-q[0]) and np.linalg.norm(q[3]-q[0])>2.2*np.linalg.norm(q[1]-q[0]): q=np.roll(q,-1,0)
    return q.astype(np.float32)
def crop(im,q,pad=(0.,0.)):
    w=max(np.linalg.norm(q[1]-q[0]),np.linalg.norm(q[2]-q[3])); h=max(np.linalg.norm(q[3]-q[0]),np.linalg.norm(q[2]-q[1])); ux=(q[1]-q[0])/max(1,w); uy=(q[3]-q[0])/max(1,h); a,b=pad[0]*h,pad[1]*h; q=q+np.float32([-ux*a-uy*b,ux*a-uy*b,ux*a+uy*b,-ux*a+uy*b]); w+=2*a; h+=2*b; w,h=int(round(w)),int(round(h)); M=cv2.getPerspectiveTransform(q.astype(np.float32),np.float32([[0,0],[w,0],[w,h],[0,h]])); return cv2.warpPerspective(im,M,(w,h),flags=cv2.INTER_CUBIC,borderMode=cv2.BORDER_REPLICATE)
class Waraqa:
    def __init__(s,f): s.s=sess(f); s.a=json.loads(sess(f).get_modelmeta().custom_metadata_map['alphabet'])
    def __call__(s,c):
        g=cv2.cvtColor(c,cv2.COLOR_RGB2GRAY); lo,hi=np.percentile(g,1),np.percentile(g,99)
        if hi-lo>25 and (g>(lo+hi)/2).mean()<.5: g=255-g; lo,hi=255-hi,255-lo
        h,w=g.shape
        if min(h,w)>=8:
            k=max(3,(min(h,w)//3)|1); bg=cv2.blur(cv2.morphologyEx(g,cv2.MORPH_CLOSE,cv2.getStructuringElement(cv2.MORPH_ELLIPSE,(k,k))),(k,k)); 
            if np.percentile(bg,95)-np.percentile(bg,5)>40: g=np.clip(g/np.maximum(1,bg.astype(np.float32))*255,0,255).astype(np.uint8)
        lo,hi=np.percentile(g,1),np.percentile(g,99)
        if hi-lo<100 and hi>lo: g=np.clip((g.astype(np.float32)-lo)*255/(hi-lo),0,255).astype(np.uint8)
        W=int(np.clip(round(w*64/h),8,2048)); g=cv2.resize(g,(W,64),interpolation=cv2.INTER_CUBIC if h<64 else cv2.INTER_AREA); x=1-g.astype(np.float32)/255; P=(W+16+3)//4*4; z=np.zeros((64,P),np.float32); z[:,:W]=x
        lp,ln=s.s.run(None,{'image':z[None,None],'widths':np.array([W],np.int64)}); lp=lp[0][:int(ln[0])]; k=lp.argmax(1); o=[]; cf=[]; p=0
        for t,i in enumerate(k):
            if i and i!=p: o.append(s.a[i-1]); cf.append(np.exp(lp[t,i]))
            p=i
        v=''.join(o).strip(); return logical(v),float(np.mean(cf)) if cf else 0
class Paddle:
    def __init__(s): s.s=sess('m/arabic_pp-ocrv5_mobile_rec.onnx'); s.d=['']+open('m/ppocrv5_arabic_dict.txt',encoding='utf8').read().split('\n')[:-1]+[' ']; 
    def __call__(s,c):
        h,w=c.shape[:2]; W=max(48,int(np.ceil(48*w/h))); a=cv2.resize(c,(W,48))[...,::-1].astype(np.float32)/127.5-1; z=np.zeros((3,48,max(320,W)),np.float32); z[:,:,:W]=a.transpose(2,0,1); q=s.s.run(None,{'x':z[None]})[0][0]; k=q.argmax(1); o=[]; cf=[]; p=0
        for t,i in enumerate(k):
            if i and i!=p: o.append(s.d[i] if i<len(s.d) else ''); cf.append(q[t,i])
            p=i
        return logical(''.join(o).strip()),float(np.mean(cf)) if cf else 0
MIR=dict(zip('()[]{}<>«»',')(][}{><»«'))
def logical(v):
    if not re.search('[\u0590-\u08ff]',v): return v
    # visual -> logical: reverse all, then turn latin/number islands back
    r=''.join(MIR.get(c,c) for c in reversed(v)); return re.sub(r'[0-9A-Za-z٠-٩۰-۹](?:[0-9A-Za-z٠-٩۰-۹.,:/@%_+\-٫٬ ×]*[0-9A-Za-z٠-٩۰-۹%])?',lambda m:isl(m.group()),r)
def isl(t):
    # numbers separated by spaces keep right-to-left order between them only when no latin letters are inside
    if re.search('[A-Za-z]',t) or ' ' not in t: return t[::-1]
    return ' '.join(x[::-1] for x in t.split(' '))
def norm(t,loose=True):
    t=unicodedata.normalize('NFKC',t); t=re.sub('[\u064b-\u065f\u0670\u0640\u200c-\u200f]','',t)
    t=t.replace('ی','ي').replace('ک','ك').replace('ى','ي') if loose else t.replace('ی','ي').replace('ک','ك')
    t=t.translate({0x6f0+i:str(i) for i in range(10)}|{0x660+i:str(i) for i in range(10)}); t=t.replace('٫','.').replace('٬',',').replace('،',',').replace('×','x'); return re.sub(r'\s+',' ',t).strip()
def match(res,g,M):
    # res: list of (centre x, centre y, x-right, text); assigned to the true line whose box holds the centre
    Mi=np.linalg.inv(M); rows=[[] for _ in g]
    for cx,cy,t in res:
        p=Mi@[cx,cy,1]; x,y=p[0]/p[2],p[1]/p[2]; b=min(range(len(g)),key=lambda i:abs((g[i][1][1]+g[i][1][3])/2-y)); 
        if abs((g[b][1][1]+g[b][1][3])/2-y)<(g[b][1][3]-g[b][1][1])*.9+6: rows[b].append((x,t))
    o=[]
    for (t,b),r in zip(g,rows): ltr=t[0].isascii() and t[0].isalpha(); o.append(' '.join(x[1] for x in sorted(r,key=lambda z:z[0] if ltr else -z[0])))
    return o
def score(outs,g,acc):
    for (t,b),o in zip(g,outs):
        a,c=norm(t),norm(o); acc['ce']+=Lv.distance(a,c); acc['cn']+=len(a); acc['we']+=Lv.distance(a.split(),c.split()); acc['wn']+=len(a.split()); da,dc=re.findall(r'\d[\d.,:/]*',a),re.findall(r'\d[\d.,:/]*',c); acc['dn']+=len(da); acc['dk']+=sum(1 for x in da if x in dc)
import tesserocr
from PIL import Image
class Tess:
    def __init__(s,kind):
        d=f'td_{kind}'; os.makedirs(d,exist_ok=True)
        for a,b in ((f'ara_{kind}.traineddata','ara.traineddata'),('eng_fast.traineddata','eng.traineddata')):
            if not os.path.exists(d+'/'+b): os.symlink(os.path.abspath('m/'+a),d+'/'+b)
        s.api=tesserocr.PyTessBaseAPI(path=d,lang='ara+eng',psm=tesserocr.PSM.AUTO); s.line_api=tesserocr.PyTessBaseAPI(path=d,lang='ara+eng',psm=tesserocr.PSM.SINGLE_LINE)
    def page(s,im):
        s.api.SetImage(Image.fromarray(im)); L={}
        for r in s.api.GetTSVText(0).split('\n'):
            c=r.split('\t')
            if len(c)==12 and c[0]=='5' and c[11].strip(): L.setdefault(tuple(c[2:5]),[]).append((int(c[6]),int(c[7]),int(c[8]),int(c[9]),c[11]))
        return [((min(w[0] for w in v)+max(w[0]+w[2] for w in v))/2,float(np.median([w[1]+w[3]/2 for w in v])),' '.join(w[4] for w in v)) for v in L.values()]
    def __call__(s,c): s.line_api.SetImage(Image.fromarray(cv2.copyMakeBorder(c,8,8,8,8,cv2.BORDER_REPLICATE))); return s.line_api.GetUTF8Text().strip(),s.line_api.MeanTextConf()/100
def run(name,k,part=0,parts=1):
    f={'tess-fast page':lambda:Tess('fast').page,'tess-best page':lambda:Tess('best').page}.get(name); lines=None
    if f: f=f()
    else: rec,pad={'lines+tess-best':(lambda:Tess('best'),(.1,.05)),'lines+paddle-ar':(Paddle,(.1,.05)),'lines+waraqa':(lambda:Waraqa('o/v1.onnx'),(.25,.08)),'lines+waraqa-int8':(lambda:Waraqa('o/v1-int8.onnx'),(.25,.08))}[name]; rec=rec()
    A={}; T=[]
    for i,(font,kind,im,g,M) in enumerate(pages.allpages(k)):
        if i%parts!=part: continue
        t=time.time()
        if f: res=f(im)
        else: res=[(q[:,0].mean(),q[:,1].mean(),rec(crop(im,q,pad))[0]) for q,_ in det(im)]
        T.append(time.time()-t); o=match(res,g,M); 
        for key in (kind,'font '+font): score(o,g,A.setdefault(key,dict(ce=0,cn=0,we=0,wn=0,dn=0,dk=0)))
    return A,T
if __name__=='__main__':
    A,T=run(sys.argv[1],int(sys.argv[2])); print(sys.argv[1],'| median %.2fs'%np.median(T)); 
    for k in ('clean','scan','photo'): a=A[k]; print('  %-6s CER %.2f%% WER %.2f%% numbers %d/%d'%(k,100*a['ce']/a['cn'],100*a['we']/a['wn'],a['dk'],a['dn']))
    print('  fonts',{k[5:]:round(100*a['ce']/a['cn'],1) for k,a in A.items() if k.startswith('font')})
