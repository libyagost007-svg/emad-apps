# the phone's reader, on the desk: page found, pulled flat, lines, words with their place
import numpy as np, cv2, ctypes, json, re, onnxruntime as ort
C=ctypes.CDLL('/tmp/lab/page.so'); C.t_detect.restype=ctypes.c_float; P=lambda a:a.ctypes.data_as(ctypes.c_void_p)
def sess(f): o=ort.SessionOptions(); o.intra_op_num_threads=4; o.log_severity_level=3; return ort.InferenceSession('/tmp/lab/'+f,o)
D=sess('lines.onnx'); R=sess('reader.onnx'); ABC=json.loads(R.get_modelmeta().custom_metadata_map['alphabet'])
def rgba(a): return np.ascontiguousarray(np.dstack([a,np.full(a.shape[:2],255,np.uint8)]))
def flat(im,L=3200):
    """page pulled straight; also the 3x3 that takes picture points there"""
    h,w=im.shape[:2]; k=min(1,1200/max(h,w)); s=rgba(cv2.resize(im,None,fx=k,fy=k,interpolation=cv2.INTER_AREA)); q=np.zeros(8,np.float32); v=C.t_detect(P(s),s.shape[1],s.shape[0],P(q))
    if v<=0: return im,np.eye(3),v
    q=(q/k).astype(np.float32); o=np.zeros(2,np.int32); C.t_size(P(q),w,h,L,P(o)); W,H=int(o[0]),int(o[1]); d=np.zeros((H,W,4),np.uint8); a=rgba(im)
    if min(W,H)<64 or not C.t_warp(P(a),w,h,P(q),P(d),W,H): return im,np.eye(3),0
    return d[...,:3].copy(),cv2.getPerspectiveTransform(q.reshape(4,2),np.float32([[0,0],[W,0],[W,H],[0,H]])),v
def clean(a,m=0): b=rgba(a); C.t_clean(P(b),b.shape[1],b.shape[0],m); return b[...,:3].copy()
def zones(im,long=1280,thr=.3,box=.55,un=1.6):
    H,W=im.shape[:2]; r=min(1,long/max(H,W)); w,h=max(32,round(W*r/32)*32),max(32,round(H*r/32)*32); a=cv2.resize(im,(w,h),interpolation=cv2.INTER_AREA)[...,::-1].astype(np.float32)/255; a=(a-[.485,.456,.406])/[.229,.224,.225]
    p=D.run(None,{D.get_inputs()[0].name:a.transpose(2,0,1)[None].astype(np.float32)})[0][0,0]; n,lb,st,_=cv2.connectedComponentsWithStats((p>thr).astype(np.uint8)); out=[]
    for i in range(1,n):
        if st[i,4]<12: continue
        x,y,ww,hh=st[i,:4]; m=lb[y:y+hh,x:x+ww]==i
        if p[y:y+hh,x:x+ww][m].mean()<box: continue
        ys,xs=np.nonzero(m); xs=xs+x; ys=ys+y; mx,my=xs.mean(),ys.mean(); cxx,cyy,cxy=((xs-mx)**2).mean(),((ys-my)**2).mean(),((xs-mx)*(ys-my)).mean(); an=.5*np.arctan2(2*cxy,cxx-cyy)
        if np.hypot(cxx-cyy,2*cxy)<.55*(cxx+cyy): an=0.
        c,s=np.cos(an),np.sin(an); u=(xs-mx)*c+(ys-my)*s; v=-(xs-mx)*s+(ys-my)*c; u0,u1,v0,v1=u.min(),u.max(),v.min(),v.max(); L,T=u1-u0+1,v1-v0+1; d=L*T*un/(2*(L+T)); u0-=d;u1+=d+1;v0-=d;v1+=d+1
        q=np.float32([[mx+a*c-b*s,my+a*s+b*c] for a,b in((u0,v0),(u1,v0),(u1,v1),(u0,v1))])*[W/w,H/h]
        if min(np.linalg.norm(q[1]-q[0]),np.linalg.norm(q[3]-q[0]))>=5: out.append(q)
    return out
def strip(im,q,a=.25,b=.08,cap=128):
    """line pulled straight; T takes strip points back to the page"""
    w=np.linalg.norm(q[1]-q[0]); h=np.linalg.norm(q[3]-q[0]); u=(q[1]-q[0])/w; v=(q[3]-q[0])/h; W,H=w+2*a*h,h+2*b*h; k=min(1,cap/H); ow,oh=max(8,round(W*k)),max(8,round(H*k)); o=q[0]-u*a*h-v*b*h
    T=np.float64([[u[0]*W/ow,v[0]*H/oh,o[0]],[u[1]*W/ow,v[1]*H/oh,o[1]]]); return cv2.warpAffine(im,T,(ow,oh),flags=cv2.INTER_AREA|cv2.WARP_INVERSE_MAP,borderMode=cv2.BORDER_REPLICATE),T
MIR=dict(zip('()[]{}<>«»',')(][}{><»«')); AR=re.compile('[\u0590-\u08ff]')
def logical(v):
    if not AR.search(v): return v
    r=''.join(MIR.get(c,c) for c in reversed(v)); return re.sub(r'[0-9A-Za-z٠-٩](?:[0-9A-Za-z٠-٩.,:/@%_+\-٫٬]*[0-9A-Za-z٠-٩%])?',lambda m:m.group()[::-1],r)
def line(c):
    g=cv2.cvtColor(c,cv2.COLOR_RGB2GRAY); lo,hi=np.percentile(g,1),np.percentile(g,99); inv=False
    if hi-lo>12 and (g>(lo+hi)/2).mean()<.5: g=255-g; lo,hi=255-hi,255-lo; inv=True
    h,w=g.shape; W=int(np.clip(round(w*64/h),8,2048)); g=cv2.resize(g,(W,64),interpolation=cv2.INTER_AREA if h>64 else cv2.INTER_CUBIC).astype(np.float32); pap=cv2.dilate(g.max(0)[None],np.ones((1,81)))[0]
    if pap.max()-pap.min()>40: g=np.minimum(255,g*255/pap); lo,hi=np.percentile(g,1),np.percentile(g,99)
    if 3<=hi-lo<100: g=np.clip((g-lo)*255/(hi-lo),0,255)
    X=(W+19)//4*4; z=np.zeros((64,X),np.float32); z[:,:W]=1-g/255; lp,ln=R.run(None,{'image':z[None,None],'widths':np.array([W],np.int64)}); n=int(ln[0]); lp=lp[0][:n]; k=lp.argmax(1); o=[]; p=0
    for t,i in enumerate(k):
        if i and i!=p: o.append((ABC[i-1],(t+.5)*w/n,float(np.exp(lp[t,i]))))
        p=i
    return o,inv
def words(o):
    """letters with their x, left to right as drawn → words"""
    out=[]; cur=[]
    for c in o+[(' ',0,1)]:
        if c[0].isspace():
            if cur: out.append((logical(''.join(x[0] for x in cur)),cur[0][1],cur[-1][1],float(np.mean([x[2] for x in cur]))))
            cur=[]
        else: cur.append(c)
    return out
