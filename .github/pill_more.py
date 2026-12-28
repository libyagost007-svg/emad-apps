# بقية فحص 3.1.20 (يُشغَّل من pill_test.py): «شن يصير لو» لكل حالة. كل النصوص والأرقام مخترعة.
import otp_joint as J  # noqa: E402
import suite as S  # noqa: E402

S.ROOTED[0] = True
SRCH, NUMB, PHONE = 0x1 | NOSUG, 0x2, 0x3


def shows(t, sec=4):
    return bool(kb.wait_state(lambda s: pill(s) == ("clip_chip", kb.nfc(t)), sec))


def none(sec=1.5):
    time.sleep(sec)
    return pill() is None


def tap_pill():
    time.sleep(0.4)
    p = pill_xy()
    if p:
        kb.tap(*p)
        time.sleep(0.9)
    return bool(p)


# ---- يُلصق بلمسة ثم يختفي، ولا يرجع في أي خانة
for name, typ, want in (("بحث بلا اقتراحات", SRCH, NUM), ("رقم", NUMB, NUM.replace(" ", "")), ("هاتف", PHONE, NUM)):
    copy(NUM)
    field(typ, "خانة")
    if check("%s: المنسوخ قبل لمسه" % name, shows(NUM), pill()):
        shot("pill-%x" % typ)
        tap_pill()
        check("%s: لمسة واحدة تكتبه (%r)" % (name, text()), text() == want, text())
        check("%s: بعد استعماله يختفي" % name, none(0.8), pill())
        field(typ, "خانة")
        check("%s: ولا يرجع لما تنفتح الخانة من جديد" % name, none(), pill())
        field(0x1, "رسالة")
        check("%s: ولا في خانة عادية" % name, none(), pill())
# ---- × تسكّره، ولا يحل أقدم منه مكانه
copy("5550 0000 1111")
copy(NUM)
field(SRCH, "بحث")
st = kb.wait_state(lambda s: pill(s) and s.xy("clip_close"), 4)
if check("خانة البحث: آخر منسوخ فقط ومعه ×", st and pill(st) == ("clip_chip", NUM), pill()):
    time.sleep(0.4)
    kb.tap(*kb.state().xy("clip_close"))
    check("× تسكّره ولا تكتب شيئا", none(0.8) and not text(), "%r %r" % (pill(), text()))
    field(NUMB, "رقم")
    check("بعد × لا يطلع هو ولا الأقدم منه في خانة رقم", none(), pill())
# ---- نسخ واللوحة مفتوحة
field(SRCH, "بحث", "--es btn 'kilo7 5551'")
n = ui.find("desc:copy_now")
if check("زر النسخ في صفحة التجربة", n is not None):
    ui.tap_xy(*n.center)
    check("نسخ جديد واللوحة مفتوحة: يطلع حالا", shows("kilo7 5551"), pill())
# ---- الاقتراحات تقعد موقوفة في الخانة التي طلبت ذلك، والمنسوخ باق أثناء الكتابة
kb.type_text("مر")
time.sleep(0.8)
st = kb.state()
check("خانة بلا اقتراحات: لا كلمات مقترحة والمنسوخ باق", not st.sugs and pill(st) is not None, "%r %r" % (st.sugs, pill(st)))
field(0x1, "رسالة")
kb.type_text("مر")
st = kb.wait_state(lambda s: s.sugs, 4)
check("خانة عادية: الاقتراحات كما كانت ومعها المنسوخ", st and pill(st) is not None, repr(kb.state().sugs))
# ---- منسوخ بلا أرقام
copy("lima mike")
field(NUMB, "رقم")
check("كلام بلا أرقام: لا يطلع في خانة رقم", none(), pill())
field(SRCH, "بحث")
check("ويطلع في خانة البحث", shows("lima mike"), pill())
# ---- لقطة شاشة أحدث من المنسوخ
sh("pm grant ly.emad.midad android.permission.READ_MEDIA_IMAGES")
copy(NUM)
if check("لقطة شاشة جديدة", J.screenshot()):
    field(SRCH, "بحث")
    st = kb.wait_state(lambda s: (pill(s) or ("",))[0] == "pic_chip", 8)
    check("خانة البحث: الأحدث لقطة الشاشة", bool(st), pill())
    field(NUMB, "رقم")
    check("خانة رقم: لا صورة ولا أقدم منها", none(), pill())
    field(0x81, "كلمة المرور")
    check("كلمة المرور: لا صورة ولا نص", none(), pill())
# ---- رمز منسوخ عادي وستة مربعات
copy("481516")
sh("am force-stop ly.emad.otphost")
kb.reset()
sh("am start -W -n ly.emad.otphost/.CodeActivity")
time.sleep(1.5)
n = ui.find("desc:box1")
if check("ستة مربعات: المربع الأول", n is not None):
    ui.tap_xy(*n.center)
    if check("ستة مربعات: المنسوخ يطلع", shows("481516", 6), pill()):
        tap_pill()
        time.sleep(3)
        got = "".join((ui.edit_text(ui.find("desc:box%d" % i)) or "") for i in range(1, 7))
        check("ستة مربعات: الرمز يتوزع عليها", got == "481516", got)
# رقم طويل في مربع لا يفيض على الخانة التالية
copy(NUM)
sh("am force-stop ly.emad.otphost")
kb.reset()
sh("am start -W -n ly.emad.otphost/.CodeActivity")
time.sleep(1.5)
n = ui.find("desc:code")
if n is not None:
    ui.tap_xy(*n.center)
    if check("خانة رمز: المنسوخ يطلع", shows(NUM, 6), pill()):
        tap_pill()
        n = ui.find("desc:box1")
        ui.tap_xy(*n.center)
        time.sleep(1.5)
        check("رقم الحساب لا يفيض على الخانة التالية", not ui.edit_text(ui.find("desc:box1")), ui.edit_text(ui.find("desc:box1")))
# ---- الحافظة مقفولة، والخيار مطفي، وإعادة تشغيل اللوحة
copy(NUM)
field(SRCH, "بحث")
check("قبل القفل يطلع", shows(NUM), pill())
S.set_prefs({"clip_lock": True}, "lock")
field(SRCH, "بحث")
check("الحافظة مقفولة: لا يطلع في البحث", none(), pill())
field(NUMB, "رقم")
check("الحافظة مقفولة: لا يطلع في خانة رقم", none(), pill())
S.set_prefs({"clip_lock": None}, "unlock")
field(NUMB, "رقم")
check("بعد فك القفل وإعادة تشغيل اللوحة يطلع", shows(NUM), pill())
S.set_prefs({"clip_chip": False}, "off")
field(SRCH, "بحث")
check("المنسوخ في الشريط مطفي من الإعدادات: لا يطلع", none(), pill())
S.set_prefs({"clip_chip": None}, "on")
# ---- فوق قفل الشاشة
sh("svc power stayon false; locksettings set-pin 1357")
sh("input keyevent 26")
time.sleep(2)
sh("input keyevent 224")
time.sleep(2)
locked = "mShowingLockscreen=true" in sh("dumpsys window") or "showing=true" in sh("dumpsys window policy") or "isKeyguardShowing=true" in sh("dumpsys window")
field(SRCH, "بحث", "--ez over true")
if check("الشاشة مقفولة ولوحة المفاتيح فوقها", locked and ui.ime_shown(), "%s %s" % (locked, ui.ime_shown())):
    shot("over-lock")
    check("فوق قفل الشاشة: لا يطلع في خانة البحث كما كان", none(), pill())
    field(NUMB, "رقم", "--ez over true")
    check("فوق قفل الشاشة: ولا في خانة رقم", none(), pill())
sh("locksettings clear --old 1357; svc power stayon true; input keyevent 224; wm dismiss-keyguard")
