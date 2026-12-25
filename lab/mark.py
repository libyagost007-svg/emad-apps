# «نسخة معدّلة»: written in the empty places of the page, all over it, and on a band added under it. Never on a letter.
import numpy as np, cv2
from PIL import Image, ImageDraw, ImageFont
import read as R, pages
RED=(196,30,44); T='نسخة معدّلة'
def put(im,boxes):
    H,W=im.shape[:2]; c=R.clean(im); g=cv2.cvtColor(c,cv2.COLOR_RGB2GRAY).astype(np.float32); bg=cv2.blur(cv2.dilate(g,np.ones((41,41))),(41,41)); g2=cv2.GaussianBlur(g,(0,0),2.); q=np.abs(cv2.GaussianBlur(bg,(0,0),4)-g2); ink=(q>max(20,3.5*np.median(q))).astype(np.uint8); ink=cv2.dilate(ink,np.ones((5,5))); dark=cv2.erode(g,np.ones((3,3))); I=cv2.integral(ink); full=lambda x0,y0,x1,y1:I[y1,x1]-I[y0,x1]-I[y1,x0]+I[y0,x0]
    band=int(H*.042); o=Image.fromarray(np.vstack([im,np.zeros((band,W,3),np.uint8)+np.uint8(RED)])); lay=Image.new('RGBA',o.size,(0,0,0,0)); d=ImageDraw.Draw(lay); n=0
    s=int(H*.0112); f=ImageFont.truetype(pages.path('cairo_b'),s,layout_engine=ImageFont.Layout.RAQM); l,t,r,b=f.getbbox(T,direction='rtl',anchor='lt'); w,h=r-l,b-t; taken=[]
    def spot(cx,cy,rx,ry):
        best=None
        for y in range(max(2,int(cy-ry)),min(H-h-3,int(cy+ry)),4):
            for x in range(max(8,int(cx-rx)),min(W-w-8,int(cx+rx)),10):
                if full(x-8,y-8,x+w+8,y+h+8)==0:
                    q=abs(x-cx)+1.5*abs(y-cy)
                    if best is None or q<best[0]: best=(q,x,y)
        return best
    def lay_(b_,al):
        nonlocal n
        if b_ is None or any(abs(b_[2]-a)<H*.028 and abs(b_[1]-c_)<w*1.25 for a,c_ in taken): return
        taken.append((b_[2],b_[1])); d.text((b_[1]-l,b_[2]-t),T,font=f,fill=RED+(al,),direction='rtl',anchor='lt'); n+=1
    for x0,y0,x1,y1 in boxes: q=int(y1+H*.0035); ink[max(0,q-6):q+8,max(0,x0-4):x1+4]=1
    I=cv2.integral(ink)
    for x0,y0,x1,y1 in boxes: lay_(spot((x0+x1)/2-w/2,y1+H*.012,W*.13,H*.03),150)          # one close to every change
    for k in range(9):
        for j in range(4): lay_(spot(W*(.06+.24*j+(.12 if k%2 else 0)),H*(.04+.11*k),W*.06,H*.035),105)   # and an even spread, so no useful piece is without it
    for x0,y0,x1,y1 in boxes:   # a fine line beside and under each changed place
        y=int(y1+H*.0035); d.line((x0,y,x1,y),fill=RED+(200,),width=max(2,H//1300))
    f=ImageFont.truetype(pages.path('cairo_b'),int(band*.46),layout_engine=ImageFont.Layout.RAQM); d.text((W/2,H+band*.5),f'{T} · ليست النسخة الأصلية',font=f,fill=(255,255,255,255),direction='rtl',anchor='mm')
    return np.array(Image.alpha_composite(o.convert('RGBA'),lay).convert('RGB')),n
if __name__=='__main__':
    a=cv2.imread('/tmp/d_prices_b.png')[...,::-1]; b,n=put(np.ascontiguousarray(a),[]); print(n); cv2.imwrite('/tmp/mk.png',cv2.resize(b,None,fx=.42,fy=.42,interpolation=cv2.INTER_AREA)[...,::-1])
