# synthetic Arabic pages: every sentence below is made up for the test
import freetype, numpy as np, cv2, random, os, json, glob
from PIL import Image, ImageDraw, ImageFont
S='''يعمل المتجر من الأحد إلى الخميس ويغلق أبوابه يوم الجمعة
وصلت الشحنة الثانية صباح اليوم وتم فحص الصناديق كلها
نرجو ترتيب الرفوف قبل بداية الموسم الجديد
زرعنا أشجار الزيتون على حافة الطريق المؤدي إلى البحر
انخفضت درجة الحرارة ليلاً وهطلت أمطار خفيفة على الساحل
اختار الفريق لوناً أزرق للواجهة وخطاً واضحاً للعناوين
يحتاج الجهاز إلى شحن كامل قبل الاستعمال الأول
تبدأ الدورة التدريبية بعد أسبوعين وتستمر ثلاثة أشهر
أضف ملعقتين من زيت الزيتون ثم حرّك الخليط ببطء
قرأ الأطفال قصة قصيرة عن سمكة تبحث عن بيتها
يجب إطفاء الأنوار وإغلاق النوافذ قبل مغادرة المكان
ظهرت النتائج الأولية وكانت أفضل من المتوقع بكثير
تتكون المجموعة من ثمانية ألوان وأربعة مقاسات مختلفة
انتقل المعرض إلى القاعة الكبرى في الطابق الثاني
استعمل قطعة قماش جافة لتنظيف الشاشة ولا تستخدم الماء
سألت المهندسة عن سماكة الجدار ونوع العازل المستخدم
يؤثر الضوء الضعيف في جودة الصور الملتقطة داخل الغرف
حجزنا طاولة قرب النافذة المطلة على الحديقة
ضع الملصق في منتصف العلبة واضغط عليه عشر ثوانٍ
لا توجد رسوم إضافية على الطلبات المستلمة من الفرع'''.split('\n')
N=['رقم الطلب 48213 بتاريخ 2027/03/14','المجموع 1,275.50 دينار بعد خصم 10%','الساعة 9:45 صباحاً حتى 6:30 مساءً','المقاس 120 × 80 سم والوزن 3.4 كجم','عدد القطع ٢٥ والسعر ١٨٫٧٥ دينار','النسخة 2.1.6 تدعم Android 15 وما بعده','الموديل XR-204 متوفر باللون الأسود','البريد hello@example.com للاستفسار']
E=['Fresh coffee is served every morning','Model A-12 ships with a two year warranty','Total items 36 and boxes 4']
def lay(f,t,sz): return ImageFont.truetype(f,sz,layout_engine=ImageFont.Layout.RAQM)
def page(rng,font,W=1240,H=1754,size=34,ink=(25,25,30),paper=(252,251,247),n=None):
    im=Image.new('RGB',(W,H),paper); d=ImageDraw.Draw(im); y=110; g=[]; f=lay(font,'',size); big=lay(font,'',int(size*1.5)); first=True; pool=rng.sample(S,len(S))+rng.sample(N,len(N))+rng.sample(E,2); rng.shuffle(pool); fc=freetype.Face(font); pool=[t for t in pool if all(c==' ' or fc.get_char_index(ord(c)) for c in t)]
    for t in pool:
        if n and len(g)>=n: break
        ff=big if first else f; ltr=t[0].isascii() and t[0].isalpha(); L=ff.getlength(t,direction='ltr' if ltr else 'rtl')
        if L>W-200: ff=lay(font,'',int(ff.size*(W-200)/L)); L=ff.getlength(t,direction='ltr' if ltr else 'rtl')
        x=(W-L)//2 if first else (100 if ltr else W-100-L); d.text((x,y),t,font=ff,fill=ink,direction='ltr' if ltr else 'rtl'); b=d.textbbox((x,y),t,font=ff,direction='ltr' if ltr else 'rtl'); g.append((t,b)); y=max(y+int(ff.size*1.9),b[3]+int(size*.55)); first=False
        if y>H-150: break
    return np.array(im),g
def shot(a,rng,nr,level=1.):
    # phone picture of the page: angle, uneven light, soft shadow, blur, noise, jpeg
    H,W=a.shape[:2]; q=lambda s: rng.uniform(-s,s); P=np.float32([[0,0],[W,0],[W,H],[0,H]]); k=60*level; Q=P*.9+np.float32([W*.05,H*.05])+np.float32([[q(k),q(k)] for _ in range(4)]); M=cv2.getPerspectiveTransform(P,Q); bg=np.full_like(a,0)+np.uint8([110,84,62]); o=cv2.warpPerspective(a,M,(W,H),flags=cv2.INTER_AREA,borderMode=cv2.BORDER_CONSTANT,borderValue=(110,84,62)).astype(np.float32)
    yy,xx=np.mgrid[:H,:W].astype(np.float32); l=1-.35*level*(xx/W*np.cos(rng.uniform(0,6))+yy/H*.6); s=1/(1+np.exp((xx*.8+yy*.5-rng.uniform(.4,1.)*W)/60)); o*=(l*(1-.35*level*s))[...,None]; o=cv2.GaussianBlur(o,(0,0),.6+.5*level); o+=nr.normal(0,4*level,o.shape); o=np.clip(o,0,255).astype(np.uint8); o=cv2.imdecode(cv2.imencode('.jpg',o[...,::-1],[1,70])[1],1)[...,::-1]; return o,M
def scan(a,rng,nr):
    H,W=a.shape[:2]; M=cv2.getRotationMatrix2D((W/2,H/2),rng.uniform(-1.6,1.6),1); o=cv2.warpAffine(a,M,(W,H),borderValue=(255,255,255)); o=cv2.GaussianBlur(o,(0,0),.7).astype(np.float32); o=235-(235-o)*.82+nr.normal(0,7,o.shape); return np.clip(o,0,255).astype(np.uint8),np.vstack([M,[0,0,1]])
FONTS=['naskh','amiri','tajawal','cairo','plex','kufi','almarai','scheherazade','markazi','readex']
def allpages(k=12,seed=4):
    rng=random.Random(seed); nr=np.random.default_rng(seed); o=[]
    for i in range(k):
        f=[p for p in glob.glob(os.path.dirname(os.path.abspath(__file__))+'/../app/src/main/assets/fonts/'+FONTS[i%len(FONTS)]+'.ttf')][0]; a,g=page(rng,f,size=rng.choice([26,30,34,38]))
        for kind in ('clean','scan','photo'):
            b,M=(a,np.eye(3)) if kind=='clean' else scan(a,rng,nr) if kind=='scan' else shot(a,rng,nr); o.append((FONTS[i%len(FONTS)],kind,b,g,M))
    return o
