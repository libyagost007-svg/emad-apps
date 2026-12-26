# -*- coding: utf-8 -*-
"""Writes the font catalogue and its credits from the files themselves: python3 -W ignore lab/fonts.py (from the project folder; needs fonttools)"""
import sys,os;sys.dont_write_bytecode=True;sys.path.insert(0,'lab')
from fontset import *;from fontTools.ttLib import TTFont
SIX={'amiri':'amiri','ibm-plex-sans-arabic':'plex','cairo':'cairo','almarai':'almarai','markazi-text':'markazi','aref-ruqaa':'ruqaa'}
PF={'alexandria':'alexandria','baloo-bhaijaan-2':'baloo','changa':'changa','estedad':'estedad','harmattan':'harmattan','kufam':'kufam','noto-kufi-arabic':'kufi','lateef':'lateef','lemonada':'lemonada','mada':'mada','el-messiri':'messiri','mirza':'mirza','noto-naskh-arabic':'naskh','readex-pro':'readex','reem-kufi':'reemkufi','rubik':'rubik','scheherazade-new':'scheherazade','tajawal':'tajawal','vazirmatn':'vazir','zain':'zain'}
TWIN={'tinos':'Times New Roman','arimo':'Arial','carlito':'Calibri','caladea':'Cambria','gelasio':'Georgia','cousine':'Courier New'}
def where(k): return ('app/src/main/res/font/'+SIX[k],'') if k in SIX else ('paper/src/main/assets/f/'+PF[k],'f/'+PF[k]) if k in PF else ('app/src/main/assets/fonts/'+k,'fonts/'+k)
rows=[];credits=[];one=lambda s:' '.join((s or '').split())
for latin,G in ((0,AR),(1,EN)):
    for g,(_,F) in enumerate(G):
        for k,n in F:
            p,a=where(k);b=os.path.exists(p+'_b.ttf');t=TTFont(p+'.ttf');N=t['name'];en=one(N.getDebugName(16) or N.getDebugName(1)).replace(' Medium','');lic=one(N.getDebugName(13));c=t.getBestCmap()
            if not all(ord(x) in c for x in 'AZaz09%().,:'): print('no latin:',k,[x for x in 'AZaz09%().,:' if ord(x) not in c])
            assert latin or (all(ord(x) in c for x in 'ابتثجحخدذرزسشصضطظعغفقكلمنهويةىءأإآؤئ')),k
            rows.append(f'        Family("{SIX.get(k,k)}", "{n}", "{en}", {"true" if latin else "false"}, {g}, "{a}", {"true" if b else "false"}'+(f', "{TWIN[k]}"' if k in TWIN else '')+'),')
            credits.append(f'{en}\n{one(N.getDebugName(0))}\nLicence: '+('Apache License 2.0' if 'Apache' in lic else 'SIL Open Font License 1.1'))
open('app/src/main/kotlin/ly/emad/matn/fonts/Catalog.kt','w',encoding='utf-8').write('''package ly.emad.matn.fonts

import ly.emad.matn.model.Face

/** عائلة خط داخل التطبيق. [path] ملفها في assets بلا لاحقة، وفارغ للخطوط الستة الأولى التي تأتي من res. [twin] خط Word الذي له عرض الحروف نفسه. */
class Family(code: String, val arabicName: String, val englishName: String, val latin: Boolean, val group: Int, val path: String, val bold: Boolean, val twin: String? = null) { val face = Face.of(code)!! }

/** يكتبه lab/fonts.py من الملفات نفسها، فلا يُعدَّل باليد. */
object Catalog {
    val all = listOf(
'''+'\n'.join(rows)+'''
    )
    private val byFace = all.associateBy { it.face }
    fun of(f: Face) = byFace[f]
    val arabic = all.filter { !it.latin }; val latin = all.filter { it.latin }
}
''')
open('paper/src/main/assets/licenses/fonts.txt','w',encoding='utf-8').write('Fonts\n\n'+'\n\n'.join(credits)+'\n');print(len(rows),[r for r in rows if 'false, "' in r or r.count('"')<8][:3])
