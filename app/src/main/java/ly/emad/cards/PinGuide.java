package ly.emad.cards;

/**
 * دليل رسمي موثّق لطرق الحصول على الرقم السري لخدمة الرسائل القصيرة وتذكيره/استعادته
 * لكل مصرف، دون تخمين أي كود غير منشور رسميًا.
 */
final class PinGuide {

    static final class Profile {
        final boolean masarat;      // يدعم: رقم العقد للتفعيل، 1 للتحقق، P*12*N لتغيير الرقم السري
        final boolean wahdaDirect;  // يدعم أيضًا: الرقم الوطني*رقم الحساب إلى 10110 (مصرف الوحدة)
        final boolean nuranCheck;   // يدعم: NUB4 <رقم الحساب> إلى 20002 (مصرف النوران)
        final String getGuide;      // شرح الحصول على الرقم السري أول مرة
        final String forgotGuide;   // شرح نسيان الرقم السري / التذكير الرسمي
        final String hotline;       // رقم خدمة العملاء الرسمي
        final String hotlineLabel;  // وصف رقم خدمة العملاء
        final String extraUrl;      // رابط دعم رسمي إضافي إن وُجد (مثل واتساب وابس)
        final String extraLabel;

        Profile(boolean masarat, boolean wahdaDirect, boolean nuranCheck,
                String getGuide, String forgotGuide,
                String hotline, String hotlineLabel,
                String extraUrl, String extraLabel) {
            this.masarat = masarat;
            this.wahdaDirect = wahdaDirect;
            this.nuranCheck = nuranCheck;
            this.getGuide = getGuide;
            this.forgotGuide = forgotGuide;
            this.hotline = hotline;
            this.hotlineLabel = hotlineLabel;
            this.extraUrl = extraUrl;
            this.extraLabel = extraLabel;
        }
    }

    private PinGuide() {}

    /**
     * إعلان رسمي: تغيير كلمة سر الرسائل بإرسال «القديم*12*الجديد» إلى رقم خدمة المصرف،
     * لتطبيقات: الصحاري موبايل، الوحدة موبايل، مصرفي بلس، موبي مال، موبي ناب.
     */
    static boolean canChangePin(String bankId) {
        return "sahara".equals(bankId) || "wahda".equals(bankId) || "jumhouria".equals(bankId)
                || "ncb".equals(bankId) || "nab".equals(bankId);
    }

    static Profile of(String bankId) {
        if (bankId == null) bankId = "";
        return Lang.en ? ofEn(bankId) : ofAr(bankId);
    }

    private static final String MASARAT = "0900300900";

    private static Profile contractEn(String bank, String app, String number, String forgotExtra) {
        return new Profile(true, false, false,
                "To get the SMS service PIN (" + app + ") at " + bank + ":\n"
                        + "1) Fill in the subscription form at your branch and receive your contract number.\n"
                        + "2) Send the contract number by SMS to " + number + "; your PIN arrives by SMS.\n\n"
                        + "The app can send the contract number to " + number + " and show your PIN here as soon as it arrives.",
                bank + " / Masarat do not provide an SMS code to recover a forgotten PIN.\n\n"
                        + forgotExtra
                        + "• Otherwise, visit your branch with proof of identity, or call Masarat support on 0900300900.",
                MASARAT, "Call Masarat support (0900300900)", null, null);
    }

    private static Profile ofEn(String bankId) {
        switch (bankId) {
            case "jumhouria":
                return contractEn("Jumhouria Bank", "Masrafy Plus", "16016",
                        "• If you use the «Masrafy Plus» app, you can reset the SMS code from inside the app.\n");
            case "ncb":
                return contractEn("National Commercial Bank", "MobiMal", "19019", "");
            case "nab":
                return contractEn("North Africa Bank", "MobiNab", "16016", "");
            case "sahara":
                return contractEn("Sahara Bank", "Sahara Mobile", "15005", "");
            case "seraj":
                return contractEn("Al Seraj Islamic Bank", "Al Seraj Mobile", "33333", "");
            case "wahda":
                return new Profile(true, true, false,
                        "To get the SMS service PIN at Wahda Bank (per the bank's official notice):\n"
                                + "1) Send «NationalID*AccountNumber» to 10110.\n"
                                + "2) Your service PIN arrives by SMS.\n"
                                + "3) Then send PIN*service, e.g. 1234*3 for your balance.\n\n"
                                + "Not subscribed? Visit the nearest Wahda Bank branch to subscribe.",
                        "Wahda Bank does not provide an SMS code to recover a forgotten PIN.\n\n"
                                + "• Visit the nearest Wahda Bank branch with proof of identity, or call customer service on 1535 (or Masarat support 0900300900).\n"
                                + "• If you never activated the service, activate it with your national ID and account number to 10110.",
                        "1535", "Call Wahda Bank customer service (1535)", null, null);
            case "bcd":
                return new Profile(false, false, false,
                        "At the Bank of Commerce & Development (mobile banking 18787):\n"
                                + "• Your 4-digit PIN is issued and sent to you by SMS when you subscribe to mobile banking at the branch.\n"
                                + "• For subscription or activation, call customer service on 1595 or visit your branch.",
                        "BCD allows re-sending the mobile banking (18787) PIN, but has not published an official SMS code for it.\n\n"
                                + "• To request it again, call customer service on 1595, contact «Wabs» on WhatsApp (0940858888), or visit your branch.",
                        "1595", "Call BCD customer service (1595)",
                        "https://wa.me/218940858888", "Contact Wabs on WhatsApp (0940858888)");
            case "nuran":
                return new Profile(false, false, true,
                        "At Nuran Bank (SMS service 20002):\n"
                                + "• SMS service subscription is automatic when you open your account; official 20002 inquiries use your account number, not an SMS PIN.\n"
                                + "• You can check your registered details by sending «NUB4 AccountNumber» to 20002.",
                        "• For the «Nuran Mobile» app: open the app → Sign in → «Forgot password» → enter your customer ID (last 8 digits of your account from the left), provided your details are up to date and your phone is linked to your national ID.\n"
                                + "• To change your phone number or fix activation, visit the nearest Nuran Bank branch.",
                        null, null, null, null);
            case "aman":
                return new Profile(false, false, false,
                        "At Aman Bank (SMS service 14000):\n"
                                + "• The service is available for numbers linked to a current account; the PIN is sent when you subscribe at the branch.\n"
                                + "• If the PIN message does not arrive, check your account balance and ask branch staff or customer care.",
                        "Aman Bank does not provide an SMS code to remind or recover the 14000 service PIN.\n\n"
                                + "• Visit your branch or call Aman Bank customer service on 0925982147.",
                        "0925982147", "Call Aman Bank customer service (0925982147)", null, null);
            case "yaqeen":
                return new Profile(false, false, false,
                        "At Yaqeen Bank (SMS service 19919):\n"
                                + "• Subscribe to the SMS service at any Yaqeen Bank branch or by calling customer service on 0213660890.",
                        "Yaqeen Bank does not provide an SMS code to recover your PIN.\n\n"
                                + "• Visit the nearest branch or call Yaqeen Bank customer service on 0213660890.",
                        "0213660890", "Call Yaqeen Bank customer service (0213660890)", null, null);
            case "waha":
                return new Profile(false, false, false,
                        "At Al Waha Bank:\n"
                                + "• Register and get your sign-in code through the «Waha Pay» app by entering your account number and national ID and confirming with the code sent to your registered phone.",
                        "If you forget your password at Al Waha Bank:\n"
                                + "• Use «Forgot password» on the «Waha Pay» sign-in screen.\n"
                                + "• Or contact «Al Waha Connect» on 0900501501.",
                        "0900501501", "Call Al Waha Connect (0900501501)", null, null);
            case "lib":
                return new Profile(false, false, false,
                        "At Libyan Islamic Bank:\n"
                                + "• Subscribe to the SMS service and the «LiBank Mobile» app by visiting your branch and filling in the subscription form.",
                        "No SMS code has been published to recover the PIN at Libyan Islamic Bank.\n\n"
                                + "• Visit the nearest branch with proof of identity or call customer service on 1540.",
                        "1540", "Call customer service (1540)", null, null);
            default:
                return new Profile(false, false, false,
                        "How to get a PIN differs between banks (usually by sending your contract number to the service number after subscribing at the branch).",
                        "If you forgot your SMS service PIN and your bank has not published a reminder code, visit your branch with proof of identity or contact the bank's customer service.",
                        null, null, null, null);
        }
    }

    private static Profile ofAr(String bankId) {
        switch (bankId) {
            case "jumhouria":
                return new Profile(true, false, false,
                        "للحصول على الرقم السري لخدمة الرسائل (مصرفي بلس) في مصرف الجمهورية:\n"
                                + "١) عبّئ نموذج الاشتراك في فرعك المصرفي واستلم عقد الاشتراك.\n"
                                + "٢) بعد وصول رسالة الترحيب، أرسل «رقم العقد» المطبوع على النموذج إلى الرقم 16016 ليصلك الرقم السري برسالة نصية.\n\n"
                                + "يمكن للتطبيق إرسال رقم العقد إلى 16016 وعرض الرقم السري هنا فور وصوله.",
                        "لا يوفر مصرف الجمهورية / مسارات كود رسالة نصية لاسترجاع رقم سري منسي.\n\n"
                                + "• إذا كنت تستخدم تطبيق «مصرفي بلس»: يمكنك إعادة تعيين رمز الرسائل القصيرة مباشرة من داخل التطبيق.\n"
                                + "• وإلا يُرجى مراجعة فرعك المصرفي مصحوبًا بإثبات الهوية لاستعادة الرقم السري، أو التواصل مع دعم مسارات على 0900300900.\n"
                                + "",
                        "0900300900", "الاتصال بدعم مسارات (0900300900)", null, null);

            case "ncb":
                return new Profile(true, false, false,
                        "للحصول على الرقم السري لخدمة موبي مال والرسائل في المصرف التجاري الوطني:\n"
                                + "١) عبّئ نموذج الاشتراك في فرعك المصرفي واستلم رقم عقد الخدمات الإلكترونية.\n"
                                + "٢) أرسل «رقم العقد» في رسالة نصية إلى الرقم 19019 ليصلك الرقم السري.\n\n"
                                + "يمكن للتطبيق إرسال رقم العقد إلى 19019 وعرض الرقم السري هنا فور وصوله.",
                        "لا يوفر المصرف التجاري الوطني / مسارات كود رسالة نصية لاسترجاع رقم سري منسي.\n\n"
                                + "• عند نسيان الرقم السري، يُرجى مراجعة فرعك المصرفي بإثبات الهوية لتزويدك بالرقم السري أو إعادة تعيينه.\n"
                                + "• للاستفسار يمكنك الاتصال بدعم موبي مال / مسارات على 0900300900.\n"
                                + "",
                        "0900300900", "الاتصال بدعم مسارات (0900300900)", null, null);

            case "wahda":
                return new Profile(true, true, false,
                        "للحصول على الرقم السري لخدمة الرسائل في مصرف الوحدة (حسب منشور المصرف الرسمي):\n"
                                + "١) أرسل «الرقم الوطني*رقم الحساب» إلى 10110.\n"
                                + "٢) يصلك الرقم السري الخاص بالخدمة في رسالة نصية.\n"
                                + "٣) بعدها: الرقم السري*الخدمة المطلوبة، مثل 1234*3 للرصيد.\n\n"
                                + "غير مشترك بالخدمة؟ زر أقرب فرع لمصرف الوحدة لاستكمال الاشتراك.",
                        "لا يوفر مصرف الوحدة كود رسالة نصية لتذكير رقم سري منسي.\n\n"
                                + "• عند نسيان الرقم السري، يُرجى مراجعة أقرب فرع لمصرف الوحدة مصحوبًا بإثبات الهوية، أو الاتصال بمركز خدمة العملاء على 1535 (أو دعم مسارات 0900300900).\n"
                                + "• إذا لم تكن قد فعّلت الخدمة من قبل، فعّلها بالرقم الوطني ورقم الحساب إلى 10110.",
                        "1535", "الاتصال بخدمة عملاء مصرف الوحدة (1535)", null, null);

            case "nab":
                return new Profile(true, false, false,
                        "للحصول على الرقم السري لخدمة الرسائل (موبي ناب) في مصرف شمال أفريقيا:\n"
                                + "١) اشترك في الخدمة عبر فرعك المصرفي واستلم رقم العقد.\n"
                                + "٢) بعد وصول رسالة التفعيل، أرسل «رقم العقد» إلى الرقم 16016 ليصلك الرقم السري برسالة نصية.\n\n"
                                + "يمكن للتطبيق إرسال رقم العقد إلى 16016 وعرض الرقم السري هنا فور وصوله.",
                        "لا يوفر مصرف شمال أفريقيا / مسارات كود رسالة نصية لتذكير رقم سري منسي.\n\n"
                                + "• عند نسيان الرقم السري لخدمة 16016، يُرجى مراجعة فرعك المصرفي بإثبات الهوية أو التواصل مع دعم مسارات على 0900300900.\n"
                                + "",
                        "0900300900", "الاتصال بدعم مسارات (0900300900)", null, null);

            case "bcd":
                return new Profile(false, false, false,
                        "في مصرف التجارة والتنمية (خدمة المصرف النقال 18787):\n"
                                + "• يصدر الرقم السري الشخصي (مكوّن من 4 خانات) ويُرسل إليك في رسالة نصية عند الاشتراك في خدمة المصرف النقال بالفرع.\n"
                                + "• للاستفسار عن الاشتراك أو تفعيل الخدمة، تواصل مع مركز خدمة الزبائن على 1595 أو راجع أقرب فرع.",
                        "يتيح مصرف التجارة والتنمية إعادة طلب إرسال الرقم السري الخاص بالمصرف النقال (18787)، لكنه لم ينشر كود SMS رسميًا لتنفيذ إعادة الإرسال.\n\n"
                                + "• لطلب إعادة إرسال الرقم السري، اتصل بمركز خدمة الزبائن على 1595، أو تواصل عبر خدمة «وابس» على واتساب (0940858888)، أو راجع فرعك المصرفي.",
                        "1595", "الاتصال بخدمة زبائن BCD (1595)",
                        "https://wa.me/218940858888", "التواصل عبر واتساب وابس (0940858888)");

            case "sahara":
                return new Profile(true, false, false,
                        "للحصول على الرقم السري لخدمة الصحارى موبايل والرسائل في مصرف الصحارى:\n"
                                + "١) قم بزيارة فرعك المصرفي واملأ نموذج الاشتراك في خدمة صحارى موبايل.\n"
                                + "٢) أرسل «رقم العقد» في رسالة نصية إلى الرقم 15005 ليصلك الرقم السري.\n\n"
                                + "يمكن للتطبيق إرسال رقم العقد إلى 15005 وعرض الرقم السري هنا فور وصوله.",
                        "لا يوفر مصرف الصحارى / مسارات كود رسالة نصية لتذكير رقم سري منسي.\n\n"
                                + "• عند نسيان الرقم السري، يُرجى مراجعة فرعك المصرفي مصحوبًا بإثبات الهوية، أو الاتصال بدعم مسارات على 0900300900.\n"
                                + "",
                        "0900300900", "الاتصال بدعم مسارات (0900300900)", null, null);

            case "seraj":
                return new Profile(true, false, false,
                        "للحصول على الرقم السري لخدمة السراج موبايل والرسائل في مصرف السراج الإسلامي:\n"
                                + "١) توجه إلى فرع المصرف بإثبات الهوية واملأ طلب الاشتراك واستلم عقد الاشتراك.\n"
                                + "٢) أرسل «رقم العقد» المطبوع إلى الرقم 33333 ليصلك الرقم السري برسالة نصية.\n\n"
                                + "يمكن للتطبيق إرسال رقم العقد إلى 33333 وعرض الرقم السري هنا فور وصوله.",
                        "لا يوفر مصرف السراج الإسلامي / مسارات كود رسالة نصية لتذكير رقم سري منسي.\n\n"
                                + "• عند نسيان الرقم السري، يُرجى مراجعة فرعك المصرفي مصحوبًا بإثبات الهوية، أو الاتصال بدعم مسارات على 0900300900.\n"
                                + "",
                        "0900300900", "الاتصال بدعم مسارات (0900300900)", null, null);

            case "nuran":
                return new Profile(false, false, true,
                        "في مصرف النوران (خدمة الرسائل 20002):\n"
                                + "• الاشتراك في خدمة الرسائل النصية يكون تلقائيًا عند فتح الحساب في الفرع، ولا تعتمد استعلامات 20002 الرسمية على رقم سري للرسائل بل على رقم الحساب.\n"
                                + "• يمكنك الاستعلام عن بياناتك المسجّلة بالمنظومة بإرسال «NUB4 رقم الحساب» إلى 20002.",
                        "• لخدمة تطبيق «النوران موبايل»: افتح التطبيق ← تسجيل الدخول ← «نسيت كلمة السر» ← أدخل معرف الزبون (آخر 8 أرقام من حسابك من اليسار)، بشرط أن تكون بياناتك محدّثة ورقم الهاتف مربوطًا بالرقم الوطني.\n"
                                + "• لتعديل رقم الهاتف أو أي مشكلة في التفعيل، يُرجى زيارة أقرب فرع لمصرف النوران.",
                        null, null, null, null);

            case "aman":
                return new Profile(false, false, false,
                        "في مصرف الأمان (خدمة الرسائل 14000):\n"
                                + "• تُتاح الخدمة للأرقام المرتبطة بالحساب الجاري ويُرسل الرقم السري عند الاشتراك عبر الفرع.\n"
                                + "• إذا لم تصلك رسالة الرقم السري، يُرجى التأكد من رصيد الحساب ومراجعة موظفي الفرع أو التواصل مع رعاية العملاء.",
                        "لا يوفر مصرف الأمان كود رسالة نصية لتذكير أو استعادة الرقم السري لخدمة 14000.\n\n"
                                + "• عند نسيان الرقم السري، يُرجى مراجعة فرعك المصرفي أو التواصل مع خدمة عملاء مصرف الأمان على 0925982147.",
                        "0925982147", "الاتصال بخدمة عملاء مصرف الأمان (0925982147)", null, null);

            case "yaqeen":
                return new Profile(false, false, false,
                        "في مصرف اليقين (خدمة الرسائل 19919):\n"
                                + "• يتم الاشتراك في خدمة الرسائل النصية عبر زيارة أحد فروع مصرف اليقين أو الاتصال بخدمة العملاء على 0213660890.",
                        "لا يوفر مصرف اليقين كود رسالة نصية لتذكير الرقم السري.\n\n"
                                + "• لاستعادة الرقم السري أو المساعدة في الخدمة، يُرجى مراجعة أقرب فرع أو الاتصال بخدمة عملاء مصرف اليقين على 0213660890.",
                        "0213660890", "الاتصال بخدمة عملاء مصرف اليقين (0213660890)", null, null);

            case "waha":
                return new Profile(false, false, false,
                        "في مصرف الواحة:\n"
                                + "• يتم التسجيل والحصول على رمز الدخول عبر تطبيق «واحة باي» (Waha Pay) بإدخال رقم حسابك والرقم الوطني وتأكيد الهوية عبر الرمز المرسل لهاتفك المعتمد.",
                        "عند نسيان كلمة المرور في مصرف الواحة:\n"
                                + "• استخدم خيار «نسيت كلمة المرور» مباشرة من واجهة تسجيل الدخول في تطبيق «واحة باي».\n"
                                + "• أو تواصل مع مركز خدمات العملاء «الواحة كونكت» على 0900501501.",
                        "0900501501", "الاتصال بالواحة كونكت (0900501501)", null, null);

            case "lib":
                return new Profile(false, false, false,
                        "في المصرف الإسلامي الليبي:\n"
                                + "• يتم الاشتراك في خدمة الرسائل النصية وتطبيق «ليبانك موبايل» عبر زيارة فرعك المصرفي وتعبئة نموذج الاشتراك.",
                        "لا يوجد كود رسالة نصية منشور لاستعادة الرقم السري في المصرف الإسلامي الليبي.\n\n"
                                + "• عند نسيان الرقم السري، يُرجى مراجعة أقرب فرع مصحوبًا بإثبات الهوية أو الاتصال بمركز خدمة العملاء على 1540.",
                        "1540", "الاتصال بخدمة العملاء (1540)", null, null);

            default:
                return new Profile(false, false, false,
                        "تختلف طريقة الحصول على الرقم السري من مصرف لآخر (غالبًا عبر إرسال رقم العقد لرقم الخدمة بعد الاشتراك في الفرع).\n\n"
                                + "إذا أعطاك مصرفك كود تفعيل محددًا، يمكنك إرساله عبر خيار «إرسال كود مخصص للمصرف».",
                        "إذا نسيت الرقم السري لخدمة الرسائل ولم ينشر مصرفك كود تذكير رسميًا، يُرجى مراجعة فرعك المصرفي بإثبات الهوية أو التواصل مع خدمة عملاء المصرف.",
                        null, null, null, null);
        }
    }
}
