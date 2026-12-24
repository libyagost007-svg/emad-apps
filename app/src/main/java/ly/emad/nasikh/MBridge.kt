package ly.emad.nasikh

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import kotlinx.coroutines.delay

/**
 * الجسر مع أوتلوك: أوتلوك شغّال ورا شاشة مِرسال، ومِرسال يقرا شاشاته ويكتب في خاناته ويضغط أزراره
 * بخدمة إمكانية الوصول. ما يلمسش أي تطبيق ثاني، وما يخدمش إلا ومِرسال مفتوح.
 *
 * كل الأزرار نلقوها بأسمائها (عربي وإنجليزي) ولا بمعرّفاتها، مش بمكانها، لأن أوتلوك يخلي الواحد يرتّب أدواته.
 * المعرّفات المعروفة من أوتلوك أندرويد: account_button (درج التنقل)، send، snackbar_action،
 * fabmenuview_primary_button و compose_fab (رسالة جديدة).
 */
object Bridge {
    // ---------- أسماء الأزرار ----------
    val L_DRAWER = listOf("open navigation drawer", "فتح درج التنقل", "افتح درج التنقل", "درج التنقل", "navigation drawer", "فتح القائمة", "القائمة", "المجلدات")
    val L_UP = listOf("navigate up", "الانتقال لأعلى", "التنقل لأعلى", "انتقال لأعلى", "رجوع", "الرجوع", "عودة", "back", "إغلاق", "close", "اغلاق")
    val L_REPLY_ALL = listOf("reply all", "الرد على الكل", "رد على الكل", "الرد على الجميع", "رد على الجميع", "رد على الكل")
    val L_REPLY = listOf("reply", "رد", "الرد")
    val L_FORWARD = listOf("forward", "إعادة توجيه", "اعادة توجيه", "إعادة التوجيه", "تحويل", "توجيه")
    val L_MORE = listOf("more options", "المزيد من الخيارات", "خيارات أخرى", "المزيد", "more")
    val L_SEARCH = listOf("search", "بحث", "البحث", "ابحث")
    val L_DIR = listOf("search directory", "البحث في الدليل", "ابحث في الدليل", "بحث في الدليل")
    val L_DISCARD = listOf("discard", "تجاهل", "حذف المسودة", "discard draft", "تجاهل المسودة", "حذف", "delete")
    val L_REMOVE = listOf("remove", "إزالة", "ازالة", "حذف", "remove recipient", "إزالة المستلم")
    val L_CCBCC = listOf("show cc and bcc", "cc/bcc", "cc, bcc", "إظهار نسخة ونسخة مخفية", "إظهار حقلي نسخة ونسخة مخفية", "نسخة/مخفية", "توسيع", "expand", "إظهار المزيد", "show more")
    val L_NEW = listOf("new email", "رسالة جديدة", "بريد إلكتروني جديد", "إنشاء", "compose", "new message")
    val W_TO = listOf("إلى", "الى", "to")
    val W_CC = listOf("نسخة", "cc", "نسخة إلى")
    val W_BCC = listOf("مخفية", "نسخة مخفية", "bcc", "نسخة مخفية الوجهة")
    val W_SUBJECT = listOf("الموضوع", "موضوع", "subject", "add a subject", "أضف موضوعا", "إضافة موضوع")

    enum class F { TO, CC, BCC, SUBJECT, BODY }

    private val svc get() = SendService.me

    // ---------- النوافذ والعناصر ----------
    /** كل نوافذ أوتلوك الظاهرة (الشاشة والقوائم المنبثقة)، من فوق لتحت. */
    fun roots(): List<AccessibilityNodeInfo> {
        val s = svc ?: return emptyList()
        val ws = runCatching { s.windows }.getOrNull() ?: emptyList()
        val out = ws.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }.sortedByDescending { it.layer }.mapNotNull { runCatching { it.root }.getOrNull() }.filter { it.packageName?.toString() == Outlook.pkg }
        if (out.isNotEmpty()) return out
        return listOfNotNull(runCatching { s.rootInActiveWindow }.getOrNull()?.takeIf { it.packageName?.toString() == Outlook.pkg })
    }
    fun main(): AccessibilityNodeInfo? = roots().lastOrNull()

    fun dfs(root: AccessibilityNodeInfo, max: Int = 4000): List<AccessibilityNodeInfo> {
        val out = ArrayList<AccessibilityNodeInfo>(); val st = ArrayDeque<AccessibilityNodeInfo>(); st.addLast(root)
        while (st.isNotEmpty() && out.size < max) { val n = st.removeLast(); out.add(n); for (i in n.childCount - 1 downTo 0) n.getChild(i)?.let { st.addLast(it) } }
        return out
    }
    fun all(): List<AccessibilityNodeInfo> = roots().flatMap { dfs(it) }

    /** نص «الحالة» للعنصر (أندرويد 11 وفوق). */
    fun state(n: AccessibilityNodeInfo): String = if (Build.VERSION.SDK_INT >= 30) n.stateDescription?.toString()?.trim().orEmpty() else ""
    fun label(n: AccessibilityNodeInfo): String = ((n.contentDescription ?: n.text) ?: "").toString().trim()
    fun id(n: AccessibilityNodeInfo) = (n.viewIdResourceName ?: "").substringAfter(":id/")
    fun rect(n: AccessibilityNodeInfo) = Rect().also { n.getBoundsInScreen(it) }
    /** النصوص اللي في العنصر وأولاده بالترتيب، بلا تكرار. */
    fun strings(n: AccessibilityNodeInfo): List<String> {
        val out = ArrayList<String>()
        for (x in dfs(n, 400)) {
            val t = x.text?.toString()?.trim().orEmpty(); val d = x.contentDescription?.toString()?.trim().orEmpty()
            if (t.isNotEmpty() && out.lastOrNull() != t) out.add(t)
            if (d.isNotEmpty() && d != t && out.lastOrNull() != d) out.add(d)
            // أوتلوك 5.26 (Compose) يحط نص سطر الرسالة كامل في «الحالة» (stateDescription) والنص والوصف فاضيين
            if (t.isEmpty() && d.isEmpty()) state(x).takeIf { it.isNotEmpty() && out.lastOrNull() != it }?.let { out.add(it) }
        }
        return out
    }
    fun clickable(n: AccessibilityNodeInfo): AccessibilityNodeInfo? { var x: AccessibilityNodeInfo? = n; var k = 0; while (x != null && k < 6) { if (x.isClickable && x.isEnabled) return x; x = x.parent; k++ }; return null }
    fun click(n: AccessibilityNodeInfo?): Boolean { val c = n?.let { clickable(it) } ?: return false; return c.performAction(AccessibilityNodeInfo.ACTION_CLICK) }

    private fun matchLabel(n: AccessibilityNodeInfo, labels: List<String>, exact: Boolean): Boolean {
        val d = (n.contentDescription ?: "").toString().trim().lowercase(); val t = (n.text ?: "").toString().trim().lowercase()
        if (n.className?.toString()?.contains("EditText") == true) return false
        return labels.any { l -> d == l || t == l || (!exact && l.length > 3 && (d.startsWith(l) || t.startsWith(l))) }
    }
    /** أول عنصر ظاهر اسمه واحد من الأسماء (بالضبط أولاً، وبعدين اللي يبدا بيه). اللي ينضغط قبل اللي ما ينضغطش. */
    fun find(labels: List<String>, ids: List<String> = emptyList(), within: List<AccessibilityNodeInfo>? = null, exact: Boolean = false): AccessibilityNodeInfo? {
        val ns = (within ?: all()).filter { it.isVisibleToUser }
        val press = ns.filter { clickable(it) != null }
        for (pool in listOf(press, ns)) {
            pool.firstOrNull { n -> ids.isNotEmpty() && id(n) in ids }?.let { return it }
            pool.firstOrNull { n -> matchLabel(n, labels, true) }?.let { return it }
            if (!exact) pool.firstOrNull { n -> matchLabel(n, labels, false) }?.let { return it }
        }
        return null
    }
    fun tap(labels: List<String>, ids: List<String> = emptyList(), exact: Boolean = false) = click(find(labels, ids, exact = exact))

    fun edits(): List<AccessibilityNodeInfo> = all().filter { (it.isEditable || it.className?.toString()?.contains("EditText") == true) && it.isVisibleToUser }.sortedBy { rect(it).top }

    fun setText(n: AccessibilityNodeInfo, s: String): Boolean {
        val b = Bundle(); b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, s)
        return n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, b)
    }
    fun enter(n: AccessibilityNodeInfo): Boolean { n.performAction(AccessibilityNodeInfo.ACTION_FOCUS); return if (Build.VERSION.SDK_INT >= 30) n.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id) else false }

    suspend fun until(ms: Long, step: Long = 150, f: () -> Boolean): Boolean {
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end) { if (runCatching(f).getOrDefault(false)) return true; delay(step) }
        return runCatching(f).getOrDefault(false)
    }

    // ---------- فتح أوتلوك ----------
    fun launchInbox(c: Context): Boolean {
        val i = Outlook.inboxActivity?.let { Intent().setClassName(Outlook.pkg, it) } ?: c.packageManager.getLaunchIntentForPackage(Outlook.pkg) ?: return false
        return runCatching { c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
    }
    fun launchCompose(c: Context, to: List<String> = emptyList()): Boolean {
        val i = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:" + to.joinToString(",")))
        val a = Outlook.activity; if (a != null) i.setClassName(Outlook.pkg, a) else i.setPackage(Outlook.pkg)
        return runCatching { c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
    }

    // ---------- قايمة الرسايل ----------
    class Seen(val row: MLogic.Row, val node: AccessibilityNodeInfo)

    /** أكبر قايمة تتمرر في الشاشة. */
    fun listNode(): AccessibilityNodeInfo? {
        val ns = all().filter { it.isVisibleToUser }
        ns.filter { it.isScrollable && it.className?.toString()?.contains("Pager") != true }.maxByOrNull { val r = rect(it); r.width().toLong() * r.height() }?.let { return it }
        // قايمة قصيرة ما تتمررش (مجلد فيه رسايل قليلة): قايمة حقيقية، وأسطرها فيها وقت ولا تاريخ
        fun listy(n: AccessibilityNodeInfo) = n.collectionInfo != null || n.className?.toString()?.let { c -> listOf("ListView", "RecyclerView", "GridView").any { c.contains(it) } } == true
        return ns.filter { it.childCount >= 1 && listy(it) }.map { n -> n to (0 until n.childCount).count { i -> n.getChild(i)?.let { c -> val ss = strings(c); ss.size in 2..14 && MLogic.parseRow(ss) != null && ss.any { s -> MLogic.isTime(s) } && ss.none { s -> L_DRAWER.any { it.equals(s, true) } } } ?: false } }
            .filter { it.second >= 1 }.maxByOrNull { it.second }?.first
    }

    /** أسطر الرسايل الظاهرة: كل ولد من القايمة فيه نصين على الأقل سطر (ولو هو غلاف فيه أسطر كثيرة ننزلوا فيه). */
    fun readRows(): List<Seen> {
        val l = listNode() ?: return emptyList()
        val found = ArrayList<Pair<AccessibilityNodeInfo, List<String>>>()
        fun take(n: AccessibilityNodeInfo, depth: Int) {
            val ss = strings(n)
            // سطر Compose ممكن يجي نص واحد مدموج («غير مقروءة، الاسم، الموضوع، …»)
            val merged = ss.size == 1 && (ss[0].split(", ", "، ").count { it.isNotBlank() } >= 3 || MLogic.splitMerged(ss[0]).size >= 2 || ss[0].length >= 40)
            if (ss.size < 2 && !merged) return
            if (ss.size <= 14 || depth >= 3) { found.add(n to ss); return }
            for (i in 0 until n.childCount) n.getChild(i)?.let { take(it, depth + 1) }
        }
        for (i in 0 until l.childCount) l.getChild(i)?.let { take(it, 0) }
        // الفاصل نفسه في كل الأسطر: نختاروه من الأسطر الظاهرة كلها مع بعض
        val sep = MLogic.bestSep(found.filter { it.second.size == 1 }.map { it.second[0] })
        return found.mapNotNull { (n, ss) -> MLogic.parseRow(ss, sep)?.let { Seen(it, n) } }
            .filter { r -> MLogic.folderNames.none { it.equals(r.row.sender, true) } }
    }

    /**
     * قايمة الوارد موجودة وأسطرها تنضغط، بس بلا أي نص (كيف أوتلوك 5.26 على تلفون عماد):
     * أوتلوك ما يعطيش نص الرسايل لمِرسال، فما نقدروش نعرضوها.
     */
    fun textlessRows(): Boolean {
        val l = listNode() ?: return false
        // الأسطر اللي تنضغط بس (عناوين التاريخ ما تنضغطش)
        val kids = (0 until l.childCount).mapNotNull { l.getChild(it) }.filter { it.isClickable && it.isVisibleToUser }
        return kids.size >= 3 && kids.all { strings(it).isEmpty() }
    }

    fun scrollMore(): Boolean = listNode()?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) ?: false
    fun scrollTop(): Boolean { var k = 0; while (k < 15 && listNode()?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) == true) k++; return k > 0 }

    fun isMessage(): Boolean = listOf(L_REPLY_ALL, L_REPLY, L_FORWARD).any { l -> find(l, exact = true)?.let { clickable(it) } != null }
    /**
     * شاشة كتابة: زر إرسال ظاهر وخانة كتابة واحدة على الأقل.
     * (الرد في أوتلوك 5.2649 يفتح شاشة بلا خانة «إلى» ولا موضوع، فيها نص الرد بس؛ زمان كنا نشرطوا خانتين فما عرفناهاش)
     */
    fun isCompose(): Boolean = find(emptyList(), listOf("send")) != null || all().any { AutoSend.isSend(it) && it.isVisibleToUser } && edits().isNotEmpty()

    /** المستلمين من ملخص الرد اللي فوق («إلى: …») لما أوتلوك ما يوريش خانة «إلى». */
    fun composeSummary(): List<String> {
        val ns = all().filter { it.isVisibleToUser && !(it.isEditable || it.className?.toString()?.contains("EditText") == true) }
        val ss = ns.flatMap { n -> listOfNotNull(n.text?.toString(), n.contentDescription?.toString(), state(n).takeIf { it.isNotEmpty() }) }.map { it.trim() }
        val line = ss.firstOrNull { s -> W_TO.any { w -> s.startsWith("$w:") || s.startsWith("$w ") } } ?: return emptyList()
        val rest = W_TO.firstOrNull { w -> line.startsWith(w) }?.let { line.substring(it.length).trimStart(':', ' ') } ?: return emptyList()
        return rest.split(',', '،', ';').map { it.trim() }.filter { it.length > 1 }
    }

    /** المجلد اللي فاتح (عنوان الشاشة). */
    fun folderTitle(): String? = all().firstOrNull { n -> val t = label(n); n.isVisibleToUser && MLogic.folderNames.any { it.equals(t, true) } && rect(n).top < 400 }?.let { label(it) }

    // ---------- المجلدات ----------
    fun drawerOpen(): Boolean = all().count { n -> n.isVisibleToUser && MLogic.folderNames.any { it.equals(label(n), true) } } >= 2

    /** المجلدات اللي في الدرج: الأسطر اللي تنضغط في نفس عمود المجلدات المعروفة (الوارد، المرسل…). */
    fun readFolders(): List<Pair<String, Int>> {
        val ns = all().filter { it.isVisibleToUser }
        val known = ns.filter { n -> MLogic.folderNames.any { it.equals(label(n), true) } }.mapNotNull { clickable(it) }
        if (known.isEmpty()) return emptyList()
        val rs = known.map { rect(it) }; val left = rs.minOf { it.left }; val right = rs.maxOf { it.right }
        val out = LinkedHashMap<String, Int>()
        for (n in ns) {
            if (!n.isClickable) continue
            val r = rect(n); if (r.left < left - 12 || r.right > right + 12) continue
            val ss = strings(n); if (ss.isEmpty() || ss.size > 3) continue
            val f = MLogic.parseFolder(ss) ?: continue
            if (MLogic.isMail(f.first) || L_DRAWER.any { it.equals(f.first, true) } || L_SEARCH.any { it.equals(f.first, true) } || f.first.length < 2 || out.containsKey(f.first)) continue
            out[f.first] = f.second
        }
        val known2 = out.keys.filter { k -> MLogic.folderNames.any { it.equals(k, true) } }
        return (known2 + out.keys.filter { it !in known2 }).map { it to (out[it] ?: 0) }.take(40)
    }

    // ---------- شاشة الكتابة ----------
    class Field(val kind: F, val node: AccessibilityNodeInfo)

    private fun around(n: AccessibilityNodeInfo): List<String> {
        val p = n.parent ?: return emptyList()
        return (0 until p.childCount).mapNotNull { p.getChild(it) }.filter { it != n }.flatMap { strings(it) }
    }
    private fun kindOf(words: List<String>): F? {
        val ws = words.map { it.trim().trimEnd(':').lowercase() }
        return when {
            ws.any { w -> W_BCC.any { w == it } } -> F.BCC
            ws.any { w -> W_CC.any { w == it } } -> F.CC
            ws.any { w -> W_TO.any { w == it } } -> F.TO
            ws.any { w -> W_SUBJECT.any { w == it || w.startsWith(it) } } -> F.SUBJECT
            else -> null
        }
    }
    /** خانات شاشة الكتابة: من التلميح ولا الوصف ولا الكلمة اللي جنبها، ولا بالترتيب لو ما لقينا شي. */
    fun fields(): List<Field> {
        val es = edits(); if (es.isEmpty()) return emptyList()
        val out = ArrayList<Field>(); val used = HashSet<F>()
        for (e in es) {
            val own = listOfNotNull(if (Build.VERSION.SDK_INT >= 26) e.hintText?.toString() else null, e.contentDescription?.toString(), e.viewIdResourceName?.substringAfter(":id/")?.replace('_', ' '))
            // محرر نص أوتلوك (WebView: ms-outlook-mobile-rooster-writer) هو النص دايمًا، حتى لو جنبه ملخص «إلى: …» في الرد
            val idw = (e.viewIdResourceName ?: "").lowercase()
            val k = (if (listOf("rooster", "writer", "compose_body", "body").any { idw.contains(it) }) F.BODY else null) ?: kindOf(own) ?: kindOf(own.flatMap { it.split(' ') }) ?: kindOf(around(e))
            if (k != null && k !in used) { out.add(Field(k, e)); used.add(k) }
        }
        // اللي ما عرفناهاش: أكبر وحدة تحت هي النص، والباقي بالترتيب إلى/نسخة/مخفية/الموضوع
        val rest = es.filter { e -> out.none { it.node == e } }
        if (F.BODY !in used && rest.isNotEmpty()) { val b = rest.maxByOrNull { rect(it).height() }!!; out.add(Field(F.BODY, b)); used.add(F.BODY) }
        val order = listOf(F.TO, F.CC, F.BCC, F.SUBJECT).filter { it !in used }.iterator()
        for (e in rest) if (out.none { it.node == e } && order.hasNext()) out.add(Field(order.next(), e))
        return out
    }
    fun field(k: F) = fields().firstOrNull { it.kind == k }?.node

    /** المستلمين اللي في خانة (الأسماء اللي جنبها، كيف ما أوتلوك يوريهم). */
    fun recipients(k: F): List<String> {
        val e = field(k) ?: return emptyList()
        val p = e.parent ?: return emptyList()
        val words = W_TO + W_CC + W_BCC
        val inField = e.text?.toString()?.split(',', '،', ';')?.map { it.trim() }?.filter { it.isNotEmpty() && (MLogic.isMail(it) || it.contains(' ')) } ?: emptyList()
        val chips = (0 until p.childCount).mapNotNull { p.getChild(it) }.filter { it != e }.flatMap { strings(it) }
            .filter { s -> words.none { it.equals(s.trimEnd(':'), true) } && L_CCBCC.none { it.equals(s, true) } && s.length > 1 }
        return (chips + inField).distinct()
    }

    /** نوسعوا «نسخة» و«مخفية» لو مش ظاهرات (السهم جنب «إلى»). */
    fun expandCc(): Boolean {
        if (field(F.CC) != null && field(F.BCC) != null) return true
        if (tap(L_CCBCC)) return true
        val to = field(F.TO) ?: return false; val p = to.parent ?: return false
        val btn = (0 until p.childCount).mapNotNull { p.getChild(it) }.lastOrNull { it != to && it.isClickable && strings(it).none { s -> MLogic.isMail(s) } }
        return btn?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
    }

    class Sugg(val p: MLogic.Person, val node: AccessibilityNodeInfo)
    /** اقتراحات أوتلوك تحت الخانة: كل سطر فيه إيميل (أوتلوك يوري لين 5). */
    fun suggestions(under: AccessibilityNodeInfo?): List<Sugg> {
        val top = under?.let { rect(it).bottom } ?: 0
        val out = ArrayList<Sugg>(); val seen = HashSet<String>()
        for (n in all()) {
            if (!n.isVisibleToUser || !n.isClickable || n.isEditable) continue
            if (rect(n).top < top - 4) continue
            val ss = strings(n); if (ss.size > 6) continue
            val p = MLogic.parseSuggestion(ss) ?: continue
            if (seen.add(p.email)) out.add(Sugg(p, n))
        }
        return out.take(8)
    }

    fun dirButton(): AccessibilityNodeInfo? = find(L_DIR)

    /** نحطوا النص عند أول النص اللي في الخانة (الرد فوق الرسالة الأصلية)، باللصق. */
    fun pasteAtStart(c: Context, n: AccessibilityNodeInfo, s: String): Boolean {
        n.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val sel = Bundle(); sel.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, 0); sel.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, 0)
        n.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, sel)
        val cm = c.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("mirsal", s + "\n\n"))
        val ok = n.performAction(AccessibilityNodeInfo.ACTION_PASTE)
        // ما نخلّوش ردّك في الحافظة
        runCatching { if (Build.VERSION.SDK_INT >= 28) cm.clearPrimaryClip() else cm.setPrimaryClip(ClipData.newPlainText("", "")) }
        return ok
    }

    /** الأشخاص اللي ظاهرين (اسم + إيميل) نحفظوهم، باش يطلعوا حتى بلا نت. */
    fun learn(ps: List<MLogic.Person>) { if (ps.isNotEmpty()) M.learn(ps) }
}
