package ly.emad.nasikh

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.os.Build
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

/**
 * فحص أوتلوك: نسجلوا «شكل» شاشات أوتلوك بس (نوع كل عنصر، مكانه، وشن يقدر يدير)،
 * وكل نص يتبدّل بطوله ونوع حروفه، باش نعرفوا ليش ما انقراش من غير ما يطلع اسم ولا موضوع ولا إيميل.
 * الكلمات الثابتة متاع أوتلوك نفسه (أزرار ومجلدات) بس تقعد كيف هي. يبانلك التقرير كامل قبل ما تشاركه.
 */
object Probe {
    /** آخر مرة البريد ما قدرش يقرا: شكل الشاشة وهي تحت غطاء مِرسال. */
    @Volatile var under: String? = null
    var report by mutableStateOf<String?>(null)
    var running by mutableStateOf(false)

    private val known: Set<String> by lazy {
        (Bridge.L_DRAWER + Bridge.L_UP + Bridge.L_REPLY_ALL + Bridge.L_REPLY + Bridge.L_FORWARD + Bridge.L_MORE + Bridge.L_SEARCH + Bridge.L_DIR +
            Bridge.L_DISCARD + Bridge.L_REMOVE + Bridge.L_CCBCC + Bridge.L_NEW + Bridge.W_TO + Bridge.W_CC + Bridge.W_BCC + Bridge.W_SUBJECT + MLogic.folderNames +
            listOf("إرسال", "send", "المركّز عليه", "المركز عليه", "focused", "أخرى", "other", "تصفية", "filter", "اليوم", "أمس", "today", "yesterday", "البريد", "mail",
                "التقويم", "calendar", "التطبيقات", "apps", "علبة الوارد", "غير مقروء", "غير مقروءة", "unread", "مرفق", "attachment") + Attach.L_ATTACH + Attach.L_FILES +
            listOf("الصور", "صور", "الكاميرا", "التقاط صورة", "photos", "camera", "take photo", "onedrive", "show roots", "just once", "مرة واحدة", "الأخيرة", "recent", "التنزيلات", "downloads"))
            .map { it.lowercase() }.toSet()
    }

    /** شكل النص بلا محتواه: كل كلمة تتبدّل بنوع حروفها وعددها، الأرقام #، والفواصل والرموز وسطر جديد (⏎) تبان. */
    fun shape(s: CharSequence?): String {
        val t = s?.toString() ?: return ""
        val sb = StringBuilder(); var i = 0
        while (i < t.length) {
            val ch = t[i]
            when {
                ch.isLetter() -> { var j = i; while (j < t.length && t[j].isLetter()) j++; val w = t.substring(i, j)
                    sb.append(if (w.lowercase() in known) "«$w»" else (if (w.any { it in '\u0600'..'\u06FF' }) "ع" else "L") + (j - i)); i = j }
                ch.isDigit() -> { var j = i; while (j < t.length && t[j].isDigit()) j++; sb.append('#'); i = j }
                ch == '\n' -> { sb.append('⏎'); i++ }
                else -> { sb.append(ch); i++ }
            }
            if (sb.length > 400) { sb.append('…'); break }
        }
        return sb.toString()
    }

    /** نص ← طوله ونوع حروفه (ع عربي، L لاتيني، # أرقام، م مخلوط)، إلا الكلمات الثابتة متاع أوتلوك. */
    fun mask(s: CharSequence?): String {
        val t = s?.toString()?.trim().orEmpty()
        if (t.isEmpty()) return ""
        if (t.lowercase() in known) return "«$t»"
        var ar = 0; var la = 0; var di = 0
        for (ch in t) when {
            ch.isDigit() -> di++
            ch in '\u0600'..'\u06FF' || ch in '\u0750'..'\u077F' -> ar++
            ch.isLetter() -> la++
        }
        val kinds = listOf(ar > 0, la > 0, di > 0).count { it }
        val k = when { kinds > 1 -> "م"; ar > 0 -> "ع"; la > 0 -> "L"; di > 0 -> "#"; else -> "·" }
        val parts = t.split(", ", "، ").size
        val at = if (t.contains('@')) "@" else ""
        return "[${t.length}$k$at" + (if (parts > 1) " ${parts}قطع" else "") + "]"
    }

    private fun flags(n: AccessibilityNodeInfo): String = buildString {
        if (n.isClickable) append('c'); if (n.isLongClickable) append('l'); if (n.isScrollable) append('s'); if (n.isFocusable) append('f')
        if (n.isEditable) append('e'); if (n.isCheckable) append('k'); if (n.isSelected) append('S'); if (!n.isVisibleToUser) append('-')
        if (Build.VERSION.SDK_INT >= 28 && n.isHeading) append('h'); if (!n.isImportantForAccessibility) append('n')
        // محمي: أوتلوك معلّمه «بيانات حساسة» ما تنعطاش إلا لأدوات إمكانية الوصول (أندرويد 14 وفوق)
        if (Build.VERSION.SDK_INT >= 34 && n.isAccessibilityDataSensitive) append('P')
    }
    /** حقول ثانية ممكن يكون فيها النص (كلها متبدّلة بطولها). */
    private fun more(n: AccessibilityNodeInfo): String = buildString {
        if (Build.VERSION.SDK_INT >= 30) { val st = mask(n.stateDescription); if (st.isNotEmpty()) append(" st=").append(st) }
        if (Build.VERSION.SDK_INT >= 28) { val pt = mask(n.paneTitle); if (pt.isNotEmpty()) append(" pane=").append(pt); val tt = mask(n.tooltipText); if (tt.isNotEmpty()) append(" tip=").append(tt) }
        if (Build.VERSION.SDK_INT >= 34) { val ct = mask(n.containerTitle); if (ct.isNotEmpty()) append(" box=").append(ct) }
        val ex = n.extras?.keySet()?.filter { !it.startsWith("android.view.accessibility.") || true }?.map { it.substringAfterLast('.') }.orEmpty()
        if (ex.isNotEmpty()) append(" x=").append(ex.joinToString(","))
        val ed = n.availableExtraData.orEmpty(); if (ed.isNotEmpty()) append(" xd=").append(ed.joinToString(",") { it.substringAfterLast('.') })
        val acts = n.actionList.orEmpty().filter { it.id !in setOf(AccessibilityNodeInfo.ACTION_CLICK, AccessibilityNodeInfo.ACTION_LONG_CLICK, AccessibilityNodeInfo.ACTION_FOCUS, AccessibilityNodeInfo.ACTION_CLEAR_FOCUS, AccessibilityNodeInfo.ACTION_SELECT, AccessibilityNodeInfo.ACTION_CLEAR_SELECTION, AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, AccessibilityNodeInfo.ACTION_CLEAR_ACCESSIBILITY_FOCUS) }
        if (acts.isNotEmpty()) append(" act=").append(acts.joinToString(",") { a -> a.label?.let { mask(it) } ?: "#${a.id}" })
    }

    fun capture(s: AccessibilityService, label: String): String {
        val out = StringBuilder()
        out.append("== $label\n")
        val ws = runCatching { s.windows }.getOrNull().orEmpty()
        out.append("نوافذ: ${ws.size}\n")
        val r = Rect()
        for (w in ws.sortedByDescending { it.layer }) {
            w.getBoundsInScreen(r)
            val root = runCatching { w.root }.getOrNull()
            val pkg = root?.packageName?.toString()
            val who = when (pkg) { null -> "؟"; Outlook.pkg -> "أوتلوك"; s.packageName -> "مِرسال"; else -> "تطبيق آخر" }
            val type = when (w.type) { AccessibilityWindowInfo.TYPE_APPLICATION -> "app"; AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY -> "overlay"; AccessibilityWindowInfo.TYPE_INPUT_METHOD -> "ime"; AccessibilityWindowInfo.TYPE_SYSTEM -> "system"; else -> "t${w.type}" }
            out.append("W $type $who layer=${w.layer} ${if (w.isActive) "active " else ""}${if (w.isFocused) "focused " else ""}[${r.left},${r.top},${r.right},${r.bottom}]\n")
        }
        val roots = ws.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }.mapNotNull { runCatching { it.root }.getOrNull() }.filter { it.packageName?.toString() == Outlook.pkg }
            .ifEmpty { listOfNotNull(runCatching { s.rootInActiveWindow }.getOrNull()?.takeIf { it.packageName?.toString() == Outlook.pkg }) }
        if (roots.isEmpty()) { out.append("لا توجد نافذة أوتلوك يمكن قراءتها\n"); return out.toString() }
        var count = 0
        fun walk(n: AccessibilityNodeInfo, d: Int) {
            if (count++ > 2500) return
            n.getBoundsInScreen(r)
            val cls = n.className?.toString()?.substringAfterLast('.') ?: "?"
            val id = (n.viewIdResourceName ?: "").substringAfter(":id/")
            val ci = n.collectionInfo?.let { " list=${it.rowCount}x${it.columnCount}" } ?: ""
            val cii = n.collectionItemInfo?.let { " item=${it.rowIndex}" } ?: ""
            val t = mask(n.text); val ds = mask(n.contentDescription); val hint = if (Build.VERSION.SDK_INT >= 26) mask(n.hintText) else ""
            out.append(" ".repeat(minOf(d, 40))).append(cls)
            if (id.isNotEmpty()) out.append(" #").append(id)
            out.append(" [${r.left},${r.top},${r.width()}x${r.height()}] ").append(flags(n)).append(ci).append(cii)
            if (t.isNotEmpty()) out.append(" t=").append(t)
            if (ds.isNotEmpty()) out.append(" d=").append(ds)
            if (hint.isNotEmpty()) out.append(" hint=").append(hint)
            out.append(more(n))
            out.append(" ch=").append(n.childCount).append('\n')
            for (i in 0 until n.childCount) n.getChild(i)?.let { walk(it, d + 1) }
        }
        roots.forEach { walk(it, 0) }
        if (count > 2500) out.append("…(توقف عند 2500 عنصر)\n")
        Bridge.listNode()?.let { l ->
            // شكل نص أول 3 أسطر: الحروف تتبدّل بعددها (ع5 = كلمة عربية من 5 حروف)، والفواصل والرموز تبان كيف هي، باش نعرفوا كيف أوتلوك يرتّب السطر
            val kids = (0 until l.childCount).mapNotNull { l.getChild(it) }.filter { it.isClickable && it.isVisibleToUser }
            kids.take(3).forEachIndexed { i, k -> out.append("شكل السطر ${i + 1}: ").append(shape(Bridge.strings(k).joinToString(" ‖ "))).append('\n') }
            val rows = Bridge.readRows()
            out.append("قراءة مِرسال: القائمة=موجودة، الأسطر=${rows.size}، الأسطر الظاهرة=${kids.size}\n")
            rows.take(8).forEachIndexed { i, x -> val r = x.row; out.append("  ${i + 1}: مرسل[${r.sender.length}] موضوع[${r.subject.length}] معاينة[${r.preview.length}] وقت=${if (r.time.isNotEmpty()) "نعم" else "لا"}${if (r.unread) " غير مقروءة" else ""}${if (r.attach) " مرفق" else ""}\n") }
        } ?: out.append("قراءة مِرسال: القائمة=غير موجودة\n")
        return out.toString()
    }

    private fun header(c: Context) = buildString {
        val ov = runCatching { c.packageManager.getPackageInfo(Outlook.pkg, 0).versionName }.getOrNull() ?: "؟"
        val mv = runCatching { c.packageManager.getPackageInfo(c.packageName, 0).versionName }.getOrNull() ?: "؟"
        append("فحص أوتلوك من مِرسال $mv\n")
        append("الجهاز: ${Build.MANUFACTURER} ${Build.MODEL} · أندرويد ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) · أوتلوك $ov\n")
        val am = c.getSystemService(Context.ACCESSIBILITY_SERVICE) as android.view.accessibility.AccessibilityManager
        append("قارئ الشاشة (TalkBack وأمثاله): ${if (am.isTouchExplorationEnabled) "مفعّل" else "متوقف"} · مِرسال ليس أداة إمكانية وصول\n")
        append("الرموز: P محمي (حساس)، n غير مهم، c قابل للضغط، s قابل للتمرير، e خانة كتابة، - غير ظاهر.\n")
        append("كل نص مستبدل بطوله ونوع حروفه: [12ع] عربي، [8L] لاتيني، [3#] أرقام، [10م] مخلوط، @ يحتوي بريدًا.\n\n")
    }

    /** نفتحوا أوتلوك (الوارد ثم رسالة جديدة فاضية)، نسجلوا الشكل، ونرجعوا لمِرسال ونوروك التقرير. */
    fun run(c: Context) {
        val s = SendService.me ?: run { Nav.say("فعّل مِرسال في إمكانية الوصول أولًا", true); return }
        if (running || Mail.on) return
        running = true
        Mail.scope.launch {
            val sb = StringBuilder(header(c))
            suspend fun front(ms: Long, also: () -> Boolean = { true }) = Bridge.until(ms, 250) { s.fresh(); frontIsOutlook(s) && also() }
            suspend fun back() { s.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK); delay(900); s.fresh() }
            try {
                s.probeMode(true)
                if (Bridge.launchInbox(c)) {
                    // نستنوا لين أوتلوك هو اللي قدّام، ولو ما جاش نعاودوا نفتحوه مرة
                    if (!front(8000) { Bridge.listNode() != null }) { Bridge.launchInbox(c); front(8000) { Bridge.listNode() != null } }
                    delay(1500); s.fresh()
                    sb.append(capture(s, "الوارد، دون غطاء")).append('\n')
                    // درج المجلدات: نفتحوه ونسجلوه ونسكّروه (ما نغيروش المجلد)
                    if (Bridge.tap(Bridge.L_DRAWER, listOf("account_button"))) { delay(1500); s.fresh(); sb.append(capture(s, "درج المجلدات")).append('\n'); back() }
                    // البحث: نفتحوه فاضي ونسجلوه ونرجعوا (ما نكتبوش فيه)
                    front(3000) { Bridge.listNode() != null }
                    if (Bridge.tap(Bridge.L_SEARCH)) { delay(1500); s.fresh(); sb.append(capture(s, "شاشة البحث")).append('\n'); back(); if (!front(2000) { Bridge.listNode() != null }) back() }
                    // رسالة مفتوحة: أول رسالة مقروءة من قبل بس، باش ما تتبدّلش حالة أي رسالة في بريدك
                    front(3000) { Bridge.listNode() != null }
                    val seen = Bridge.readRows().firstOrNull { !it.row.unread }
                    if (seen == null) sb.append("== رسالة مفتوحة\nلم يُفتح شيء: لا توجد رسالة مقروءة ظاهرة\n\n")
                    else if (Bridge.click(seen.node) && Bridge.until(7000) { Bridge.isMessage() || Bridge.listNode() == null }) {
                        delay(1500); s.fresh()
                        sb.append(capture(s, "رسالة مفتوحة (مقروءة من قبل)"))
                        val body = Bridge.roots().flatMap { r -> Bridge.dfs(r).filter { it.isVisibleToUser && !it.isClickable }.mapNotNull { n -> n.text?.toString()?.takeIf { it.isNotBlank() } ?: n.contentDescription?.toString()?.takeIf { it.isNotBlank() } ?: Bridge.state(n).takeIf { it.isNotBlank() } } }
                        sb.append("نصوص قرأها مِرسال في الرسالة: ${body.size}، أطولها ${body.maxOfOrNull { it.length } ?: 0} حرفًا\n\n")
                        if (!Bridge.tap(Bridge.L_UP)) back()
                        front(4000) { !Bridge.isMessage() && Bridge.listNode() != null }
                    } else sb.append("== رسالة مفتوحة\nلم تُفتح الرسالة\n\n")
                    if (Bridge.launchCompose(c)) {
                        front(8000) { Bridge.isCompose() }; delay(1500); s.fresh()
                        sb.append(capture(s, "رسالة جديدة فارغة، دون غطاء")).append('\n')
                        // قايمة اقتراحات المستلمين: نكتبوا حرفين في «إلى»، نسجلوا الشكل، ونمسحوهم
                        Bridge.field(Bridge.F.TO)?.let { f ->
                            Bridge.setText(f, "al"); delay(2500); s.fresh()
                            sb.append(capture(s, "اقتراحات «إلى» بعد حرفين")).append("اقتراحات قرأها مِرسال: ${Bridge.suggestions(Bridge.field(Bridge.F.TO)).size}\n\n")
                            Bridge.field(Bridge.F.TO)?.let { Bridge.setText(it, "") }; delay(500)
                        }
                        s.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK); delay(600)
                        if (Bridge.isCompose()) s.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
                    }
                } else sb.append("تعذّر فتح أوتلوك\n")
                under?.let { sb.append(it) }
            } catch (e: Throwable) { sb.append("خلل أثناء الفحص: ${e.javaClass.simpleName}\n") }
            finally { s.probeMode(false) }
            report = sb.toString(); running = false
            runCatching { c.startActivity(Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)) }
            Nav.go(Scr.MProbe)
        }
    }

    private fun frontIsOutlook(s: AccessibilityService) = runCatching { s.windows.firstOrNull { it.isActive && it.type == AccessibilityWindowInfo.TYPE_APPLICATION }?.root?.packageName?.toString() == Outlook.pkg }.getOrDefault(false)

    fun share(c: Context) {
        val t = report ?: return
        val dir = File(c.cacheDir, "share").apply { mkdirs() }
        val f = File(dir, "outlook-check.txt").apply { writeText(t) }
        val u = FileProvider.getUriForFile(c, c.packageName + ".files", f)
        val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_STREAM, u).putExtra(Intent.EXTRA_SUBJECT, "فحص أوتلوك من مِرسال").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        c.startActivity(Intent.createChooser(i, "شارك الفحص").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

@Composable fun MProbeScreen() {
    val c = LocalContext.current
    val t = Probe.report
    IceScreen("فحص أوتلوك", "شكل الشاشات فقط، دون أسماء أو مواضيع", back = true, bottom = {
        if (t != null) GoldButton("شارك الفحص", Icons.Rounded.Share) { Probe.share(c) }
    }) {
        IceCard {
            Text("ما يحتويه", fontWeight = FontWeight.Bold)
            Text("نوع كل عنصر في شاشة أوتلوك وموضعه وما يمكنه فعله. كل اسم أو موضوع أو بريد مستبدل بعدد حروفه، مثل [12ع]. اقرأه قبل مشاركته.", color = Sub, fontSize = 13.sp)
        }
        if (t == null) IceCard { Text(if (Probe.running) "جارٍ الفحص…" else "لا يوجد فحص بعد", color = Sub) }
        else IceCard {
            SelectionContainer {
                Text(t.take(60_000) + if (t.length > 60_000) "\n…(البقية في الملف عند مشاركته)" else "", fontFamily = FontFamily.Monospace, fontSize = 10.sp, lineHeight = 13.sp,
                    modifier = Modifier.horizontalScroll(rememberScrollState()))
            }
        }
    }
}
