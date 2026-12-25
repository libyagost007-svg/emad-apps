# invented Arabic papers with the exact box of every word, and phone-camera faults put on them
import numpy as np, cv2, random
from PIL import Image, ImageDraw, ImageFont
F='/tmp/src/marsam/app/src/main/assets/fonts/'
S='''اجتمعت لجنة المتابعة صباح اليوم وناقشت خطة العمل للربع القادم|وأقرّت اللجنة توزيع المهام على الأقسام قبل نهاية الشهر|بلغت نسبة الإنجاز 87.5% حتى تاريخ 2026/12/24 في الموقع الأول|يعمل المتجر من الأحد إلى الخميس ويغلق أبوابه يوم الجمعة|وصلت الشحنة الثانية وتم فحص الصناديق كلها دون ملاحظات|نرجو ترتيب الرفوف قبل بداية الموسم الجديد بأسبوع واحد|تبدأ الدورة التدريبية بعد أسبوعين وتستمر ثلاثة أشهر كاملة|يجب إطفاء الأنوار وإغلاق النوافذ قبل مغادرة المكان|انتقل المعرض إلى القاعة الكبرى في الطابق الثاني من المبنى|سُلّم الملف رقم 48213 إلى مدير المشروع يوم الأربعاء|لا توجد رسوم إضافية على الطلبات المستلمة من الفرع|زرعنا أشجار الزيتون على حافة الطريق المؤدي إلى البحر|يحتاج الجهاز إلى شحن كامل قبل الاستعمال الأول بساعة|حجزنا قاعة الاجتماعات من الساعة 9:30 إلى الساعة 11:45|تتكون المجموعة من ثمانية ألوان وأربعة مقاسات مختلفة|للاستفسار يرجى الاتصال بقسم خدمة الزبائن خلال الدوام'''.split('|')
G=[('قهوة عربية','12','8.50'),('زيت زيتون','4','22.75'),('أرز بسمتي','10','6.25'),('شاي أخضر','7','3.90'),('سكر أبيض','15','2.40'),('طحين فاخر','9','5.15'),('عسل طبيعي','3','48.00'),('تمر مجفف','6','14.60')]
H=['تقرير المتابعة الشهري','إعلان إلى الزبائن الكرام','محضر استلام بضاعة','كشف أسعار المتجر','تعليمات استعمال القاعة','خطة العمل الأسبوعية']
K='/tmp/src/khana/app/src/main/assets/fonts/'
import os
def path(n):
    for d in (F,K,K+'g/'):
        if os.path.exists(d+n+'.ttf'): return d+n+'.ttf'
    return path(n[:-2])
fnt=lambda n,s: ImageFont.truetype(path(n),s,layout_engine=ImageFont.Layout.RAQM)
isl=lambda t: not any('\u0600'<=c<='\u06ff' for c in t)
SUB={}
class P:
    def __init__(s,W=1654,Hh=2339,paper=(252,251,247)): s.im=Image.new('RGB',(W,Hh),paper); s.d=ImageDraw.Draw(s.im); s.W=W; s.H=Hh; s.words=[]; s.n=0
    def line(s,t,x,y,f,ink=(28,28,34),mid=False,lim=None):
        ws=[SUB.get((s.n+1,w),w) for w in t.split()]; sp=f.getlength(' '); wd=[f.getlength(w,direction='ltr' if isl(w) else 'rtl') for w in ws]; tot=sum(wd)+sp*(len(ws)-1); r=x+tot/2 if mid else x; s.n+=1
        for w,l in zip(ws,wd):
            if lim and r-l<lim: break
            k=dict(font=f,direction='ltr' if isl(w) else 'rtl'); s.d.text((r-l,y),w,fill=ink,**k); s.words.append((w,s.d.textbbox((r-l,y),w,**k),s.n)); r-=l+sp
        return y
def page(rng,kind,font,size):
    p=P(paper=rng.choice([(252,251,247),(255,255,255),(246,241,228)])); f=fnt(font,size); b=fnt(font+'_b',int(size*1.45)); m=fnt(font+'_b',size); ink=rng.choice([(28,28,34),(20,30,80),(50,45,45)]); W=p.W; y=150; st=int(size*2.05); s=S[:]; rng.shuffle(s)
    if kind=='notice': p.d.rectangle((0,0,W,330),fill=(24,88,96)); p.line(rng.choice(H),W/2,110,b,(255,255,255),True); y=430
    else: p.line(rng.choice(H),W/2,y,b,ink,True); y+=int(size*3.6)
    if kind in('letter','notice'):
        while y<p.H-260 and s:
            t=s.pop(); p.line(t,W-150,y,f,ink,lim=130); y+=st+(st//2 if rng.random()<.25 else 0)
    elif kind=='table':
        for t in s[:4]: p.line(t,W-150,y,f,ink,lim=130); y+=st
        y+=30; X=[150,430,760,W-150]; rows=[('البيان','الكمية','السعر')]+rng.sample(G,7); h=int(size*2.1); y0=y
        for i,r in enumerate(rows):
            if i==0: p.d.rectangle((X[0],y,X[3],y+h),fill=(226,232,240))
            for t,x in zip(r,(W-190,(X[1]+X[2])/2,(X[0]+X[1])/2)): p.line(t,x,y+int(size*.35),m if i==0 else f,ink,mid=x!=W-190)
            y+=h
        for i in range(len(rows)+1): p.d.line((X[0],y0+i*h,X[3],y0+i*h),fill=(90,90,100),width=3)
        for x in X: p.d.line((x,y0,x,y),fill=(90,90,100),width=3)
        y+=50; p.line('المجموع الكلي 1,275.50 دينار',W-150,y,m,ink); y+=st
        for t in s[4:8]: p.line(t,W-150,y,f,ink,lim=130); y+=st
    else:
        for a,v in (('الاسم:','مروان الطيب'),('العنوان:','شارع البحر عمارة 14'),('التاريخ:','2026/12/20'),('رقم الهاتف:','091-0000000'),('نوع الطلب:','صيانة دورية'),('الملاحظات:','يرجى الحضور صباحًا')):
            p.line(a,W-150,y,m,ink); p.line(v,W-520,y,f,(25,45,140)); [p.d.ellipse((x,y+int(size*1.5),x+4,y+int(size*1.5)+4),fill=(120,120,120)) for x in range(170,W-500,16)]; y+=int(st*1.25)
        for t in s[:8]: p.line(t,W-150,y,f,ink,lim=130); y+=st
    return np.array(p.im),p.words
def bend(a,A):
    h,w=a.shape[:2]; yy,xx=np.mgrid[:h,:w].astype(np.float32); return cv2.remap(a,xx,yy-A*np.sin(np.pi*xx/w),cv2.INTER_LINEAR,borderMode=cv2.BORDER_REPLICATE)
LEVELS=('clean','scan','photo','bent','dim','far')
def spoil(a,level,rng,nr):
    """returns picture and a function page point -> picture point"""
    h,w=a.shape[:2]; f=lambda p:p
    if level=='clean': return a,f
    if level=='scan':
        M=cv2.getRotationMatrix2D((w/2,h/2),rng.uniform(-1.5,1.5),1); o=cv2.warpAffine(a,M,(w,h),borderValue=(255,)*3); o=cv2.GaussianBlur(o,(0,0),.8).astype(np.float32); o=238-(238-o)*.85+nr.normal(0,6,o.shape)
        o=np.clip(o,0,255).astype(np.uint8); return jpg(o,85),lambda p:p@M[:,:2].T+M[:,2]
    A=0
    if level=='bent': A=rng.uniform(22,38); a=bend(a,A)
    OW,OH={'far':(900,1200)}.get(level,(2160,2880)); q=lambda s:rng.uniform(-s,s); k=.035*OW; m=.07
    Q=np.float32([[OW*m,OH*m],[OW*(1-m),OH*m],[OW*(1-m),OH*(1-m)],[OW*m,OH*(1-m)]])+np.float32([[q(k),q(k)] for _ in range(4)]); M=cv2.getPerspectiveTransform(np.float32([[0,0],[w,0],[w,h],[0,h]]),Q)
    if level=='far': a=cv2.GaussianBlur(a,(0,0),.9)
    bg=np.zeros((OH,OW,3),np.uint8)+np.uint8([104,80,60]); bg=np.clip(bg+nr.normal(0,7,bg.shape),0,255).astype(np.uint8); o=cv2.warpPerspective(a,M,(OW,OH),flags=cv2.INTER_AREA if level!='far' else cv2.INTER_LINEAR); c=cv2.warpPerspective(np.full((h,w),255,np.uint8),M,(OW,OH)); o=np.where(c[...,None]>127,o,bg).astype(np.float32)
    yy,xx=np.mgrid[:OH,:OW].astype(np.float32); th=rng.uniform(0,6.3); l=1-{'photo':.3,'bent':.3,'dim':.45,'far':.3}[level]*((xx/OW)*np.cos(th)*.5+.5*(yy/OH)*np.sin(th)+.5); e=1/(1+np.exp((xx*.8+yy*.45-rng.uniform(.5,1.1)*OW)/(OW*.03))); l*=1-{'photo':.25,'bent':.35,'dim':.4,'far':.2}[level]*e
    if level=='bent': l*=1-.25*np.exp(-((xx-OW*.5)/(OW*.05))**2)
    warm=np.float32([1,.95,.86] if level=='dim' else [1,.985,.95]); o*=l[...,None]*warm; bl,no,qj={'photo':(1.1,4,88),'bent':(1.1,4,88),'dim':(1.9,11,70),'far':(.8,5,60)}[level]
    o=cv2.GaussianBlur(o,(0,0),bl); 
    if level=='dim': o=o*.62+8
    o=np.clip(o+nr.normal(0,no,o.shape),0,255).astype(np.uint8)
    def g(p): 
        p=np.asarray(p,float).copy(); p[:,1]+=A*np.sin(np.pi*p[:,0]/w); z=np.c_[p,np.ones(len(p))]@M.T; return z[:,:2]/z[:,2:]
    return jpg(o,qj),g
def jpg(o,q): return cv2.cvtColor(cv2.imdecode(cv2.imencode('.jpg',cv2.cvtColor(o,cv2.COLOR_RGB2BGR),[1,q])[1],1),cv2.COLOR_BGR2RGB)
FONTS=['amiri','naskh','cairo','almarai','plex','markazi','tajawal','kufi','scheherazade','readex','messiri','changa']
NEW=['harmattan','rubik','zain','lateef','sans','serif','baloo','kufam']   # faces the app does not carry
def papers(n=12,seed=11,FONTS=FONTS):
    for i in range(n):
        rng=random.Random(seed*100+i); kind=('letter','table','form','notice')[i%4]; font=FONTS[i%len(FONTS)]; size=rng.choice([34,38,42,46]); a,w=page(rng,kind,font,size); yield i,kind,font,a,w

NEW=['harmattan','rubik','zain','lateef','vazir','kufam','estedad','mada']
