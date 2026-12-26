# invented letters that look like real correspondence: many faces, close lines, stamps of colour, rules under words, and what phones do to pictures
import sys; sys.path.insert(1,'/tmp/lab')
import numpy as np,cv2,random,pages
from pages import P,fnt,isl
from PIL import ImageFont,ImageDraw,Image
EXTRA={'dejavu':'/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf','dejavub':'/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf'}
import glob
for g in glob.glob('/usr/share/fonts/**/FreeSerif*.ttf',recursive=True)+glob.glob('/usr/share/fonts/**/FreeMono.ttf',recursive=True): EXTRA['free_'+g.split('/')[-1][:-4]]=g
def F(n,s,b=False):
    if n in EXTRA: return ImageFont.truetype(EXTRA[n],s,layout_engine=ImageFont.Layout.RAQM)
    return fnt(n+('_b' if b else ''),s)
FACES=['amiri','naskh','almarai','tajawal','cairo','dejavu','scheherazade','plex','kufi','markazi','ruqaa','reemkufi','lateef','harmattan','baloo','messiri']+[k for k in EXTRA if k!='dejavu']
T=['متجر النسيم للتجارة العامة','الفرع الرئيسي - بنغازي','التاريخ: 2026/12/20م','الموافق: ٢٠/١٢/٢٠٢٦','السادة / شركة الزيتون المحترمين','مدينة بنغازي، شارع البحر (عمارة 14)','تحية طيبة وبعد ،،،','نفيدكم بأن مخزن بنغازي استلم البضاعة المرسلة من طرابلس كاملة','وعددها 36 صندوقًا بقيمة 1,275.50 دينار حسب الفاتورة رقم 48213','يرجى ترتيب موعد الزيارة القادمة في بنغازي قبل نهاية الشهر','كما نأمل إرسال كشف بالأصناف الناقصة إلى فرع بنغازي','• توصيل الطلبات داخل بنغازي مجانًا يوم الخميس','• خصم 15% على الكميات الكبيرة','البريد: info@naseem.example','Naseem Store Benghazi Branch','وتفضلوا بقبول فائق الاحترام','مدير الفرع','مروان الطيب','بنغـــازي','المــوضوع / طلب بضاعة']
def letter(i,face,size,seed,style):
    r=random.Random(seed); p=P(paper=r.choice([(252,251,247),(255,255,255),(246,241,228),(238,240,244)])); ink=r.choice([(28,28,34),(20,30,80),(60,55,55),(10,10,10)]); W=p.W; y=120; st=int(size*{'tight':1.35,'under':1.9,'table':2.,'bold':1.7,'water':1.8,'just':1.75,'big':1.6}[style]); b=style=='bold'; f=F(face,size,b)
    if style=='water':
        d=ImageDraw.Draw(p.im,'RGBA'); d.ellipse((400,500,1250,1350),outline=(90,130,190,70),width=26); d.ellipse((520,620,1130,1230),outline=(90,130,190,60),width=14); d.text((620,820),'النسيم',font=F('kufi',150,True),fill=(90,130,190,60),direction='rtl')
    L=T[:]; h=L[:2]; rest=L[2:]; r.shuffle(rest)
    for t in h: p.line(t,W/2,y,F(face,int(size*1.35),True) if face not in EXTRA else F(face,int(size*1.3)),ink,True); y+=int(st*1.4)
    for k,t in enumerate(rest):
        if y>p.H-160: break
        n=len(p.words); p.line(t,W-150,y,f,ink,lim=110)
        if style=='under' and k%2==0:
            bx=[w[1] for w in p.words[n:]]; yb=max(q[3] for q in bx)-int(size*(.12 if k%4 else -.05)); p.d.line((min(q[0] for q in bx),yb,max(q[2] for q in bx),yb),fill=ink,width=max(2,size//14))
        if style=='table':
            p.d.rectangle((110,y-int(size*.12),W-110,y+st-int(size*.12)),outline=(70,70,80),width=3); 
        y+=st
    return np.array(p.im),p.words
STY=['tight','under','table','bold','water','just','big']
def shoot(a,lv,rng,nr):
    if lv in pages.LEVELS: return pages.spoil(a,lv,rng,nr)
    h,w=a.shape[:2]
    if lv=='chat':   # a photo sent through a chat app: small and pressed hard
        b,g=pages.spoil(a,'photo',rng,nr); k=1280/max(b.shape[:2]); return pages.jpg(cv2.resize(b,None,fx=k,fy=k,interpolation=cv2.INTER_AREA),45),lambda p:g(p)*k
    if lv=='sharp':  # phones sharpen edges: a pale rim round every letter, and noise smoothed into patches
        b,g=pages.spoil(a,'photo',rng,nr); f=b.astype(np.float32); f=cv2.bilateralFilter(b,7,18,5).astype(np.float32); s=cv2.GaussianBlur(f,(0,0),2.2); return pages.jpg(np.clip(f+(f-s)*1.6,0,255).astype(np.uint8),75),g
    if lv=='shake':  # the hand moved
        b,g=pages.spoil(a,'photo',rng,nr); n=11; k=np.zeros((n,n),np.float32); t=rng.uniform(0,3.1); 
        for q in np.linspace(-5,5,40): k[int(round(5+q*np.sin(t))),int(round(5+q*np.cos(t)))]=1
        return pages.jpg(cv2.filter2D(b,-1,k/k.sum()),80),g
    if lv=='near':   # only part of the page, close
        y0=rng.randint(60,300); H=700; c=a[y0:y0+H,500:w-60]; k=3000/c.shape[1]; o=cv2.resize(c,None,fx=k,fy=k,interpolation=cv2.INTER_CUBIC); o=cv2.GaussianBlur(o,(0,0),3).astype(np.float32); hh,ww=o.shape[:2]; yy,xx=np.mgrid[:hh,:ww].astype(np.float32); o*=(1-.35*xx/ww*.6-.2*yy/hh)[...,None]; o=np.clip(o+nr.normal(0,6,o.shape),0,255).astype(np.uint8); return pages.jpg(o,80),lambda p:(np.asarray(p,float)-[500,y0])*k
    if lv=='crease': # folded and unfolded, rough paper
        n=cv2.resize(nr.normal(0,1,(h//60,w//60)).astype(np.float32),(w,h),interpolation=cv2.INTER_CUBIC)*7+cv2.GaussianBlur(nr.normal(0,1,(h,w)).astype(np.float32),(0,0),2.2)*14; f=a.astype(np.float32)+n[...,None]
        for x in (h/3,2*h/3): f-=30*np.exp(-((np.arange(h)-x)/5)**2)[:,None,None]; f+=14*np.exp(-((np.arange(h)-x-14)/9)**2)[:,None,None]
        return pages.spoil(np.clip(f,0,255).astype(np.uint8),'photo',rng,nr)
SHOTS=['clean','scan','photo','bent','dim','far','chat','sharp','shake','near','crease']
