# -*- coding: utf-8 -*-
"""The fonts chosen for the next version of Matn: key, name on screen, kind. Arabic keys = Google Fonts ids; 'estedad' comes from the app itself."""
AR=[('للنصوص الطويلة',[('amiri','أميري'),('noto-naskh-arabic','نوتو نسخ'),('scheherazade-new','شهرزاد'),('markazi-text','مركزي'),('mirza','ميرزا'),('harmattan','هرمتان'),('lateef','لطيف'),('alkalami','القلمي'),('ruwudu','رووُدو'),('parastoo','پرستو'),('katibeh','كاتبة'),('amiri-quran','أميري قرآن')]),
('عصري وبسيط',[('ibm-plex-sans-arabic','بلكس'),('cairo','القاهرة'),('almarai','المراعي'),('tajawal','تجوال'),('noto-sans-arabic','نوتو سانس'),('readex-pro','ريدكس'),('vazirmatn','وزيرمتن'),('mada','مدى'),('zain','زين'),('fustat','الفسطاط'),('beiruti','بيروتي'),('rubik','روبيك'),('estedad','استعداد'),('alexandria','الإسكندرية')]),
('كوفي وهندسي',[('noto-kufi-arabic','نوتو كوفي'),('reem-kufi','ريم كوفي'),('kufam','كوفام'),('changa','تشانجا'),('el-messiri','المسيري'),('qahiri','قاهري'),('handjet','هاندجت')]),
('رقعة ونستعليق ويد',[('aref-ruqaa','رقعة'),('gulzar','گلزار'),('noto-nastaliq-urdu','نوتو نستعليق'),('playpen-sans-arabic','بلاي بن'),('vibes','فايبز')]),
('عناوين بارزة',[('lalezar','لاله زار'),('rakkas','رقّاص'),('lemonada','ليمونادة'),('baloo-bhaijaan-2','بالو'),('marhey','مرحي'),('badeen-display','بادين'),('oi','أوي'),('blaka','بلاكا'),('blaka-hollow','بلاكا مفرّغ')]),
('عرض ثابت',[('cascadia-code','كاسكاديا'),('cascadia-mono','كاسكاديا مونو')])]
EN=[('رسمي بزوائد (Serif)','tinos caladea gelasio eb-garamond libre-baskerville libre-caslon-text playfair-display lora crimson-pro source-serif-4 bitter cormorant-garamond spectral roboto-slab alegreya old-standard-tt pt-serif zilla-slab bodoni-moda'),
('عصري (Sans)','arimo carlito roboto open-sans inter lato montserrat poppins raleway nunito work-sans source-sans-3 pt-sans fira-sans dm-sans manrope barlow josefin-sans quicksand league-spartan'),
('عناوين بارزة','oswald bebas-neue anton archivo-black abril-fatface alfa-slab-one cinzel unifrakturcook'),
('خط اليد','dancing-script great-vibes pacifico caveat sacramento allura parisienne satisfy kalam patrick-hand shadows-into-light'),
('عرض ثابت وآلة كاتبة','cousine courier-prime roboto-mono jetbrains-mono special-elite')]
SP={'eb-garamond':'EB Garamond','pt-serif':'PT Serif','pt-sans':'PT Sans','old-standard-tt':'Old Standard TT','dm-sans':'DM Sans','jetbrains-mono':'JetBrains Mono','unifrakturcook':'UnifrakturCook','shadows-into-light':'Shadows Into Light'}
EN=[(g,[(k,SP.get(k,k.replace('-',' ').title())) for k in v.split()]) for g,v in EN]
IN={'amiri','ibm-plex-sans-arabic','cairo','almarai','markazi-text','aref-ruqaa'}
PHOTO={'alexandria','baloo-bhaijaan-2','changa','estedad','harmattan','kufam','noto-kufi-arabic','lateef','lemonada','mada','el-messiri','mirza','noto-naskh-arabic','readex-pro','reem-kufi','rubik','scheherazade-new','tajawal','vazirmatn','zain'}
