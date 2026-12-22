"""يولّد أوامر بكلام طبيعي من بنغازي (المنطقة الشرقية): تردد، مجاملات، أفعال مختلفة، ألقاب، تصليح وسط الكلام، ومهام كثيرة في جملة.
الاستعمال: python gen_natural.py N_SINGLE N_MULTI seed > natural.tsv
الأعمدة: id, النص, النوع, القناة, الشخص/التطبيق/المفتاح, نص الرسالة/on|off  — والمهام الكثيرة: MULTI و«النوع:الشخص» مفصولة بـ ;
"""
import random, sys

N1, N2, SEED = int(sys.argv[1]), int(sys.argv[2]), int(sys.argv[3])
R = random.Random(SEED)

MEN = ["عبدالعظيم", "عبودي", "وليد صميدة", "خالد الشريف", "خالد", "الحاج سالم", "أحمد الفيتوري", "محمد بكار", "حمودة",
       "عبدالسلام", "مفتاح بوزيد", "فرج العقوري", "عبدالله", "عبد الحميد", "ابوبكر الفيتوري"]
WOMEN = ["ماما", "سارة", "خالتي فاطمة", "سمية"]
FILL_PRE = ["", "", "", "امم ", "اممم ", "يعني ", "شوف ", "اسمع ", "يا خوي ", "باهي ", "طيب ", "لو سمحت ", "اه "]
FILL_POST = ["", "", "", " توا", " بسرعة", " الله يرضى عليك", " لو سمحت", " يا خوي"]
MSGS = ["نجي بعد شوية", "نتأخر ربع ساعة", "وصلت", "أنا في الطريق", "شن الجو عندكم", "باهي نتلاقوا بكرة", "كلمني لما تفضى",
        "جيب معاك الخبزة", "الاجتماع تأجل للخميس", "تصبح على خير", "مبروك ربي يتمم بخير", "خلاص نشوفك العشية",
        "وين راك", "الفلوس جاهزة", "نستناك قدام المصرف", "ما تنساش الورق", "نحنا في الحوش", "رد علي ضروري"]
CALL_V = ["اتصل ب{n}", "اتصل على {n}", "دق على {n}", "دقلي على {n}", "رن على {n}", "كلم {n}", "اتصللي ب{n}", "اطلبلي {n}",
          "عيطلي على {n}", "دير اتصال ب{n}"]
SEND_M = ["ابعت {ln} على الواتس قوله {m}", "ابعت {ln} قوله {m}", "قول {ln} {m}", "راسل {n} قوله {m}", "ابعث {ln} {m}",
          "ابعت رسالة {ln} {m}", "ابعتله {ln} واتساب {m}", "ابعت {ln} على الواتساب {m}", "خبر {n} إن {m}"]
SEND_W = ["ابعت {ln} على الواتس قولها {m}", "ابعت {ln} {m}", "قول {ln} {m}", "راسل {n} قولها {m}", "ابعث {ln} {m}", "ابعت رسالة {ln} {m}"]
SMS = ["ابعت مسج {ln} {m}", "ابعت رسالة نصية {ln} {m}", "ابعت {ln} مسج {m}"]
APPS = [("واتساب", "واتساب"), ("الواتساب", "واتساب"), ("يوتيوب", "يوتيوب"), ("اليوتيوب", "يوتيوب"), ("الكاميرا", "كاميرا"),
        ("فيسبوك", "فيسبوك"), ("تيليجرام", "تيليجرام"), ("الانستا", "انستا")]
OPEN_V = ["افتح {a}", "حللي {a}", "طلعلي {a}", "خش على {a}", "افتحلي {a}"]
TOG = [("الواي فاي", "WIFI"), ("الوايفاي", "WIFI"), ("البلوتوث", "BLUETOOTH"), ("الكشاف", "TORCH"), ("الفلاش", "TORCH"), ("البيانات", "DATA"), ("النت", "DATA")]
ON = ["ولع", "شعل", "شغل", "حل"]
OFF = ["طفي", "سكر", "قفل", "بطل"]
ALARM = ["صحيني الساعة {t}", "حطلي منبه الساعة {t}", "نوضني الساعة {t} الصبح", "ديرلي منبه الساعة {t}"]
TIMES = ["ستة", "سبعة", "ستة ونص", "خمسة ونص", "تمانية", "سبعة وربع"]

rows = []

def lam(n):
    """ل + الاسم: «لل» قبل «ال»"""
    return ("لل" + n[2:]) if n.startswith("ال") else ("ل" + n)

def single(i):
    """جملة وحدة: (النص، النوع، القناة، الهدف، الرسالة)"""
    k = R.random()
    if k < 0.30:
        n = R.choice(MEN + WOMEN)
        return R.choice(CALL_V).format(n=n, ln=lam(n)), "CALL", "-", n, "-"
    if k < 0.62:
        if R.random() < 0.25:
            n = R.choice(WOMEN); t = R.choice(SEND_W)
        else:
            n = R.choice(MEN); t = R.choice(SEND_M)
        m = R.choice(MSGS)
        ch = "WHATSAPP" if ("واتس" in t) else "-"
        return t.format(n=n, ln=lam(n), m=m), "SEND", ch, n, m
    if k < 0.70:
        n = R.choice(MEN + WOMEN); m = R.choice(MSGS)
        return R.choice(SMS).format(n=n, ln=lam(n), m=m), "SEND", "SMS", n, m
    if k < 0.80:
        a, want = R.choice(APPS)
        return R.choice(OPEN_V).format(a=a), "OPEN", "-", want, "-"
    if k < 0.93:
        name, t = R.choice(TOG); on = R.random() < 0.5
        return R.choice(ON if on else OFF) + " " + name, "TOGGLE", "-", t, "on" if on else "off"
    return R.choice(ALARM).format(t=R.choice(TIMES)), "ALARM", "-", "-", "-"

def natural(text, post=True):
    return (R.choice(FILL_PRE) + text + (R.choice(FILL_POST) if post else "")).strip()

for i in range(N1):
    text, ty, ch, who, m = single(i)
    # كمان: تصليح وسط الكلام «اتصل بعبودي لا لا قصدي بخالد»
    if ty == "CALL" and R.random() < 0.12:
        wrong = R.choice([x for x in MEN if x != who])
        text = R.choice(CALL_V).format(n=wrong, ln=lam(wrong)) + R.choice([" لا لا ", " لا قصدي ", " لا لا قصدي "]) + "ب" + who
    elif ty == "SEND" and ch != "SMS" and R.random() < 0.06:
        text = text + " " + R.choice(["لا لا", "لا قصدي"]) + " " + R.choice(["قوله", "قولها"]) + " " + R.choice(MSGS)
        continue  # تصليح نص الرسالة: صعب نحددوا المتوقع، نخليوه للمرحلة الجاية
    rows.append((f"n{i:04d}", natural(text, ty != "SEND"), ty, ch, who, m))

JOIN = [(" و", True), (" وبعدين ", False), (" ومن بعد ", False), (" وكمان ", False)]
for i in range(N2):
    k = R.choice([2, 2, 3, 3, 3, 4, 5, 6, 8, 10])
    parts, spec = [], []
    for j in range(k):
        text, ty, ch, who, m = single(j)
        if ty == "SEND" and "خبر" in text: continue
        if spec and (spec[-1] == "OPEN:واتساب" and ty in ("SEND", "CALL") or spec[-1] == "OPEN:تيليجرام" and ty == "SEND"):
            spec.pop()  # «افتح واتساب وابعت/واتصل …» = مهمة وحدة على الواتساب
        parts.append(text); spec.append(ty + (":" + who if ty in ("CALL", "SEND") else (":" + who if ty == "OPEN" and who in ("واتساب", "تيليجرام") else "")))
    s = parts[0]
    for p in parts[1:]:
        sep, glue = R.choice(JOIN)
        s += (sep + p) if glue else (sep + p)
    rows.append((f"m{i:04d}", natural(s, False), "MULTI", "-", ";".join(spec), "-"))

for r in rows:
    print("\t".join(r))
