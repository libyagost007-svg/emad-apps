المطلوب: بناء هذا المشروع كما هو وإرسال ملف APK باسم Jisr-<رقم الإصدار>.apk (رقم الإصدار هو versionName في app/build.gradle)
- JDK 17 وAndroid SDK Platform 34، ثم: chmod +x gradlew && ./gradlew clean assembleDebug
- لا تغيّر الكود أو التصميم أو أوامر المصارف وأرقامها أو ملف التوقيع app/app.keystore.
- خط Tajawal يُنزَّل تلقائيًا أثناء البناء. إن فشل، ضع Regular وMedium وBold من Google Fonts في app/src/main/res/font بالأسماء tajawal_regular.ttf وtajawal_medium.ttf وtajawal_bold.ttf
- إن ظهر خطأ بناء، أصلح سببه فقط واذكر ما غيّرته.
