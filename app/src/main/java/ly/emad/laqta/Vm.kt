package ly.emad.laqta

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File
import java.util.concurrent.Executors

class LaqtaApp : Application() {
    override fun onCreate() { super.onCreate(); FxBook.load(this) }
}

enum class Tool(val icon: String, val ar: String) { CUT("cut", "قص"), SPEED("speed", "السرعة"), SOUND("sound", "الصوت"), TEXT("text", "النص"), FX("fx", "التأثيرات"), TRANS("trans", "الانتقال"), SIZE("size", "المقاس") }
sealed interface Screen { data object Home : Screen; data object Video : Screen; data object Photo : Screen; data object Card : Screen; data object About : Screen }
sealed interface Hear { data object Idle : Hear; data class On(val pct: Int) : Hear }

/** Everything the screens show. Work happens off the main thread; the project is saved after every change. */
class Vm(app: Application) : AndroidViewModel(app) {
    private val c get() = getApplication<Application>()
    var screen by mutableStateOf<Screen>(Screen.Home)
    var projects by mutableStateOf<List<Project>>(emptyList()); var free by mutableLongStateOf(0); var busy by mutableStateOf<String?>(null); var say by mutableStateOf<String?>(null); var broken by mutableStateOf<String?>(null)
    val io = Dispatchers.IO; private val gl = Executors.newSingleThreadExecutor().asCoroutineDispatcher(); private var pic: GlPic? = null
    @Volatile var visible = false

    fun tell(s: String) { say = s; viewModelScope.launch { delay(4200); if (say == s) say = null } }
    /** One job at a time with a veil and a plain message when it fails. */
    fun work(what: String, f: suspend () -> Unit): Job? { if (busy != null) return null; busy = what
        return viewModelScope.launch { try { f() } catch (e: CancellationException) { throw e } catch (e: Media.Bad) { tell(e.say) } catch (e: OutOfMemoryError) { tell("الذاكرة غير كافية لهذا العمل") } catch (e: Exception) { android.util.Log.w("laqta", what, e); tell("تعذّر إكمال العمل، أعد المحاولة") } finally { busy = null } } }

    fun home() { viewModelScope.launch { val l = withContext(io) { Exporter.interrupted(c)?.let { id -> broken = id }; Store.all(c) }; projects = l; free = Store.free(c) } }

    // ---------- video ----------
    var p by mutableStateOf<Project?>(null); private set
    val live = Live(Timeline(Project("", ""))); var tl by mutableStateOf(live.tl); private set
    private val back = ArrayDeque<Project>(); private val fwd = ArrayDeque<Project>(); var canUndo by mutableStateOf(false); private set; var canRedo by mutableStateOf(false); private set
    var sel by mutableStateOf<String?>(null); var tool by mutableStateOf(Tool.CUT); var pos by mutableLongStateOf(0); var playing by mutableStateOf(false); var ready by mutableStateOf(false); var viewError by mutableStateOf<String?>(null)
    var lost by mutableStateOf<Set<String>>(emptySet()); val thumbs = mutableStateMapOf<String, List<Bitmap>>(); private var saver: Job? = null
    var preview by mutableStateOf<Preview?>(null)
    val clip: Clip? get() = p?.clips?.firstOrNull { it.id == sel } ?: p?.clips?.firstOrNull()

    private fun show(q: Project) {
        p = q; live.tl = Timeline(q); tl = live.tl; if (q.clip(sel ?: "") == null) sel = tl.at(pos)?.clip?.id
        pos = pos.coerceIn(0, maxOf(0, tl.total)); preview?.load(atMs = pos); canUndo = back.isNotEmpty(); canRedo = fwd.isNotEmpty()
        saver?.cancel(); saver = viewModelScope.launch { delay(250); withContext(io + NonCancellable) { runCatching { Store.save(c, q) }.onFailure { withContext(Dispatchers.Main) { tell("تعذّر حفظ المشروع، المساحة ممتلئة") } } } }
    }
    /** Remembers the project as it was, for undo. Sliders call it once, when the finger lands. */
    fun mark() { p?.let { back.addLast(it); if (back.size > 80) back.removeFirst(); fwd.clear() } }
    fun set(q: Project) = show(q)
    fun edit(f: (Project) -> Project?) { val a = p ?: return; val b = f(a) ?: return; if (b == a) return; mark(); show(b) }
    fun editClip(f: (Clip) -> Clip) { val k = clip ?: return; edit { Edit.put(it, f(k)) } }
    fun slideClip(f: (Clip) -> Clip) { val k = clip ?: return; p?.let { show(Edit.put(it, f(k))) } }
    fun undo() { val a = back.removeLastOrNull() ?: return; p?.let { fwd.addLast(it) }; show(a); look(a) }
    fun redo() { val a = fwd.removeLastOrNull() ?: return; p?.let { back.addLast(it) }; show(a); look(a) }

    fun open(id: String) = work("جارٍ فتح المشروع") { val q = withContext(io) { Store.load(c, id) } ?: throw Media.Bad("تعذّر فتح المشروع"); enter(q) }
    private fun enter(q: Project) { back.clear(); fwd.clear(); pos = 0; sel = q.clips.firstOrNull()?.id; tool = Tool.CUT; viewError = null; thumbs.clear(); show(q); screen = Screen.Video; look(q); if (Exporter.state.value !is ExportState.Running) Exporter.state.value = ExportState.Idle }
    /** Thumbnails, and which sources are gone. */
    private fun look(q: Project) = viewModelScope.launch {
        lost = withContext(io) { q.clips.filter { !Media.readable(c, it.uri) }.map { it.id }.toSet() }
        for (k in q.clips) if (thumbs["${k.uri}|${k.inMs}|${k.outMs}"] == null && k.id !in lost) { val t = withContext(io) { val n = if (k.photo) 1 else 4; (0 until n).mapNotNull { Media.frame(c, k, k.inMs + (k.outMs - k.inMs) * it / n + 50, 160) } }; thumbs["${k.uri}|${k.inMs}|${k.outMs}"] = t }
    }
    fun strip(k: Clip) = thumbs["${k.uri}|${k.inMs}|${k.outMs}"]
    fun leave() { val q = p ?: return; preview?.release(); saver?.cancel(); viewModelScope.launch { withContext(io) { if (q.clips.isEmpty()) Store.delete(c, q.id) else { runCatching { Store.save(c, q); Store.coverOf(c, q); Store.sweep(c, q) } } }; home() }; hearing?.cancel(); p = null; screen = Screen.Home; trim() }

    fun newVideo(us: List<Uri>, name: String? = null, shape: Shape = Shape.TALL) = work("جارٍ إضافة المقاطع") { val id = Media.id(); val got = bring(us, id); if (got.isEmpty()) { withContext(io) { Store.delete(c, id) }; return@work }; enter(Project(id, name ?: "مشروع ${projects.size + 1}", shape, got)) }
    /** A card that moves: the still, a gentle pulse, and the video tools to go on from. */
    fun cardVideo(u: Uri, name: String, shape: Shape) { viewModelScope.launch { while (busy != null) delay(20); newVideo(listOf(u), name.take(40), shape)?.join(); p?.let { q -> q.clips.firstOrNull()?.let { k -> edit { Edit.put(it, k.copy(outMs = 6000, effect = "glow", effectK = .35f)) } } }; photo.step?.let { photo.close(); screen = if (p != null) Screen.Video else Screen.Home } } }
    private suspend fun bring(us: List<Uri>, id: String): List<Clip> { val bad = ArrayList<String>(); val ok = withContext(io) { val d = Store.dir(c, id); us.mapNotNull { u -> try { Media.clip(c, u, d) } catch (e: Media.Bad) { bad += e.say; null } } }
        if (bad.isNotEmpty()) tell(if (us.size == 1) bad[0] else "تعذّرت إضافة ${bad.size} من ${us.size}: ${bad[0]}"); return ok }
    fun add(us: List<Uri>) = work("جارٍ إضافة المقاطع") { val q = p ?: return@work; val got = bring(us, q.id); if (got.isEmpty()) return@work; val i = q.clips.indexOfFirst { it.id == sel }.let { if (it < 0) q.clips.size else it + 1 }; edit { it.copy(clips = it.clips.toMutableList().apply { addAll(i, got) }) }; sel = got[0].id; p?.let { look(it) } }
    fun replace(u: Uri) = work("جارٍ استبدال المقطع") { val q = p ?: return@work; val old = clip ?: return@work; val n = bring(listOf(u), q.id).firstOrNull() ?: return@work
        edit { Edit.put(it, old.copy(uri = n.uri, photo = n.photo, srcMs = n.srcMs, inMs = if (old.inMs + 200 < n.srcMs) old.inMs else 0, outMs = if (n.photo) maxOf(old.outMs, 200) else minOf(maxOf(old.outMs, 200), n.srcMs), hasAudio = n.hasAudio, hdr = n.hdr)) }; p?.let { look(it) } }
    fun split() { val q = p ?: return; val id = Media.id(); val n = Edit.split(q, pos, id); if (n == null) { tell("حرّك المؤشر إلى داخل المقطع ثم قسّم"); return }; edit { n }; sel = id; look(n) }
    fun remove() { val k = clip ?: return; if ((p?.clips?.size ?: 0) <= 1) { tell("هذا آخر مقطع في المشروع"); return }; edit { Edit.delete(it, k.id) } }
    fun trimHere(start: Boolean) { val k = clip ?: return; val s = tl.slot(k.id) ?: return; if (pos !in s.start..s.end) { tell("حرّك المؤشر إلى داخل المقطع المحدّد"); return }; val x = tl.source(s, pos); if (if (start) k.outMs - x < 200 else x - k.inMs < 200) { tell("المقطع سيصبح أقصر من اللازم"); return }
        edit { Edit.put(it, if (start) Edit.trim(k, x, k.outMs) else Edit.trim(k, k.inMs, x)) }; p?.let { look(it) } }
    fun refreshThumbs() { p?.let { look(it) } }

    fun music(u: Uri) = work("جارٍ البحث عن الإيقاع") { val q = p ?: return@work; val m = withContext(io) { Media.music(c, u, Store.dir(c, q.id)) }; edit { it.copy(music = m) }
        val b = withContext(Dispatchers.Default) { Media.sound(c, m.uri, Beats.RATE, 0, minOf(m.durMs, 240_000))?.let { Beats.find(it) } ?: emptyList() }; p?.let { n -> if (n.music?.uri == m.uri) show(n.copy(music = n.music.copy(beats = b))) } }

    // captions
    val hear = MutableStateFlow<Hear>(Hear.Idle); private var hearing: Job? = null; @Volatile private var stopHear = false
    fun caption(m: Model, words: String) {
        val q = p ?: return; if (hear.value is Hear.On) return; val todo = q.clips.filter { !it.photo && it.hasAudio && it.id !in lost }; if (todo.isEmpty()) { tell("لا يوجد صوت في المقاطع"); return }
        stopHear = false; hear.value = Hear.On(0); preview?.pause()
        hearing = viewModelScope.launch {
            try {
                val total = todo.sumOf { it.outMs - it.inMs }.toFloat(); var before = 0f; val cues = ArrayList<Cue>()
                withContext(Dispatchers.Default) { for (k in todo) { val len = (k.outMs - k.inMs) / total
                    val ws = Captions.hear(c, k, m, words, { stopHear || !isActive }, { while (!visible && !stopHear && isActive) Thread.sleep(300) }) { f -> hear.value = Hear.On(((before + f * len) * 100).toInt().coerceAtMost(99)) }
                    before += len; cues += Lines.group(ws, k.id) { Media.id() } } }
                if (cues.isEmpty()) tell("لم نجد كلامًا واضحًا في المقاطع") else { val ids = todo.map { it.id }.toSet(); edit { n -> n.copy(cues = n.cues.filter { !(it.auto && it.clip in ids) } + cues) }; tell("كُتب الكلام، راجعه قبل النشر") }
            } catch (e: Captions.Stopped) { } catch (e: CancellationException) { throw e } catch (e: Media.Bad) { tell(e.say) } catch (e: OutOfMemoryError) { tell("الذاكرة غير كافية لهذا المحرك") } finally { hear.value = Hear.Idle }
        }.also { it.invokeOnCompletion { stopHear = true; runCatching { Whisper.nStop(true) } } }
    }
    fun stopCaption() { stopHear = true; viewModelScope.launch(Dispatchers.Default) { runCatching { Whisper.nStop(true) } } }
    fun newText(s: String) { val t = s.trim(); if (t.isEmpty()) return; val a = pos.coerceAtMost(maxOf(0, tl.total - 500)); val b = minOf(tl.total, a + 3000); edit { it.copy(cues = it.cues + Cue(Media.id(), null, a, b, listOf(Word(t, a, b))).withText(t).let { q -> q.copy(words = q.words.mapIndexed { i, w -> val st = minOf(350L, (b - a) / maxOf(1, q.words.size)); w.copy(a = a + i * st, b = if (i == q.words.lastIndex) b else a + (i + 1) * st) }) }) } }

    // ---------- pictures through the same looks ----------
    suspend fun look(b: Bitmap, w: Int, h: Int, s: Shot): Bitmap = withContext(gl) { val g = pic ?: GlPic().also { pic = it }; g.draw(b, w, h, s) }
    /** How a transition looks at its middle, between these two clips. */
    suspend fun transTile(a: Bitmap, b: Bitmap, id: String): Bitmap { val x = look(a, 144, 144, Shot(1f, trans = listOf(Triple(id, .45f, 0)))); val y = look(b, 144, 144, Shot(1f, trans = listOf(Triple(id, .45f, 1)))); return withContext(Dispatchers.Default) { mix(x, y) } }
    /** GL hands back plain colour beside its see-through part, as the video compositor expects it. */
    private fun mix(x: Bitmap, y: Bitmap): Bitmap { val n = x.width * x.height; val p = IntArray(n); val q = IntArray(n); x.getPixels(p, 0, x.width, 0, 0, x.width, x.height); y.getPixels(q, 0, x.width, 0, 0, x.width, x.height); for (i in 0 until n) if (q[i] ushr 24 > 127) p[i] = q[i] or (255 shl 24) else p[i] = p[i] or (255 shl 24); return Bitmap.createBitmap(p, x.width, x.height, Bitmap.Config.ARGB_8888) }
    val tiles = mutableStateMapOf<String, Bitmap>(); private var tileJob: Job? = null
    /** Samples of every filter or effect on the frame in view. */
    fun tiles(kind: String, src: Bitmap) { tileJob?.cancel(); tileJob = viewModelScope.launch { for (f in FxBook.of(kind)) { val b = look(src, 144, 144, if (kind == "filter") Shot(1.2f, filter = f.id, filterK = .9f) else Shot(1.23f, effect = f.id, effectK = .9f, beat = .8f)); tiles["$kind/${f.id}"] = b } } }

    var cardMode by mutableStateOf(false)
    val photo = PhotoWork(this)
    fun trim() { viewModelScope.launch(gl) { pic?.close(); pic = null } }
    override fun onCleared() { preview?.release(); runCatching { Whisper.nStop(true) } }
}

/** One photo being edited: heavy steps make a new base picture, light ones stay adjustable until saving. */
class PhotoWork(private val vm: Vm) {
    private val c get() = vm.getApplication<Application>()
    data class Step(val base: Bitmap, val filter: String?, val k: Float, val adjust: Adjust, val turn: Int, val mask: Bitmap?)
    var step by mutableStateOf<Step?>(null); private set
    private val back = ArrayDeque<Step>(); var canUndo by mutableStateOf(false); private set; var original: Bitmap? = null; private set; var dirty = false
    var shown by mutableStateOf<Bitmap?>(null); private set; private var job: Job? = null
    val session get() = File(c.filesDir, "photo-session.png")

    fun open(u: Uri) = vm.work("جارٍ فتح الصورة") { val b = withContext(vm.io) { Media.photo(c, u, 3000) }; start(b, false) }
    fun start(b: Bitmap, d: Boolean) { back.clear(); canUndo = false; original = b; step = Step(b, null, .85f, Adjust(), 0, null); dirty = d; vm.tiles.clear(); vm.screen = Screen.Photo; render(); vm.viewModelScope.launch { val s = Bitmap.createScaledBitmap(b, 256 * b.width / maxOf(b.width, b.height), 256 * b.height / maxOf(b.width, b.height), true); vm.tiles("filter", s) } }
    fun mark() { step?.let { back.addLast(it); while (back.size > 8) back.removeFirst(); canUndo = true; dirty = true } }
    fun set(f: (Step) -> Step) { step = step?.let(f); render() }
    fun edit(f: (Step) -> Step) { mark(); set(f) }
    fun undo() { back.removeLastOrNull()?.let { step = it; canUndo = back.isNotEmpty(); render() } }
    private fun shot(s: Step) = Shot(1f, s.turn, true, s.filter, s.k, adjust = s.adjust)
    private fun size(s: Step, max: Int): Pair<Int, Int> { val (w, h) = if (s.turn % 180 != 0) s.base.height to s.base.width else s.base.width to s.base.height; val k = minOf(1f, max.toFloat() / maxOf(w, h)); return maxOf(1, (w * k).toInt()) to maxOf(1, (h * k).toInt()) }
    private fun render() { val s = step ?: return; job?.cancel(); job = vm.viewModelScope.launch { val (w, h) = size(s, 1400); shown = vm.look(s.base, w, h, shot(s)) } }
    /** The photo at full size with everything on it. */
    suspend fun full(s: Step = step!!): Bitmap = if (s.filter == null && s.adjust.none && s.turn == 0) s.base else { val (w, h) = size(s, 4000); vm.look(s.base, w, h, shot(s)) }
    /** Bakes the light steps in, so a heavy one can work on what is seen. */
    suspend fun bake(): Step { val s = step!!; val b = full(s); return if (b === s.base) s else Step(b, null, .85f, Adjust(), 0, null) }

    fun erase(paint: Bitmap) = vm.work("جارٍ مسح العنصر") { val s = bake(); val m = withContext(Dispatchers.Default) { if (paint.width != s.base.width) Bitmap.createScaledBitmap(paint, s.base.width, s.base.height, true) else paint }; val o = withContext(Dispatchers.Default) { Vision.erase(c, s.base, m) }; mark(); step = s.copy(base = o); render() }
    fun crop(l: Float, t: Float, r: Float, b: Float) = vm.work("جارٍ قص الصورة") { val s = bake(); val W = s.base.width; val H = s.base.height; val x = (l * W).toInt().coerceIn(0, W - 16); val y = (t * H).toInt().coerceIn(0, H - 16); val o = Bitmap.createBitmap(s.base, x, y, ((r - l) * W).toInt().coerceIn(16, W - x), ((b - t) * H).toInt().coerceIn(16, H - y)); mark(); step = s.copy(base = o); render() }
    fun save(share: (Uri) -> Unit = {}) = vm.work("جارٍ حفظ الصورة") { val b = full(); val u = withContext(vm.io) { Media.savePhoto(c, b, false) }; dirty = false; session.delete(); vm.tell("حُفظت الصورة في المعرض، ألبوم «${Media.ALBUM}»"); share(u) }

    // ----- cutting the product out
    var cutMask by mutableStateOf<Bitmap?>(null); private set; var cutBase by mutableStateOf<Bitmap?>(null); private set; var lifted by mutableStateOf<Bitmap?>(null); private set; var maskTick by mutableIntStateOf(0)
    private val masks = ArrayDeque<Bitmap>(); var canUnmask by mutableStateOf(false); private set
    fun cut(box: android.graphics.RectF?) = vm.work("جارٍ إزالة الخلفية") { val s = bake(); val m = withContext(Dispatchers.Default) { Vision.cut(c, s.base, box) }; if (withContext(Dispatchers.Default) { Vision.covered(m) } < .004f) throw Media.Bad("لم نجد البضاعة بوضوح. ارسم المربع حولها مباشرة، أو صوّرها على خلفية أهدأ"); cutBase = s.base; cutMask = m; masks.clear(); canUnmask = false; maskTick++ }
    fun maskMark() { cutMask?.let { masks.addLast(it.copy(Bitmap.Config.ARGB_8888, true)); while (masks.size > 8) masks.removeFirst(); canUnmask = true } }
    fun maskUndo() { masks.removeLastOrNull()?.let { cutMask = it; canUnmask = masks.isNotEmpty(); maskTick++ } }
    fun dropCut() { cutMask = null; cutBase = null; masks.clear(); canUnmask = false }
    fun lift(then: (Bitmap) -> Unit) = vm.work("جارٍ تجهيز البضاعة") { val b = cutBase ?: return@work; val m = cutMask ?: return@work; val o = withContext(Dispatchers.Default) { Vision.lift(b, m) } ?: throw Media.Bad("لم يبقَ شيء من البضاعة، تراجع خطوة"); lifted = o; then(o) }
    fun savePng() = lift { o -> vm.viewModelScope.launch { try { withContext(vm.io) { Media.savePhoto(c, o, true) }; vm.tell("حُفظت البضاعة بخلفية شفافة") } catch (e: Media.Bad) { vm.tell(e.say) } } }

    /** The app may be closed by the system while a photo is open: keep it. */
    fun keep() { val s = step ?: return; if (!dirty || vm.screen != Screen.Photo) return; vm.viewModelScope.launch { val b = full(s); withContext(vm.io + NonCancellable) { val t = File(session.path + ".part"); t.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 96, it) }; t.renameTo(session) } } }
    fun resume() = vm.work("جارٍ استعادة الصورة") { val b = withContext(vm.io) { Media.photo(c, Uri.fromFile(session), 3000) }; start(b, true) }
    fun close() { session.delete(); dropCut(); step = null; shown = null; original = null; back.clear(); lifted = null; vm.screen = Screen.Home; vm.home(); vm.trim() }
}
