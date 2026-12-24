# وثائق اختبار WordRender، مصطنعة بالكامل: لا أسماء حقيقية ولا مستندات حقيقية.
# python3 word-fixtures.py app/src/androidTest/assets/word app/src/main/assets/fonts/tajawal.ttf
import io, sys, zipfile, struct, os
from docx import Document
from docx.shared import Pt, Cm, RGBColor, Emu
from docx.enum.text import WD_ALIGN_PARAGRAPH as AL, WD_BREAK
from docx.enum.section import WD_ORIENT, WD_SECTION
from docx.oxml.ns import qn, nsdecls
from docx.oxml import OxmlElement, parse_xml
from PIL import Image, ImageDraw
O=sys.argv[1]; os.makedirs(O,exist_ok=True)
AR='Noto Naskh Arabic'; LA='Liberation Serif'

def E(tag,**a):
    e=OxmlElement(tag)
    for k,v in a.items(): e.set(qn('w:'+k),str(v))
    return e
def base(font=AR,size=14,latin='Times New Roman',compat=15):
    d=Document(); s=d.styles['Normal']; rp=s.element.get_or_add_rPr()
    for x in list(rp): rp.remove(x)
    rp.append(E('w:rFonts',ascii=latin,hAnsi=latin,cs=font)); rp.append(E('w:sz',val=size*2)); rp.append(E('w:szCs',val=size*2)); rp.append(E('w:lang',val='en-US',bidi='ar-LY'))
    pp=s.element.get_or_add_pPr(); pp.append(E('w:spacing',before=0,after=120,line=276,lineRule='auto'))
    st=d.settings.element; c=st.find(qn('w:compat'))
    if c is None: c=E('w:compat'); st.append(c)
    for x in c.findall(qn('w:compatSetting')): c.remove(x)
    c.append(E('w:compatSetting',name='compatibilityMode',uri='http://schemas.microsoft.com/office/word',val=compat))
    sec=d.sections[0]; sec.page_width=Emu(int(11906*635)); sec.page_height=Emu(int(16838*635))
    for m in ('left_margin','right_margin','top_margin','bottom_margin'): setattr(sec,m,Cm(2.5))
    return d
def run(p,t,rtl=True,b=False,i=False,u=False,size=None,color=None,font=None):
    r=p.add_run(t); rp=r._r.get_or_add_rPr()
    if font: rp.append(E('w:rFonts',ascii=font,hAnsi=font,cs=font))
    if b: rp.append(E('w:b')); rp.append(E('w:bCs'))
    if i: rp.append(E('w:i')); rp.append(E('w:iCs'))
    if color: rp.append(E('w:color',val=color))
    if size: rp.append(E('w:sz',val=int(size*2))); rp.append(E('w:szCs',val=int(size*2)))
    if u: rp.append(E('w:u',val='single'))
    if rtl: rp.append(E('w:rtl'))
    return r
def par(d,t='',jc=None,bidi=True,style=None,**k):
    p=d.add_paragraph(style=style); pp=p._p.get_or_add_pPr()
    if bidi: pp.append(E('w:bidi'))
    if jc: pp.append(E('w:jc',val=jc))
    if t: run(p,t,rtl=bidi,**k)
    return p
def field(p,code,rtl=True):
    for kind in ('begin','instr','separate','res','end'):
        r=run(p,'1' if kind=='res' else '',rtl)
        if kind=='instr': t=OxmlElement('w:instrText'); t.set(qn('xml:space'),'preserve'); t.text=f' {code} '; r._r.append(t)
        elif kind!='res': r._r.append(E('w:fldChar',fldCharType=kind))
def hf(d,head,sec=None):
    s=sec or d.sections[0]; p=s.header.paragraphs[0]; pp=p._p.get_or_add_pPr(); pp.append(E('w:pBdr')); pp[-1].append(E('w:bottom',val='single',sz=6,space=1,color='1F4E79')); pp.append(E('w:bidi')); pp.append(E('w:jc',val='center')); run(p,head,size=11,color='1F4E79')
    p=s.footer.paragraphs[0]; pp=p._p.get_or_add_pPr(); pp.append(E('w:bidi')); pp.append(E('w:jc',val='center')); run(p,'صفحة ',size=10); field(p,'PAGE'); run(p,' من ',size=10); field(p,'NUMPAGES')
W='الموظف العميل الطلب المستند الجدول الإدارة المراجعة الخدمة التاريخ الملاحظات الأعمال الشهرية المتابعة التقرير الفرع الاجتماع القرار اللجنة الأسبوع القادم الجديد المطلوب المرفق الأول الثاني النهائي'.split()
V='يرجى تتم وفق خلال بعد قبل على من إلى مع حسب لأن كما ثم'.split()
def text(n,seed):
    o=[]; x=seed
    for k in range(n):
        x=(x*1103515245+12345)&0x7fffffff; w=(V if k%4==1 else W)[(x>>8)%(len(V) if k%4==1 else len(W))]; o.append(w+('،' if k%11==10 else ''))
    return ' '.join(o)+'.'
def pic(w=320,h=200,c=(31,78,121)):
    im=Image.new('RGB',(w,h),(240,246,252)); d=ImageDraw.Draw(im); d.rectangle((6,6,w-7,h-7),outline=c,width=6); d.ellipse((w//3,h//5,2*w//3,4*h//5),fill=c); d.line((0,0,w,h),fill=(200,60,40),width=5); b=io.BytesIO(); im.save(b,'PNG'); b.seek(0); return b

# 1) رسالة عربية من عدة صفحات: رأس وتذييل بأرقام الصفحات، وفاصل صفحة يدوي
d=base(); hf(d,'شركة المثال للخدمات التجريبية')
par(d,'التاريخ: 2026/12/24',jc='right'); par(d,'السادة / شركة المثال المحترمين',b=True,size=16); par(d,'الموضوع: طلب تجريبي لمطابقة الصفحات',jc='center',b=True,u=True,size=16); par(d,'السلام عليكم ورحمة الله وبركاته،')
for i in range(9): par(d,text(55+i*3,i+3),jc='both')
p=par(d); p.add_run().add_break(WD_BREAK.PAGE)
par(d,'البند الثاني (تكملة)',b=True,size=16)
for i in range(14): par(d,text(48+i*2,i+31),jc='both')
par(d,'وتفضلوا بقبول فائق الاحترام،،',jc='center'); par(d,'مدير القسم التجريبي',jc='right',b=True); d.save(O+'/letter.docx')

# 2) جدول من اليمين بخلايا مدموجة وحدود وتظليل
def tbl(d,rows,widths,bidi=True,borders=True,jc=None):
    t=d.add_table(rows=rows,cols=len(widths)); pr=t._tbl.tblPr
    for x in list(pr): pr.remove(x)
    if bidi: pr.append(E('w:bidiVisual'))
    pr.append(E('w:tblW',w=sum(widths),type='dxa'))
    if jc: pr.append(E('w:jc',val=jc))
    if borders:
        b=E('w:tblBorders'); [b.append(E('w:'+k,val='single',sz=4,space=0,color='000000')) for k in ('top','left','bottom','right','insideH','insideV')]; pr.append(b)
    pr.append(E('w:tblLayout',type='fixed')); m=E('w:tblCellMar'); m.append(E('w:left',w=108,type='dxa')); m.append(E('w:right',w=108,type='dxa')); pr.append(m)
    for g,w in zip(t._tbl.tblGrid.findall(qn('w:gridCol')),widths): g.set(qn('w:w'),str(w))
    for r in t.rows:
        for c,w in zip(r._tr.findall(qn('w:tc')),widths): tp=c.get_or_add_tcPr(); [tp.remove(x) for x in list(tp)]; tp.append(E('w:tcW',w=w,type='dxa'))
    return t
def cell(c,t,jc=None,b=False,fill=None,va=None,color=None,rtl=True,size=12):
    p=c.paragraphs[0]; pp=p._p.get_or_add_pPr(); pp.append(E('w:spacing',before=0,after=0,line=240,lineRule='auto'))
    if rtl: pp.append(E('w:bidi'))
    if jc: pp.append(E('w:jc',val=jc))
    run(p,t,rtl=rtl,b=b,color=color,size=size); tp=c._tc.get_or_add_tcPr()
    if fill: tp.append(E('w:shd',val='clear',color='auto',fill=fill))
    if va: tp.append(E('w:vAlign',val=va))
d=base(); par(d,'جدول المتابعة الشهرية',jc='center',b=True,size=18)
t=tbl(d,7,[900,3000,1700,1700,1750])
for c,x in zip(t.rows[0].cells,['م','البيان','الكمية','السعر','الإجمالي']): cell(c,x,'center',True,'1F4E79','center','FFFFFF')
D=[('1','أوراق طباعة','12','4.500','54.000'),('2','أقلام حبر','30','1.250','37.500'),('3','ملفات حفظ','8','6.000','48.000'),('4','أحبار طابعة','2','85.000','170.000')]
for r,v in zip(t.rows[1:5],D):
    for i,(c,x) in enumerate(zip(r.cells,v)): cell(c,x,None if i==1 else 'center',fill='EAF1F8' if int(v[0])%2==0 else None,va='center')
a=t.cell(5,0).merge(t.cell(5,3)); cell(a,'المجموع الكلي','center',True,'D9E2F3'); cell(t.cell(5,4),'309.500','center',True,'D9E2F3')
a=t.cell(6,1).merge(t.cell(6,4)); cell(t.cell(6,0),'!','center'); cell(a,'ملاحظة: الأسعار تجريبية (غير حقيقية) وتشمل 15% خصمًا.')
par(d); t=tbl(d,4,[2200,2200,2200,2200],jc='center')
a=t.cell(0,0).merge(t.cell(2,0)); cell(a,'خلية مدموجة عموديًا',jc='center',va='center',fill='FFF2CC')
for r in range(4):
    for c in range(4):
        if c==0 and r<3: continue
        cell(t.cell(r,c),f'خلية {r+1}-{c+1}','center')
h=t.rows[3]._tr.get_or_add_trPr(); h.append(E('w:trHeight',val=900,hRule='exact')); par(d)
t=tbl(d,3,[3000,3000,3000],bidi=False)
for r in range(3):
    for c in range(3): cell(t.cell(r,c),f'LTR cell {r+1}.{c+1}',rtl=False)
d.save(O+'/table.docx')

# 3) عربي ولاتيني وأرقام
d=base()
for x in ['التاريخ 2026/12/24 الموافق (الخميس) الساعة 10:30','رقم الهاتف التجريبي: 000-111-2222 (داخلي 45)','النسبة 15% والمبلغ 1,250.750 دينار','البند (أ) والبند [ب] و«ج» ثم {د}','من 1 إلى 10 ومن 5-7 ثم 3/4','هل تم الاستلام؟ نعم! ولا، لا بأس؛ شكرًا.','الأسعار: لأ لإ لآ لا إلا لأن الآلات والإدارة والأعمال']: par(d,x)
p=par(d); run(p,'تم إرسال الملف '); run(p,'Report_v2.pdf',rtl=False); run(p,' عبر البريد '); run(p,'user@example.com',rtl=False); run(p,' يوم 5/1.')
p=par(d); run(p,'نظام '); run(p,'Android 15 (API 35)',rtl=False,b=True); run(p,' وإصدار '); run(p,'Word 2021',rtl=False,i=True); run(p,' معًا')
par(d,'English paragraph with 123 numbers, (parentheses) and a date 24/12/2026.',bidi=False); p=par(d,bidi=False); run(p,'Mixed: the Arabic word ',rtl=False); run(p,'السلام عليكم'); run(p,' sits inside an English line.',rtl=False)
par(d,'سطر محاذاته لليسار الفعلي',jc='right'); par(d,'سطر محاذاته لليمين الفعلي',jc='left'); par(d,'سطر في الوسط',jc='center'); par(d,'نص عريض ومسطر وملون',b=True,u=True,color='C00000'); par(d,'نص مائل',i=True)
p=par(d); run(p,'مرتفع'); r=run(p,'2',size=14); r._r.get_or_add_rPr().append(E('w:vertAlign',val='superscript')); run(p,' ومنخفض H'); r=run(p,'2',size=14); r._r.get_or_add_rPr().append(E('w:vertAlign',val='subscript'))
p=par(d); p._p.get_or_add_pPr().insert(0,E('w:tabs')); p._p.pPr[0].append(E('w:tab',val='center',pos=4500)); p._p.pPr[0].append(E('w:tab',val='right',pos=9000,leader='dot')); run(p,'بداية'); run(p,'').add_tab(); run(p,'وسط'); run(p,'').add_tab(); run(p,'نهاية')
d.save(O+'/mixed.docx')

# 4) صور في السطر ومعلّقة
def anchor(d,p,x,y,w,h,wrap='wrapNone',behind=0,relH='page',relV='page',alignH=None):
    r=p.add_run(); r.add_picture(pic(),width=Cm(w),height=Cm(h)); inl=r._r.find('.//'+qn('wp:inline')); g=inl.find(qn('a:graphic')); dp=inl.find(qn('wp:docPr'))
    ph=f'<wp:align>{alignH}</wp:align>' if alignH else f'<wp:posOffset>{int(x*360000)}</wp:posOffset>'; wr='<wp:wrapSquare wrapText="bothSides"/>' if wrap=='wrapSquare' else f'<wp:{wrap}/>'
    a=parse_xml(f'<wp:anchor {nsdecls("wp","a","pic","r")} distT="0" distB="0" distL="114300" distR="114300" simplePos="0" relativeHeight="{100+behind}" behindDoc="{behind}" locked="0" layoutInCell="1" allowOverlap="1"><wp:simplePos x="0" y="0"/><wp:positionH relativeFrom="{relH}">{ph}</wp:positionH><wp:positionV relativeFrom="{relV}"><wp:posOffset>{int(y*360000)}</wp:posOffset></wp:positionV><wp:extent cx="{int(w*360000)}" cy="{int(h*360000)}"/><wp:effectExtent l="0" t="0" r="0" b="0"/>{wr}<wp:docPr id="{dp.get("id")}" name="p"/><wp:cNvGraphicFramePr/></wp:anchor>')
    a.append(g); inl.getparent().replace(inl,a)
d=base(); par(d,'صورة في السطر:',b=True); p=par(d,jc='center'); p.add_run().add_picture(pic(),width=Cm(6),height=Cm(3.75)); par(d,text(30,5))
p=par(d,text(90,9),jc='both'); anchor(d,p,2.5,0.2,5,3.2,'wrapSquare',relH='column',relV='paragraph',alignH='left')
p=par(d,text(60,11),jc='both'); anchor(d,p,15,24,3.5,2.2); p=par(d,text(40,13)); anchor(d,p,6,17,9,6,behind=1); p=par(d,text(20,17)); anchor(d,p,5,0.3,6,2,'wrapTopAndBottom',relH='column',relV='paragraph'); par(d,'فقرة بعد الصورة.'); d.save(O+'/pictures.docx')

# 5) مقطع عرضي بين مقطعين طوليين
d=base(); hf(d,'تقرير بمقاطع مختلفة الاتجاه'); par(d,'القسم الأول (طولي)',b=True,size=18); [par(d,text(50,k),jc='both') for k in range(4)]
s=d.add_section(WD_SECTION.NEW_PAGE); s.orientation=WD_ORIENT.LANDSCAPE; s.page_width,s.page_height=s.page_height,s.page_width; par(d,'القسم الثاني (عرضي)',b=True,size=18)
t=tbl(d,6,[2200]*6)
for r in range(6):
    for c in range(6): cell(t.cell(r,c),f'عمود {c+1}' if r==0 else f'{r*10+c}','center',b=r==0,fill='E2EFDA' if r==0 else None)
s=d.add_section(WD_SECTION.NEW_PAGE); s.orientation=WD_ORIENT.PORTRAIT; s.page_width,s.page_height=s.page_height,s.page_width; par(d,'القسم الثالث (طولي)',b=True,size=18); [par(d,text(40,k+20),jc='both') for k in range(3)]; d.save(O+'/landscape.docx')

# 6) قوائم نقطية ورقمية متداخلة
NUM='''<w:numbering %s><w:abstractNum w:abstractNumId="50"><w:multiLevelType w:val="hybridMultilevel"/>%s</w:abstractNum><w:abstractNum w:abstractNumId="51"><w:multiLevelType w:val="hybridMultilevel"/>%s</w:abstractNum><w:abstractNum w:abstractNumId="52"><w:multiLevelType w:val="multilevel"/>%s</w:abstractNum><w:num w:numId="50"><w:abstractNumId w:val="50"/></w:num><w:num w:numId="51"><w:abstractNumId w:val="51"/></w:num><w:num w:numId="52"><w:abstractNumId w:val="52"/></w:num><w:num w:numId="53"><w:abstractNumId w:val="50"/><w:lvlOverride w:ilvl="0"><w:startOverride w:val="1"/></w:lvlOverride></w:num></w:numbering>'''
def lvl(i,f,t,font=None): return f'<w:lvl w:ilvl="{i}"><w:start w:val="1"/><w:numFmt w:val="{f}"/><w:lvlText w:val="{t}"/><w:lvlJc w:val="left"/><w:pPr><w:ind w:left="{720*(i+1)}" w:hanging="360"/></w:pPr>'+(f'<w:rPr><w:rFonts w:ascii="{font}" w:hAnsi="{font}" w:hint="default"/></w:rPr>' if font else '')+'</w:lvl>'
d=base(); np=d.part.numbering_part; root=parse_xml(NUM%(nsdecls('w'),lvl(0,'decimal','%1.')+lvl(1,'arabicAbjad','%2)'),lvl(0,'bullet','\uf0b7','Symbol')+lvl(1,'bullet','\uf0d8','Wingdings'),lvl(0,'decimal','%1')+lvl(1,'decimal','%1.%2')+lvl(2,'decimal','%1.%2.%3')))
for x in list(np.element): np.element.remove(x)
for x in list(root): np.element.append(x)
def li(t,n,l=0): p=par(d); pp=p._p.pPr; q=E('w:numPr'); q.append(E('w:ilvl',val=l)); q.append(E('w:numId',val=n)); pp.insert(0,q); run(p,t); return p
par(d,'خطوات العمل',b=True,size=18)
for k,(t,l) in enumerate([('تجهيز المستندات المطلوبة للمراجعة',0),('مراجعة الطلب',0),('التأكد من صحة البيانات',1),('توقيع النموذج',1),('إرسال النسخة النهائية إلى اللجنة المختصة مع كل المرفقات المطلوبة حسب التعليمات الأخيرة الصادرة خلال الأسبوع',0)]): li(t,50,l)
par(d,'ملاحظات',b=True,size=18); [li(t,51,l) for t,l in [('نقطة أولى',0),('نقطة ثانية',0),('نقطة فرعية',1),('نقطة ثالثة',0)]]
par(d,'ترقيم متعدد المستويات',b=True,size=18); [li(t,52,l) for t,l in [('الباب الأول',0),('الفصل الأول',1),('المبحث الأول',2),('المبحث الثاني',2),('الفصل الثاني',1),('الباب الثاني',0)]]
par(d,'قائمة تبدأ من جديد',b=True,size=18); [li(t,53) for t in ['أولًا','ثانيًا','ثالثًا']]; d.save(O+'/lists.docx')

# 7) مربع نص وإطار وشكل، وارتفاع سطر ثابت
d=base(); par(d,'مربع نص وإطار',b=True,size=18)
TB='''<w:r %s xmlns:mc="http://schemas.openxmlformats.org/markup-compatibility/2006" xmlns:wps="http://schemas.microsoft.com/office/word/2010/wordprocessingShape"><mc:AlternateContent><mc:Choice Requires="wps"><w:drawing><wp:anchor distT="0" distB="0" distL="114300" distR="114300" simplePos="0" relativeHeight="5" behindDoc="0" locked="0" layoutInCell="1" allowOverlap="1"><wp:simplePos x="0" y="0"/><wp:positionH relativeFrom="page"><wp:posOffset>%d</wp:posOffset></wp:positionH><wp:positionV relativeFrom="page"><wp:posOffset>%d</wp:posOffset></wp:positionV><wp:extent cx="%d" cy="%d"/><wp:effectExtent l="0" t="0" r="0" b="0"/><wp:wrapNone/><wp:docPr id="%d" name="s"/><wp:cNvGraphicFramePr/><a:graphic><a:graphicData uri="http://schemas.microsoft.com/office/word/2010/wordprocessingShape"><wps:wsp><wps:cNvSpPr/><wps:spPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="%d" cy="%d"/></a:xfrm><a:prstGeom prst="%s"><a:avLst/></a:prstGeom>%s</wps:spPr>%s<wps:bodyPr lIns="91440" tIns="45720" rIns="91440" bIns="45720" anchor="ctr"/></wps:wsp></a:graphicData></a:graphic></wp:anchor></w:drawing></mc:Choice></mc:AlternateContent></w:r>'''
def box(p,i,x,y,w,h,g,style,t=None):
    c=lambda v:int(v*360000); tx=f'<wps:txbx><w:txbxContent><w:p><w:pPr><w:spacing w:before="0" w:after="0" w:line="240" w:lineRule="auto"/><w:bidi/><w:jc w:val="center"/></w:pPr><w:r><w:rPr><w:rtl/></w:rPr><w:t>{t}</w:t></w:r></w:p></w:txbxContent></wps:txbx>' if t else ''
    p._p.append(parse_xml(TB%(nsdecls('w','wp','a','r'),c(x),c(y),c(w),c(h),i,c(w),c(h),g,style,tx)))
p=par(d,text(25,3)); box(p,1,4,8,7,2.2,'roundRect','<a:solidFill><a:srgbClr val="DEEAF6"/></a:solidFill><a:ln w="19050"><a:solidFill><a:srgbClr val="1F4E79"/></a:solidFill></a:ln>','نص داخل مربع'); box(p,2,4,11.5,12,0,'line','<a:ln w="28575"><a:solidFill><a:srgbClr val="C00000"/></a:solidFill><a:prstDash val="dash"/></a:ln>'); box(p,3,13,8,3,2.2,'ellipse','<a:noFill/><a:ln w="12700"><a:solidFill><a:srgbClr val="548235"/></a:solidFill></a:ln>','ختم')
def frame(t,x,y,w,h,size=14):
    p=par(d); pp=p._p.pPr; pp.insert(0,E('w:framePr',w=w,h=h,hRule='exact',wrap='around',vAnchor='page',hAnchor='page',x=x,y=y)); pp.insert(1,E('w:spacing',before=0,after=0,line=h,lineRule='exact')); run(p,t,size=size)
frame('إطار في مكان ثابت',2268,7200,3400,480); frame('إطار ثانٍ 2026/12/24',6400,7200,3400,480)
for k in range(3): p=par(d,text(30,k+40)); [p._p.pPr.remove(x) for x in p._p.pPr.findall(qn('w:spacing'))]; p._p.pPr.append(E('w:spacing',before=0,after=0,line=500,lineRule='exact'))
p=par(d,'فقرة بارتفاع سطر لا يقل عن 30 نقطة'); p._p.pPr.append(E('w:spacing',before=240,after=240,line=600,lineRule='atLeast')); d.save(O+'/shapes.docx')

# 8) جدول طويل على صفحات، صف العنوان يتكرر
d=base(); hf(d,'كشف طويل'); par(d,'كشف الأصناف',jc='center',b=True,size=18); t=tbl(d,90,[900,4000,2000,2150]); t.rows[0]._tr.get_or_add_trPr().append(E('w:tblHeader'))
for c,x in zip(t.rows[0].cells,['م','اسم الصنف','الرمز','التاريخ']): cell(c,x,'center',True,'D9D9D9')
for k,r in enumerate(t.rows[1:],1):
    for c,x,q in zip(r.cells,[str(k),text(3 if k%7 else 14,k)[:-1],f'A-{1000+k}',f'2026/{k%12+1:02d}/{k%28+1:02d}'],['center',None,'center','center']): cell(c,x,q,rtl=not x.startswith('A-'))
d.save(O+'/longtable.docx')

# 9) خطوط غير موجودة
d=base('Simplified Arabic',14); par(d,'هذا النص بخط Simplified Arabic غير الموجود',b=True); par(d,text(40,2),jc='both')
for f in ['Traditional Arabic','Arial','Calibri','Tahoma','Sakkal Majalla','خط غير معروف']: p=par(d); run(p,f'نص تجريبي بخط آخر رقم 123 ',font=f); run(p,f'Sample text in {f if f.isascii() else "Unknown"}',rtl=False,font=f)
d.save(O+'/fonts.docx')

# 10) ملفات لا تُحوَّل: فارغ، تالف، doc قديم، محمي، ليس Word
d=Document(); d.save(O+'/empty.docx'); b=open(O+'/table.docx','rb').read(); open(O+'/damaged.docx','wb').write(b[:len(b)//2]); ole=b'\xd0\xcf\x11\xe0\xa1\xb1\x1a\xe1'+bytes(504)
def entry(n): u=n.encode('utf-16le'); return u+bytes(64-len(u))+struct.pack('<H',len(u)+2)+bytes(62)
open(O+'/old.doc','wb').write(ole+entry('Root Entry')+entry('WordDocument')+entry('1Table')+bytes(6000)); open(O+'/locked.docx','wb').write(ole+entry('Root Entry')+entry('EncryptionInfo')+entry('EncryptedPackage')+bytes(6000))
z=zipfile.ZipFile(O+'/notword.docx','w'); z.writestr('hello.txt','hello'); z.close()
# نص يحاول الحقن: يجب أن يظهر حرفيًا
d=base(); par(d,'<img src=x onerror="document.title=1"><script>alert(1)</script>',bidi=False); par(d,'نص عادي بعده'); d.save(O+'/inject.docx')
from docx.opc.part import Part
from docx.opc.packuri import PackURI
NSW=nsdecls('w')
import uuid, re
# 11) حواشٍ سفلية
d=base(); hf(d,'مستند بحواشٍ')
fn=f'<w:footnotes {NSW}><w:footnote w:type="separator" w:id="-1"><w:p><w:r><w:separator/></w:r></w:p></w:footnote><w:footnote w:type="continuationSeparator" w:id="0"><w:p><w:r><w:continuationSeparator/></w:r></w:p></w:footnote>'
for k in range(1,5): fn+=f'<w:footnote w:id="{k}"><w:p><w:pPr><w:spacing w:before="0" w:after="0" w:line="240" w:lineRule="auto"/><w:bidi/></w:pPr><w:r><w:rPr><w:vertAlign w:val="superscript"/><w:rtl/></w:rPr><w:footnoteRef/></w:r><w:r><w:rPr><w:sz w:val="20"/><w:szCs w:val="20"/><w:rtl/></w:rPr><w:t xml:space="preserve"> حاشية تجريبية رقم {k} تشرح ما ورد في المتن أعلاه.</w:t></w:r></w:p></w:footnote>'
part=Part(PackURI('/word/footnotes.xml'),'application/vnd.openxmlformats-officedocument.wordprocessingml.footnotes+xml',(fn+'</w:footnotes>').encode(),d.part.package); d.part.relate_to(part,'http://schemas.openxmlformats.org/officeDocument/2006/relationships/footnotes')
for k in range(12):
    p=par(d,text(45,k+60),jc='both')
    if k in(1,2,6,9): r=run(p,''); r._r.get_or_add_rPr().append(E('w:vertAlign',val='superscript')); r._r.append(E('w:footnoteReference',id={1:1,2:2,6:3,9:4}[k]))
d.save(O+'/footnotes.docx')
# 12) عمودان من اليمين، ثم مقطع متصل بعمود واحد
d=base(); par(d,'نشرة تجريبية',jc='center',b=True,size=20); s=d.sections[0]
s2=d.add_section(WD_SECTION.CONTINUOUS); [par(d,text(40,k+80),jc='both') for k in range(5)]; c=s2._sectPr.find(qn('w:cols')); c is not None and s2._sectPr.remove(c); s2._sectPr.append(E('w:cols',num=2,space=567)); s2._sectPr.append(E('w:bidi'))
s3=d.add_section(WD_SECTION.CONTINUOUS); c=s3._sectPr.find(qn('w:cols')); s3._sectPr.remove(c); s3._sectPr.append(E('w:cols',num=1,space=708)); par(d,'فقرة بعرض الصفحة بعد العمودين.',b=True); par(d,text(30,99)); d.save(O+'/columns.docx')
# 13) فواصل الصفحات المحفوظة من Word مع خط بديل: يجب أن تبقى الصفحات كما كانت
d=base('Simplified Arabic',14); n=0
for k in range(24):
    p=par(d,'',jc='both'); t=text(42,k+7).split(' ')
    if k in(6,12,18): run(p,' '.join(t[:20])+' '); r=run(p,''); r._r.append(E('w:lastRenderedPageBreak')); run(p,' '.join(t[20:]))
    else: run(p,' '.join(t))
d.save(O+'/hints_.docx')
zi=zipfile.ZipFile(O+'/hints_.docx'); zo=zipfile.ZipFile(O+'/hints.docx','w',zipfile.ZIP_DEFLATED)
for i in zi.namelist(): b=zi.read(i); zo.writestr(i,re.sub(rb'<Application>[^<]*<',b'<Application>Microsoft Office Word<',b) if i=='docProps/app.xml' else b)
zo.close(); zi.close(); os.remove(O+'/hints_.docx')
# 14) متفرقات: علامة مائية VML، رأس مختلف للأولى، حدود فقرات، جدول داخل جدول، نص عمودي، مربع اختيار، تغييرات متتبعة، خط مضمّن
d=base(compat=15); s=d.sections[0]; s.different_first_page_header_footer=True; hp=s.first_page_header.paragraphs[0]; run(hp,'رأس الصفحة الأولى فقط'); hp._p.get_or_add_pPr().append(E('w:bidi'))
wm=parse_xml(f'<w:r {nsdecls("w")} xmlns:v="urn:schemas-microsoft-com:vml" xmlns:o="urn:schemas-microsoft-com:office:office"><w:pict><v:shape id="wm" type="#_x0000_t136" style="position:absolute;margin-left:0;margin-top:0;width:400pt;height:100pt;rotation:315;z-index:-2;mso-position-horizontal:center;mso-position-horizontal-relative:margin;mso-position-vertical:center;mso-position-vertical-relative:margin" fillcolor="silver" stroked="f"><v:fill opacity=".5"/><v:textpath style="font-family:&quot;Arial&quot;;font-size:1pt" string="DRAFT"/></v:shape></w:pict></w:r>'); hp._p.append(wm)
p=par(d,'فقرة محاطة بإطار وخلفية'); b=E('w:pBdr'); [b.append(E('w:'+k,val='single',sz=12,space=4,color='2E75B6')) for k in('top','left','bottom','right')]; p._p.pPr.append(b); p._p.pPr.append(E('w:shd',val='clear',color='auto',fill='FFF2CC'))
p=par(d); run(p,'☐ لم يتم   '); run(p,'نص '); x=parse_xml(f'<w:ins {NSW} w:id="1" w:author="a"><w:r><w:rPr><w:rtl/></w:rPr><w:t>مضاف</w:t></w:r></w:ins>'); p._p.append(x); x=parse_xml(f'<w:del {NSW} w:id="2" w:author="a"><w:r><w:delText>محذوف</w:delText></w:r></w:del>'); p._p.append(x)
p=par(d); r=run(p,'حروف مضغوطة إلى ثمانين بالمئة'); r._r.rPr.append(E('w:w',val=80)); p=par(d); r=run(p,'حروف ممددة إلى مئة وخمسين'); r._r.rPr.append(E('w:w',val=150))
t=tbl(d,2,[4500,4500]); cell(t.cell(0,0),'خلية خارجية'); inner=tbl(d,2,[1500,1500]); [cell(inner.cell(a,b),f'داخلي {a+1}{b+1}',size=10) for a in range(2) for b in range(2)]; t.cell(0,1)._tc.insert(1,inner._tbl); cell(t.cell(0,1),''); cell(t.cell(1,0),'نص عمودي'); t.cell(1,0)._tc.tcPr.append(E('w:textDirection',val='btLr')); t.rows[1]._tr.get_or_add_trPr().append(E('w:trHeight',val=1700)); cell(t.cell(1,1),'أسفل الخلية',va='bottom')
par(d); p=par(d); run(p,'هذا بخط مضمّن في الملف باسم مجهول ABC 123',font='Embedded Test'); run(p,' وهذا بالخط العادي')
g=uuid.UUID('12345678-9ABC-4DEF-8123-456789ABCDEF'); raw=bytearray(open(sys.argv[2],'rb').read()); key=bytes.fromhex(g.hex)[::-1]
for i in range(32): raw[i]^=key[i%16]
ft=[r.target_part for r in d.part.rels.values() if r.reltype.endswith('/fontTable')]; fp=Part(PackURI('/word/fonts/font1.odttf'),'application/vnd.openxmlformats-officedocument.obfuscatedFont',bytes(raw),d.part.package)
if ft: f=ft[0]; rid=f.relate_to(fp,'http://schemas.openxmlformats.org/officeDocument/2006/relationships/font'); f._blob=f.blob.replace(b'</w:fonts>',f'<w:font w:name="Embedded Test"><w:embedRegular xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" r:id="{rid}" w:fontKey="{{{str(g).upper()}}}"/></w:font></w:fonts>'.encode())
[par(d,text(50,k+5),jc='both') for k in range(9)]; d.save(O+'/misc.docx')
# 15) إنجليزي بأنماط جداول Word، ومستند طويل
d=Document(); d.add_heading('Quarterly sample report',0); d.add_heading('Introduction',1); d.add_paragraph('This is an entirely invented report used to check headings, styles and tables. '*6)
for st in ['Light Grid Accent 1','Medium Shading 1 Accent 2','Light List Accent 3','Table Grid','Colorful Grid Accent 5']:
    d.add_heading(st,2); t=d.add_table(rows=4,cols=4); t.style=st
    for r in range(4):
        for c in range(4): t.cell(r,c).text=f'R{r}C{c}' if r and c else f'Head {r}{c}'
for st in ('List Bullet','List Number'): [d.add_paragraph(f'{st} item {k}',style=st) for k in range(3)]
d.add_paragraph('Quoted text here',style='Intense Quote'); d.save(O+'/english.docx')
d=base(); hf(d,'مستند طويل جدًا'); [par(d,('' if k%9 else 'عنوان فرعي ')+text(60+k%30,k+1),jc='both',b=k%9==0) for k in range(160)]; d.save(O+'/long.docx')
NS=nsdecls('w','wp','a','r','pic')
# 16) كما يكتبه Docx.fromSheets: صورة الصفحة خلف إطارات في أماكن ثابتة، صفحتان
d=Document(); b=d.element.body
for x in list(b): 
    if x.tag!=qn('w:sectPr'): b.remove(x)
s=d.sections[0]; s.page_width=Emu(11906*635); s.page_height=Emu(16838*635)
for m in ('left_margin','right_margin','top_margin','bottom_margin','header_distance','footer_distance'): setattr(s,m,0)
for x in d.styles.element.iter(qn('w:spacing')): x.set(qn('w:after'),'0'); x.set(qn('w:line'),'240')
for n in (1,2):
    p=d.add_paragraph(); r=p.add_run(); r.add_picture(pic(595,842,(90,90,90)),width=Emu(11906*635),height=Emu(16838*635)); inl=r._r.find('.//'+qn('wp:inline')); g=inl.find(qn('a:graphic'))
    a=parse_xml(f'<wp:anchor {NS} distT="0" distB="0" distL="0" distR="0" simplePos="0" relativeHeight="{n}" behindDoc="1" locked="1" layoutInCell="1" allowOverlap="1"><wp:simplePos x="0" y="0"/><wp:positionH relativeFrom="page"><wp:posOffset>0</wp:posOffset></wp:positionH><wp:positionV relativeFrom="page"><wp:posOffset>0</wp:posOffset></wp:positionV><wp:extent cx="{11906*635}" cy="{16838*635}"/><wp:effectExtent l="0" t="0" r="0" b="0"/><wp:wrapNone/><wp:docPr id="{n}" name="p"/><wp:cNvGraphicFramePr/></wp:anchor>'); a.append(g); inl.getparent().replace(inl,a)
    p._p.get_or_add_pPr().append(E('w:spacing',before=0,after=0,line=20,lineRule='exact'))
    for k in range(24):
        q=d.add_paragraph(); pp=q._p.get_or_add_pPr(); pp.append(E('w:framePr',w=4000,h=400,hRule='exact',wrap='around',vAnchor='page',hAnchor='page',x=800+(k%2)*5000,y=1200+(k//2)*1100)); pp.append(E('w:spacing',before=0,after=0,line=400,lineRule='exact')); pp.append(E('w:ind',left=0,right=0)); pp.append(E('w:jc',val='right')); run(q,f'خانة رقم {k+1} صفحة {n}',size=13,font='Simplified Arabic')
    if n==1: q=d.add_paragraph(); q._p.get_or_add_pPr().append(E('w:spacing',before=0,after=0)); q.add_run().add_break(WD_BREAK.PAGE)
d.save(O+'/khana.docx')
# 17) جدول عائم، مربع VML، خلايا مدموجة تعبر الصفحة، عنوان يلازم ما بعده، صف لا ينقسم
d=base(); par(d,text(30,1)); t=tbl(d,2,[1500,1500]); [cell(t.cell(a,c),f'عائم {a}{c}') for a in(0,1) for c in(0,1)]; t._tbl.tblPr.insert(1,E('w:tblpPr',leftFromText=180,rightFromText=180,vertAnchor='text',horzAnchor='margin',tblpXSpec='left',tblpY=200))
for k in range(2): par(d,text(60,k+4),jc='both')
v=parse_xml(f'<w:r {nsdecls("w")} xmlns:v="urn:schemas-microsoft-com:vml"><w:pict><v:rect style="position:absolute;margin-left:20pt;margin-top:10pt;width:150pt;height:50pt;z-index:5" fillcolor="#ffffcc" strokecolor="red" strokeweight="1.5pt"><v:textbox><w:txbxContent><w:p><w:pPr><w:bidi/></w:pPr><w:r><w:rPr><w:rtl/></w:rPr><w:t>مربع قديم VML</w:t></w:r></w:p></w:txbxContent></v:textbox></v:rect></w:pict></w:r>'); p=par(d,text(40,8)); p._p.append(v)
for k in range(5): par(d,text(45,k+14),jc='both')
p=par(d,'عنوان يجب ألا يبقى وحيدًا في آخر الصفحة',b=True,size=18); p._p.pPr.insert(0,E('w:keepNext'))
t=tbl(d,30,[2000,3500,3500]); a=t.cell(0,0).merge(t.cell(29,0)); cell(a,'عمود مدموج بطول الجدول')
for r in range(30):
    cell(t.cell(r,1),text(12,r)); cell(t.cell(r,2),str(r)); t.rows[r]._tr.get_or_add_trPr().append(E('w:cantSplit'))
d.save(O+'/edge.docx')
# 18) خلية أطول من صفحة، وفقرة أطول من صفحة، وكلمة طويلة بلا مسافات
d=base(); t=tbl(d,2,[4500,4500]); cell(t.cell(0,0),text(700,5)); cell(t.cell(0,1),'قصير'); cell(t.cell(1,0),'بعده'); par(d,text(900,9),jc='both'); par(d,'W'*300,bidi=False); p=par(d); p.add_run().add_picture(pic(),width=Cm(30),height=Cm(40)); par(d,'النهاية'); d.save(O+'/tall.docx')
# 19) صورة بصيغة لا يعرضها الهاتف: مكانها فارغ ويُبلَّغ عنها
d=base(); par(d,'صورة EMF ثم صورة سليمة'); p=par(d); p.add_run().add_picture(pic(),width=Cm(4),height=Cm(3)); p.add_run().add_picture(pic(100,100),width=Cm(4),height=Cm(3)); d.save(O+'/lost_.docx')
zi=zipfile.ZipFile(O+'/lost_.docx'); zo=zipfile.ZipFile(O+'/lost.docx','w',zipfile.ZIP_DEFLATED); [zo.writestr(n,b'\x01\x00\x00\x00'+bytes(200) if n.endswith('image1.png') else zi.read(n)) for n in zi.namelist()]; zo.close(); zi.close(); os.remove(O+'/lost_.docx')
