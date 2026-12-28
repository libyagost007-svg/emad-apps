# 3.1.21 دمج المنسوخات (يُشغَّل من clip_test.py)
A, B, C = "الاسم: متجر المثال", "الهاتف: 0915550123", "العنوان: شارع النخيل"
for t in (C, "كلام آخر", B, A):
    copy(t)


def pick(t):
    st = kb.state()
    c = st.clip(t)
    if c:
        kb.tap(c["x"], c["y"])
        time.sleep(0.6)
    return bool(c)


def begin(t):
    ok = act(menu(t), "merge")
    return ok and kb.wait_state(lambda s: s.int("merge") == 1, 4)


def mbtn(n):
    p = kb.state().named_xy("merge_btn").get(n)
    if p:
        kb.tap(*p)
        time.sleep(0.8)
    return bool(p)


field()
if check("⋮ ثم «دمج مع غيره» يبدأ الاختيار والأول مختار", begin(A), kb.state().named_xy("clip_act")):
    pick(B)
    pick(C)
    check("ثلاثة مختارة بترتيب ضغطه", kb.state().int("merge") == 3, kb.state().int("merge"))
    check("ولم يُلصق شيء أثناء الاختيار", not text(), text())
    shot("merge")
    if check("زر ألصق", mbtn("paste")):
        check("تُلصق معا بترتيبه، كل نص في سطر", text() == kb.nfc("\n".join((A, B, C))), repr(text()))
        st = kb.state()
        check("والاختيار انتهى والنسخ باقية كلها", st.int("merge") is None and all(st.clip(t) for t in (A, B, C)), st.clips)
# ---- إلغاء اختيار واحد يعيد الترقيم، والفاصلة
field()
if check("دمج ثان", begin(C)):
    pick(B)
    pick(A)
    pick(B)
    check("الضغط مرة أخرى يخرجه", kb.state().int("merge") == 2, kb.state().int("merge"))
    mbtn("comma")
    shot("merge-comma")
    mbtn("paste")
    check("بالفاصلة وبترتيب ضغطه", text() == kb.nfc(C + "، " + A), repr(text()))
# ---- خانة من سطر واحد
field(LINE, "بحث")
if check("دمج في خانة سطر واحد", begin(A)):
    mbtn("line")
    pick(B)
    mbtn("paste")
    check("السطر يصير مسافة فلا تلتصق الكلمات", text() == kb.nfc(A + " " + B), repr(text()))
# ---- إلغاء، ونص واحد فقط
field()
if check("دمج ثم إلغاء", begin(A)):
    mbtn("paste")
    check("نص واحد لا يُدمج", not text() and kb.state().int("merge") == 1, text())
    mbtn("cancel")
    st = kb.state()
    check("إلغاء: ترجع الحافظة كما كانت", st.int("merge") is None and "trash" in st.named_xy("clip_tool") and st.named_xy("clip_menu"), st.raw[-300:])
    c = st.clip(A)
    kb.tap(c["x"], c["y"])
    time.sleep(0.8)
    check("والضغط على الصف يلصقه كالسابق", text() == A, text())
# ---- ما هو سري لا يدخل الدمج
copy("739184", "--ez secret true")
field()
if check("دمج بعد نسخ رمز سري", begin(A)):
    check("الرمز السري ليس بين ما يُدمج", not kb.state().clip("739184"), kb.state().clips)
    prefs({"clip_lock": True})
    field()
    st = panel()
    check("الحافظة مقفلة: لا دمج ولا نص", st.get("clip_locked") and st.int("merge") is None and not st.clips, st.clips)
    prefs({"clip_lock": None})
