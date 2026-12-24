# inpainting methods sharing one signature: f(rgb uint8, mask bool) -> rgb. Used by the lab and by local checks.
import numpy as np, cv2, ctypes, os
def lib(p):
    l=ctypes.CDLL(p); l.ms_refine.argtypes=[ctypes.c_void_p]*3+[ctypes.c_int,ctypes.c_int,ctypes.c_float,ctypes.c_int,ctypes.c_uint32]; l.ms_membrane.argtypes=[ctypes.c_void_p]*2+[ctypes.c_int]*2; return l
def roi(m,W,H,k=1.9,mn=512):
    ys,xs=np.where(m); x0,x1,y0,y1=xs.min(),xs.max(),ys.min(),ys.max(); S=max(mn,int(max(x1-x0,y1-y0)*k)); w,h=min(W,S),min(H,S)
    l=int(np.clip((x0+x1)//2-w//2,0,W-w)); t=int(np.clip((y0+y1)//2-h//2,0,H-h)); return l,t,w,h
def down(im,n): return cv2.resize(im,(n,n),interpolation=cv2.INTER_AREA if max(im.shape[:2])>n else cv2.INTER_CUBIC)
def net(kind,s,im,m,n=512):
    a=down(im,n).astype(np.float32); k=(down((m*255).astype(np.uint8),n)>8).astype(np.float32)
    if kind=='migan':
        x=a/127.5-1; x=x*(1-k[...,None]); f=np.concatenate([(.5-k)[None],x.transpose(2,0,1)])[None].astype(np.float32); o=s.run(None,{'in':f})[0][0]; o=(o.transpose(1,2,0)+1)*127.5
    else:
        o=s.run(None,{'image':(a/255).transpose(2,0,1)[None].astype(np.float32),'mask':k[None,None]})[0][0].transpose(1,2,0)
        if o.max()<=2: o=o*255
    return np.clip(o,0,255).round().astype(np.uint8)
def several(s,I,M,k,how=np.median):
    f=[lambda a:a,lambda a:a[:,::-1],lambda a:a[::-1],lambda a:a[::-1,::-1]][:k]; o=[g(net('migan',s,g(I).copy(),g(M).copy())) for g in f]
    if how=='near':
        d=np.median(o,0); e=[np.abs(a.astype(np.float32)-d).sum() for a in o]; return o[int(np.argmin(e))].copy()
    return how(o,0).round().astype(np.uint8)
def grow(m,r): return cv2.dilate(m.astype(np.uint8),cv2.getStructuringElement(cv2.MORPH_ELLIPSE,(2*r+1,2*r+1)))>0 if r>0 else m
def fill(kind,s,core,im,m,refine=True,threads=4,looks=1,how=np.median):
    H,W=m.shape; l,t,w,h=roi(m,W,H); I=im[t:t+h,l:l+w]; M=m[t:t+h,l:l+w]; o=net(kind,s,I,M) if looks==1 else several(s,I,M,looks,how); c=cv2.resize(o,(w,h),interpolation=cv2.INTER_CUBIC if w>=512 else cv2.INTER_AREA)
    sc=max(w,h)/512
    R=np.dstack([I,np.full((h,w),255,np.uint8)]).copy(); C=np.dstack([c,np.full((h,w),255,np.uint8)]).copy(); K=(M*255).astype(np.uint8).copy()
    if refine: core.ms_refine(R.ctypes.data,C.ctypes.data,K.ctypes.data,w,h,max(1.,sc)*refine if refine is not True else max(1.,sc),threads,1)
    else: R[...,:3][M]=c[M]
    out=im.copy(); out[t:t+h,l:l+w][M]=R[...,:3][M]; return out
