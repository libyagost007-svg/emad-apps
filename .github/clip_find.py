# 3.1.21 بحث الحافظة (يُشغَّل من clip_test.py)
def finding(sec=4):
    return kb.wait_state(lambda s: s.get("find"), sec)


def results(st=None):
    return [v.split(" ", 2)[2] for v in (st or kb.state()).all("find_r")]


def open_find():
    st = panel()
    t = st.named_xy("clip_tool").get("search")
    if not t:
        return None
    kb.tap(*t)
    r = finding()
    time.sleep(0.5)
    return r


LONG = " ".join(["فقرة طويلة من تقرير"] * 60) + " عنوان المخزن شارع النخيل"
for t in ("إيصال الكهرباء لشهر نوفمبر", "+218 91 555 0123", LONG, "حساب المورد الجديد", "موعد الصيانة يوم الأحد", "كشف الحساب القديم", "سلام"):
    copy(t)
field()
st = panel()
shot("clip-panel")
check("زر البحث في الشريط السفلي للحافظة", "search" in st.named_xy("clip_tool"), st.named_xy("clip_tool"))
if check("البحث يفتح والحروف ترجع", open_find() and kb.state().panel == "keyboard", kb.state().panel):
    st = kb.state()
    check("قبل الكتابة يظهر كل المنسوخ، الأحدث أولا", st.int("find_count") == 7 and results(st)[:1] == ["سلام"], results(st))
    kb.type_text("حسا")
    kb.wait_state(lambda s: s.get("find_q") == "حسا", 5)
    time.sleep(0.5)
    r = results()
    check("أول الكلمة: الكلمة التي تبدأ به قبل التي هو في وسطها", r == ["حساب المورد الجديد", "كشف الحساب القديم"], r)
    shot("find-word")
    check("الكتابة في البحث لا تصل إلى خانة التطبيق", not text(), text())
    check("الشريط يفسح للنتائج", not kb.state().get("clip_chip"), pill())
    v = kb.state().all("find_r")[1].split(" ", 2)
    kb.tap(int(v[0]), int(v[1]))
    time.sleep(1)
    check("الضغط على النتيجة يلصقها كاملة", text() == "كشف الحساب القديم", text())
    check("وينتهي البحث وترجع الحروف", not kb.state().get("find") and kb.state().panel == "keyboard" and kb.state().get("bar_box"), kb.state().panel)
    st = panel()
    check("والمنسوخ الأصلي باق في الحافظة", st.clip("كشف الحساب القديم"), st.clips)
kb.tap(*kb.state().xy("clip_back"))
time.sleep(0.5)
# ---- الأرقام مهما كُتبت
if check("البحث يفتح مرة أخرى", open_find()):
    for c in "0915":
        kb.press(c)
    kb.wait_state(lambda s: s.get("find_q") == "0915", 4)
    time.sleep(0.4)
    check("0915 يجد ‎+218 91 555 0123", results() == ["+218 91 555 0123"], results())
    shot("find-number")
    for _ in range(4):
        kb.press("حذف") if kb.by_name(kb.keys(), "حذف") else sh("true")
    time.sleep(0.5)
    print("   after delete:", kb.state().get("find_q"), flush=True)
    kb.tap(*kb.state().xy("find_close"))
    st = kb.wait_state(lambda s: s.panel == "clipboard", 4)
    check("✕ ترجع إلى الحافظة", st and not st.get("find"), kb.state().panel)
if check("البحث في نص طويل", open_find()):
    kb.type_text("النخ")
    time.sleep(0.8)
    check("النص الطويل يوجد من كلمة في آخره", len(results()) == 1 and kb.state().int("find_count") == 1, results())
    shot("find-long")
    kb.type_text("ظظظ")
    time.sleep(0.6)
    st = kb.state()
    check("بلا نتيجة: سطر يقول ذلك", st.int("find_count") == 0 and "لا يوجد" in (st.get("find_hint") or ""), st.get("find_hint"))
    shot("find-none")
field()
check("خانة جديدة تنهي البحث", not kb.state().get("find"), "")
# ---- ما نُسخ على أنه سري لا يظهر في البحث، ولا ما في المحفوظات (مخزن آخر)
copy("739184", "--ez secret true")
field()
if check("البحث بعد نسخ رمز سري", open_find()):
    kb.press("7")
    time.sleep(0.8)
    check("الرمز السري لا يظهر في البحث", kb.state().int("find_count") == 0, results())
# ---- خانة كلمة مرور
field(PASS, "كلمة المرور")
if check("خانة كلمة مرور: البحث يفتح بضغطه", open_find()):
    kb.type_text("موعد")
    time.sleep(0.7)
    check("ولا يُكتب شيء في كلمة المرور قبل اختياره", not (text() or "").strip("•"), text())
# ---- القفل
prefs({"clip_lock": True})
field()
st = panel()
check("الحافظة مقفلة: لا زر بحث ولا نص", st.get("clip_locked") and "search" not in st.named_xy("clip_tool") and not st.clips, st.named_xy("clip_tool"))
shot("find-locked")
prefs({"clip_lock": None})
# ---- خيار التفعيل والإلغاء
prefs({"clip_search": False})
field()
st = panel()
check("البحث ملغى من الإعدادات: الحافظة بلا زر بحث", "search" not in st.named_xy("clip_tool") and "add" in st.named_xy("clip_tool") and st.clips, st.named_xy("clip_tool"))
shot("find-off")
prefs({"clip_search": None})
field()
check("ثم مفعّل: الزر يرجع", "search" in panel().named_xy("clip_tool"), "")
# ---- المفتاح في صفحة الإعدادات نفسها: يُحفظ ويُطبَّق
import suite as S
S.open_page("clipboard")
n = S.find_scrolling("~زر البحث", 8)
if check("صفحة «الحافظة»: مفتاح البحث موجود", n is not None):
    sh("input swipe 540 1050 540 550 600")
    time.sleep(1.2)
    shot("settings-search")
    n = S.find_scrolling("~زر البحث", 3)
    ui.tap_xy(*n.center)
    time.sleep(1)
    S.press_save()
    time.sleep(1.5)
    check("إلغاؤه من الصفحة يُحفظ", S.prefs().get("clip_search") is False, S.prefs().get("clip_search"))
    field()
    check("ويطبَّق على الحافظة", "search" not in panel().named_xy("clip_tool"), kb.state().named_xy("clip_tool"))
# ---- أرقامه المحفوظة في «المحفوظات» لا يصل إليها البحث
prefs({"clip_search": None})
sh("locksettings set-pin 1357")
sh("am start -W -n ly.emad.midad/.app.MainActivity")
time.sleep(1.5)
ui.tap("desc:المحفوظات", scrolls=4)
time.sleep(2.2)
n = ui.find_any(["Use PIN", "استخدام رقم التعريف الشخصي", "استخدام رقم PIN"], ui.dump())[1]
if n:
    ui.tap_xy(*n.center)
    time.sleep(1.2)
sh("input text 1357")
time.sleep(0.4)
sh("input keyevent 66")
time.sleep(1.8)
ui.tap("desc:إضافة رقم")
n = ui.wait("desc:رقم الهاتف", 8)
if check("إضافة رقم مخترع في «المحفوظات»", n):
    ui.tap_xy(*n.center)
    time.sleep(0.7)
    ui.text_input("0945550177")
    time.sleep(0.5)
    if ui.ime_shown():
        sh("input keyevent 4")
        time.sleep(0.6)
    ui.tap("desc:حفظ الرقم")
    time.sleep(1.2)
    check("الرقم محفوظ", ui.find("~094") is not None, ui.dump()[-600:])
    field()
    if open_find():
        for c in "0945":
            kb.press(c)
        time.sleep(0.8)
        check("البحث لا يصل إلى «المحفوظات»", kb.state().int("find_count") == 0, results())
sh("locksettings clear --old 1357")
