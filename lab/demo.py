# the three papers of the trial. A shop that does not exist, prices and people made up
import numpy as np, cv2, random, pages
from pages import P, fnt
def grain(a,nr,s=1.):
    h,w=a.shape[:2]; n=cv2.resize(nr.normal(0,1,(h//40,w//40)).astype(np.float32),(w,h),interpolation=cv2.INTER_CUBIC)*2.2+cv2.GaussianBlur(nr.normal(0,1,(h,w)).astype(np.float32),(0,0),1.3)*3.2; return np.clip(a+n[...,None]*s,0,255).astype(np.uint8)
def prices():
    p=P(paper=(250,248,240)); W=p.W; ink=(30,34,60); b=fnt('almarai_b',74); m=fnt('almarai_b',42); f=fnt('almarai',42); p.line('كشف أسعار متجر النسيم',W/2,150,b,ink,True); p.line('الأسعار سارية حتى 2026/12/31 ما لم يُعلن غير ذلك',W/2,275,f,ink,True)
    X=[150,470,800,W-150]; y=y0=400; h=104; rows=[('الصنف','الكمية','السعر بالدينار'),('زيت زيتون بكر','12','22.75'),('أرز بسمتي','40','6.25'),('قهوة عربية','18','8.50'),('عسل طبيعي','6','48.00'),('تمر مجفف','25','14.60'),('شاي أخضر','30','3.90'),('طحين فاخر','55','5.15'),('سكر أبيض','70','2.40')]
    for i,r in enumerate(rows):
        if i==0: p.d.rectangle((X[0],y,X[3],y+h),fill=(219,226,238))
        for t,x in zip(r,(W-190,(X[1]+X[2])/2,(X[0]+X[1])/2)): p.line(t,x,y+22,m if i==0 else f,ink,mid=x!=W-190)
        y+=h
    for i in range(len(rows)+1): p.d.line((X[0],y0+i*h,X[3],y0+i*h),fill=(96,100,120),width=3)
    for x in X: p.d.line((x,y0,x,y),fill=(96,100,120),width=3)
    y+=70
    for t in ('يُضاف خصم 10% على الطلبات التي تزيد على 200 دينار','يفتح المتجر من الساعة 9:30 صباحًا إلى الساعة 8:00 مساءً','التوصيل مجاني داخل المدينة يوم الخميس من كل أسبوع'): p.line(t,W-150,y,f,ink); y+=92
    return p
def notice():
    p=P(paper=(253,252,248)); W=p.W; p.d.rectangle((0,0,W,360),fill=(22,92,98)); b=fnt('cairo_b',88); m=fnt('cairo_b',54); f=fnt('cairo',50); ink=(34,34,38); p.line('إعلان إلى زبائننا الكرام',W/2,96,b,(255,255,255),True); y=470; p.line('افتتاح الفرع الجديد لمتجر النسيم',W/2,y,m,(22,92,98),True); y+=170
    for t in ('يسرّنا دعوتكم إلى افتتاح فرعنا الثاني يوم السبت','الموافق 2027/01/16 في شارع الزيتون عمارة رقم 27','يبدأ الحفل عند الساعة 5:30 مساءً ويستمر ثلاث ساعات','تشمل عروض الافتتاح خصمًا قدره 15% على كل الأصناف','وهدية لأول خمسين زائرًا من أصحاب البطاقات الذهبية'): p.line(t,W-150,y,f,ink); y+=128
    y+=60; p.line('إدارة متجر النسيم',W/2,y,m,ink,True); return p
def letter():
    p=P(paper=(249,247,241)); W=p.W; ink=(26,26,30); b=fnt('mirza_b',84); f=fnt('mirza',56); p.line('محضر استلام بضاعة',W/2,150,b,ink,True); p.line('التاريخ: 2026/12/20',W-150,330,f,ink); p.line('رقم الطلب: 48213',W-150,430,f,ink); y=580
    for t in ('استلم مخزن متجر النسيم اليوم الشحنة الثانية من المورّد','وتم فحص الصناديق كلها بحضور أمين المخزن مروان الطيب','بلغ عدد الصناديق 36 صندوقًا وكانت جميعها سليمة','ونُقلت البضاعة إلى الطابق الأول قبل نهاية الدوام','وتبقى دفعة أخيرة تصل خلال أسبوعين من هذا التاريخ'): p.line(t,W-150,y,f,ink); y+=112
    return p
JOBS=dict(prices=(prices,'photo',5,[('زيتون','سمسم'),('22.75','19.50'),('40','65'),('2026/12/31','2027/03/15'),('الخميس','الأربعاء'),('10%','15%')]),
 notice=(notice,'bent',3,[('السبت','الاثنين'),('2027/01/16','2027/01/25'),('5:30','6:15'),('خمسين','سبعين'),('15%','30%')]),
 letter=(letter,'dim',7,[('48213','48321'),('الثانية','الثالثة'),('36','63'),('الأول','الثاني'),('أسبوعين','عشرة')]))
def make(n):
    global G; f,lv,sd,ch=JOBS[n]; p=f(); nr=np.random.default_rng(sd); a=grain(np.array(p.im),nr); b,G=pages.spoil(a,lv,random.Random(sd),nr); return b,ch,p
def corners(n): return G(np.float64([[2,2],[1652,2],[1652,2337],[2,2337]]))
