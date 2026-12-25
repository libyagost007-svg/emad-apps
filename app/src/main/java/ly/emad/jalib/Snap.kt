package ly.emad.jalib

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.View
import android.webkit.CookieManager
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import org.json.JSONObject
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * قصص سناب شات العامة. المحرك (yt-dlp) ما يعرفش روابط القصص (يعرف /spotlight/ بس، وحتى هذي انكسرت)، وسناب يرفض اتصاله
 * من بصمته (403). جربناها في كروم حقيقي: رابط المشاركة /add/<حساب>/<رقم اللقطة> يفتح نفس اللقطة ويشغّلها، وملفها من sc-cdn
 * يتحمل عادي بعدها. لهذا نفتحوا الصفحة في متصفح مخفي (نفس محرك كروم)، نقروا رابط اللقطة من الصفحة، ونسكروه على طول.
 * ما فيش دخول لأي حساب: العام بس.
 */
object Snap {
    private val HOSTS = setOf("snapchat.com", "www.snapchat.com", "t.snapchat.com", "story.snapchat.com", "m.snapchat.com")
    private val ID = Regex("""snapchat\.com/(?:add/|@)([^/?#]+)/([A-Za-z0-9_-]{20,})""")
    private val AT = Regex("""snapchat\.com/@([^/?#]+)(?:/([A-Za-z0-9_-]{20,}))?""")

    /** روابط سناب اللي نفتحوها بالمتصفح المخفي (كل شي ما عدا صفحات الحسابات والدخول). */
    fun handles(url: String): Boolean {
        val u = runCatching { Uri.parse(url.trim()) }.getOrNull() ?: return false
        val host = u.host?.lowercase() ?: return false
        if (host !in HOSTS) return false
        val p = u.path ?: ""
        return !(p.startsWith("/accounts") || p.startsWith("/download") || p.startsWith("/lens") || p.startsWith("/unlock"))
    }

    /** رقم اللقطة اللي في رابط المشاركة (لو فيه). */
    fun wantedId(url: String): String? = ID.find(url)?.groupValues?.get(2)
    fun userOf(url: String): String? = ID.find(url)?.groupValues?.get(1) ?: AT.find(url)?.groupValues?.get(1)
        ?: Regex("""snapchat\.com/add/([^/?#]+)""").find(url)?.groupValues?.get(1)
    private fun idOf(url: String): String? = AT.find(url)?.groupValues?.getOrNull(2)?.ifBlank { null }

    /** للاختبار: يرجّع ردود جاهزة بدل الموقع. */
    @Volatile var hook: ((String) -> Info)? = null
    /** للاختبار والسجل: آخر محاولة (المتصفح، الرد، هل شلنا ترويسة التطبيق). */
    @Volatile var last = ""

    /** نفس اللي يبعته كروم العادي (من غير اسم الجهاز ولا علامة المتصفح المدمج)، بنفس رقم نسخة كروم اللي في الجوال. */
    fun chromeUa(c: Context, major: Int? = null): String {
        val v = major ?: Regex("Chrome/(\\d+)").find(android.webkit.WebSettings.getDefaultUserAgent(c))?.groupValues?.get(1)?.toIntOrNull() ?: 131
        return "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/$v.0.0.0 Mobile Safari/537.36"
    }

    private const val JS = "(function(){document.querySelectorAll('video').forEach(function(v){v.muted=true;});" +
        "var v=document.querySelector('video'),vs=v?(v.currentSrc||v.src||''):'';" +
        "var best=null,ba=0;Array.prototype.forEach.call(document.images,function(i){var s=i.currentSrc||i.src||'';" +
        "if(s.indexOf('sc-cdn')<0||i.naturalWidth<480||i.naturalHeight<i.naturalWidth)return;var a=i.naturalWidth*i.naturalHeight;if(a>ba){ba=a;best=i;}});" +
        "return JSON.stringify({url:location.href,hasv:!!v,video:vs,vh:v?v.videoHeight:0,poster:v?(v.poster||''):''," +
        "img:best?(best.currentSrc||best.src):'',iw:best?best.naturalWidth:0,ih:best?best.naturalHeight:0,title:document.title||''});})()"
    // نفتحوا القصة لو الصفحة ما شغلتهاش وحدها، ونمشوا للقطة الجاية (ضغطة في يمين الشاشة زي الصبع)
    private const val OPEN = "(function(){var e=document.querySelector('[data-testid*=\"story\"]');if(e){e.click();return 1}return 0})()"
    private const val NEXT = "(function(){var x=innerWidth*0.9,y=innerHeight*0.5,e=document.elementFromPoint(x,y);if(!e)return 0;" +
        "['pointerdown','mousedown','pointerup','mouseup','click'].forEach(function(t){e.dispatchEvent(new MouseEvent(t,{bubbles:true,cancelable:true,clientX:x,clientY:y,view:window}))});return 1})()"

    /**
     * الطريق السريع (1.6): صفحة الحساب نفسها فيها قائمة القصة كاملة (رقم كل لقطة ونوعها ورابط ملفها) في بيانات الصفحة
     * (self.__next_f)، من غير ما يشتغل أي سكربت ولا تترسم الصفحة. قسناها في كروم: نفس الأرقام اللي يوصلها التنقل لقطة لقطة.
     * فنحمّلوا ملف الصفحة بس (نمنعوا السكربتات والصور والخطوط والفيديو) ونقروا القائمة: أخف بكثير على نت بطيء،
     * وما فيش تنقل. لو شكل البيانات تبدل يوم، نرجعوا للطريقة القديمة (التنقل) وحدنا.
     */
    private fun listJs(user: String) = """(function(u){try{
var s=(self.__next_f||[]).map(function(x){return (x&&typeof x[1]==='string')?x[1]:''}).join('');
if(s.length<1000)return JSON.stringify({err:'nodata'});
function arr(st){var d=0,i=st,q=false,e=false;for(;i<s.length;i++){var c=s[i];if(q){if(e)e=false;else if(c=='\\')e=true;else if(c=='"')q=false;continue}
if(c=='"')q=true;else if(c=='['||c=='{')d++;else if(c==']'||c=='}'){d--;if(d==0){i++;break}}}return JSON.parse(s.substring(st,i))}
function map(it){return it.map(function(x){return {k:x.kind||'',id:x.id||'',src:x.src||'',poster:x.posterSrc||''}})}
var key='"sequence":{"items":';
var all=[],p=0;while(true){var a=s.indexOf(key+'[',p);if(a<0)break;try{all=all.concat(map(arr(a+key.length)))}catch(e){}p=a+key.length}
var b=s.toLowerCase().indexOf('"snappathbase":"/@'+u.toLowerCase()+'"');
if(b<0)return JSON.stringify({nostory:true,all:all});
var a=s.lastIndexOf(key+'[',b);
if(a<0)return JSON.stringify({err:'noseq',all:all});
var it=arr(a+key.length);
var t=s.substring(Math.max(0,b-300),b),k=t.lastIndexOf('"title":"'),ti=k>=0?t.substring(k+9,t.indexOf('"',k+9)):'';
return JSON.stringify({title:ti,items:map(it),all:all});
}catch(err){return JSON.stringify({err:String(err)})}})('USER')""".replace("USER", user.replace("'", "").replace("\\", ""))

    /** للاختبار: كل أرقام اللقطات اللي لقاها الطريق السريع في الصفحة (القصة الحالية والقصص المثبتة). */
    @Volatile var lastAllIds: List<String> = emptyList()

    /** للاختبار: يفرض الطريقة القديمة (التنقل لقطة لقطة) عشان نقارنوا الاثنين. */
    @Volatile var forceWalk = false

    private data class Snapshot(val id: String, val video: String, val image: String, val w: Int, val h: Int, val poster: String)

    /**
     * يفتح الرابط ويرجّع اللقطة (أو لقطات القصة لو الرابط لحساب). يشتغل في الخلفية بس (ينتظر المتصفح في الخيط الرئيسي).
     * الأخطاء: SNAP:ended (القصة انتهت)، SNAP:nostory، SNAP:nouser، SNAP:timeout، وأخطاء النت الحقيقية بنصها (net::ERR_…).
     */
    fun info(c: Context, url: String, limitMs: Long = 0): Info {
        hook?.let { return it(url) }
        check(Looper.myLooper() != Looper.getMainLooper()) { "Snap.info في الخيط الرئيسي" }
        // بلا نت: نقولوها على طول (المتصفح ممكن يعرض نسخة قديمة من ذاكرته وكأن النت شغال)
        val cm = c.getSystemService(android.net.ConnectivityManager::class.java)
        val caps = cm?.getNetworkCapabilities(cm.activeNetwork)
        if (caps == null || !caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)) throw RuntimeException("Snapchat: net::ERR_INTERNET_DISCONNECTED")
        val wanted = wantedId(url)
        val profile = wanted == null && !url.contains("/spotlight/")
        // رابط المشاركة: صفحة المشاركة تخلي الرقم المطلوب في الرابط حتى لو اللقطة انتهت وتعرض غيرها (قسناها في متصفح الجوال)،
        // فنفتحوا صفحة الحساب ونمشوا في قصته لين نلقوا نفس الرقم. لو خلصت القصة وما لقيناهش: انتهت
        val timeoutMs = if (limitMs > 0) limitMs else if (wanted != null) 120_000L else 45_000L   // البحث في القصة ياخذ وقت أكثر
        val open = if (wanted != null) userOf(url)?.let { "https://www.snapchat.com/@$it" } ?: url else url
        val main = Handler(Looper.getMainLooper())
        val done = CountDownLatch(1)
        var result: Info? = null; var error: String? = null
        val got = LinkedHashMap<String, Snapshot>()
        var title = ""
        var retried = false; var refusedAt = 0L; var imageOnly = 0; var matchSince = 0L
        var web: WebView? = null
        val start = System.currentTimeMillis()

        var tPage = 0L; var tFirst = 0L; var steps = 0
        val fastUser = userOf(url)
        var fast = !forceWalk && fastUser != null && !url.contains("/spotlight/")
        var fastTried = false
        var reloaded = false
        var status = 0
        fun finish(i: Info?, e: String?) { if (done.count == 0L) return; result = i; error = e
            val now = System.currentTimeMillis()
            Speed.put(mapOf("fast" to (if (fast) 1L else 0L), "page" to (if (tPage > 0) tPage - start else -1), "first" to (if (tFirst > 0) tFirst - start else -1), "steps" to steps.toLong(), "total" to now - start))
            done.countDown() }
        fun build(): Info {
            val user = userOf(web?.url ?: url) ?: userOf(url) ?: "سناب"
            val list = got.values.toList()
            fun entry(n: Int, s: Snapshot) = Entry("https://www.snapchat.com/@$user/${s.id}", (if (s.video.isNotEmpty()) "فيديو" else "صورة") + " $n · $user",
                0, image = s.video.isEmpty(), thumb = s.image.ifEmpty { s.poster.ifEmpty { null } }, imageUrl = s.video.ifEmpty { s.image })
            if (list.size == 1 || !profile) {
                val s = list.first()
                val t = "قصة $user"
                return if (s.video.isEmpty()) Info(url, t, s.image, 0, "snapchat", emptyList(), 0, false, image = true, imageUrl = s.image, imageW = s.w, imageH = s.h)
                else Info(url, t, s.poster.ifEmpty { null }, 0, "snapchat", listOf(Quality(s.h, 0)), 0, false, imageUrl = s.video)
            }
            return Info(url, "قصة $user (${list.size})", list.first().let { it.image.ifEmpty { it.poster.ifEmpty { null } } }, 0, "snapchat",
                emptyList(), 0, false, playlist = true, entries = list.mapIndexed { i, s -> entry(i + 1, s) })
        }

        /** قراءة قائمة القصة من بيانات الصفحة. لو ما نقراتش، نرجعوا للتنقل من غير منع (الصفحة كاملة). */
        fun fallback(v: WebView) { android.util.Log.w("jalib", "snap fast path failed: $last"); fast = false; got.clear(); v.loadUrl(open.trim()) }
        fun fastResult(v: WebView, raw: String?) {
            if (done.count == 0L) return
            val o = runCatching { JSONObject(JSONObject("{\"v\":$raw}").getString("v")) }.getOrNull()
            val items = o?.optJSONArray("items")
            val all = o?.optJSONArray("all")
            last += " fast=${o?.let { if (items != null) "items:${items.length()} all:${all?.length()}" else if (it.optBoolean("nostory")) "nostory all:${all?.length()}" else it.optString("err") } ?: "null"}"
            fun snap(x: JSONObject): Snapshot? {
                val id = x.optString("id"); val src = x.optString("src")
                if (id.length < 10 || !src.startsWith("http")) return null
                val video = x.optString("k") == "video"
                return Snapshot(id, if (video) src else "", if (video) "" else src, 0, 0, x.optString("poster"))
            }
            val allSnaps = LinkedHashMap<String, Snapshot>()
            if (all != null) for (k in 0 until all.length()) snap(all.getJSONObject(k))?.let { allSnaps.putIfAbsent(it.id, it) }
            if (items != null) for (k in 0 until items.length()) snap(items.getJSONObject(k))?.let { allSnaps.putIfAbsent(it.id, it) }
            lastAllIds = allSnaps.keys.toList()
            title = o?.optString("title") ?: ""
            when {
                // رابط مشاركة: نلقوه في أي قصة في الصفحة (الحالية أو المثبتة). لو مش موجود، نتأكدوا بالطريقة القديمة قبل ما نقولوا انتهت
                // صفحة قديمة من الذاكرة (قسناها 12-25: لقطة 31 مش في القائمة أول مرة وموجودة في الثانية): نعاودوا تحميلها مرة من الموقع قبل التنقل
                wanted != null -> allSnaps[wanted]?.let { got[wanted] = it; tFirst = System.currentTimeMillis(); finish(build(), null) } ?: if (!reloaded) {
                    reloaded = true; fastTried = false; last += " reload"
                    v.settings.cacheMode = android.webkit.WebSettings.LOAD_NO_CACHE
                    val u = open.trim(); v.loadUrl(u + (if (u.contains('?')) "&" else "?") + "r=" + System.currentTimeMillis())
                } else fallback(v)
                items != null && items.length() > 0 -> {
                    tFirst = System.currentTimeMillis()
                    for (k in 0 until items.length()) snap(items.getJSONObject(k))?.let { got[it.id] = it }
                    if (got.isEmpty()) fallback(v) else finish(build(), null)
                }
                o != null && o.optBoolean("nostory") -> finish(null, "SNAP:nostory")
                else -> fallback(v)
            }
        }

        @SuppressLint("SetJavaScriptEnabled")
        fun open() {
            val w = WebView(c.applicationContext)
            web = w
            w.settings.javaScriptEnabled = true; w.settings.domStorageEnabled = true
            w.settings.mediaPlaybackRequiresUserGesture = false
            w.settings.cacheMode = android.webkit.WebSettings.LOAD_NO_CACHE   // القصة تتبدل: دايماً الجديدة، مش نسخة قديمة
            w.settings.userAgentString = chromeUa(c)
            // المتصفح المدمج يبعت اسم التطبيق في ترويسة X-Requested-With: نشيلوها لو المتصفح يسمح (زي كروم العادي)
            val noXrw = androidx.webkit.WebViewFeature.isFeatureSupported(androidx.webkit.WebViewFeature.REQUESTED_WITH_HEADER_ALLOW_LIST)
            if (noXrw) androidx.webkit.WebSettingsCompat.setRequestedWithHeaderOriginAllowList(w.settings, emptySet())
            last = "ua=${w.settings.userAgentString} default=${android.webkit.WebSettings.getDefaultUserAgent(c)} noXrw=$noXrw"
            CookieManager.getInstance().setAcceptCookie(true)
            // ما تنعرضش على الشاشة، بس لازم يكون لها حجم جوال باش الصفحة ترسم القصة
            val dm = c.resources.displayMetrics
            w.measure(View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(dm.heightPixels, View.MeasureSpec.EXACTLY))
            w.layout(0, 0, dm.widthPixels, dm.heightPixels)
            w.webViewClient = object : WebViewClient() {
                override fun onReceivedError(v: WebView?, r: WebResourceRequest?, e: WebResourceError?) {
                    if (r?.isForMainFrame == true) finish(null, "Snapchat: net::${e?.description ?: "ERR_FAILED"}")
                }
                override fun onReceivedHttpError(v: WebView?, r: WebResourceRequest?, e: WebResourceResponse?) {
                    if (r?.isForMainFrame != true) return
                    status = e?.statusCode ?: 0
                    last += " http=${e?.statusCode} on ${r.url}"
                    when (e?.statusCode) {
                        404 -> finish(null, "SNAP:nouser")
                        // رفض: نعاودوا مرة بنسخة كروم حديثة (لو نسخة المتصفح في الجوال قديمة). لو رفض ثاني نقولوا رفض
                        // (onReceivedHttpError ما يجيش مرتين أحياناً، فالاستطلاع يوقف بعد 12 ثانية من الرفض)
                        403, 429 -> if (!retried) { retried = true; v?.post { fastTried = false; v.settings.userAgentString = chromeUa(c, 131); v.loadUrl(open.trim()) } }
                                    else finish(null, "Snapchat: HTTP Error ${e.statusCode}")
                    }
                    if (e?.statusCode == 403 || e?.statusCode == 429) refusedAt = System.currentTimeMillis()
                }
                override fun onPageCommitVisible(v: WebView?, u: String?) { if (tPage == 0L) tPage = System.currentTimeMillis() }
                override fun onPageStarted(v: WebView?, u: String?, f: android.graphics.Bitmap?) { status = 0 }
                // الطريق السريع: ملف الصفحة بس، وكل شي ثاني (سكربتات، صور، خطوط، فيديو) ما يتحمّلش
                override fun shouldInterceptRequest(v: WebView?, r: WebResourceRequest?): WebResourceResponse? =
                    if (fast && r?.isForMainFrame == false) WebResourceResponse("text/plain", "utf-8", java.io.ByteArrayInputStream(ByteArray(0))) else null
                override fun onPageFinished(v: WebView?, u: String?) {
                    if (!fast || fastTried || done.count == 0L || v == null || status >= 400) return
                    fastTried = true
                    if (tPage == 0L) tPage = System.currentTimeMillis()
                    v.evaluateJavascript(listJs(fastUser!!)) { raw -> fastResult(v, raw) }
                }
                // روابط تفتح تطبيق سناب: ما نطلعوش
                override fun shouldOverrideUrlLoading(v: WebView?, r: WebResourceRequest?) = r?.url?.scheme.let { it != "http" && it != "https" }
            }
            w.loadUrl(open.trim())
        }

        var opened = false; var lastNew = 0L; var mismatch = 0L
        val owner = userOf(url)?.lowercase()
        val poll = object : Runnable {
            override fun run() {
                if (done.count == 0L) return
                val w = web ?: return
                val el = System.currentTimeMillis() - start
                if (el > timeoutMs) { if (got.isNotEmpty() && wanted == null) finish(build(), null) else finish(null, "SNAP:timeout"); return }
                // سناب رفض (حتى بعد المحاولة الثانية) وما بان شي: نقولوا رفض بدل ما نستنوا للآخر
                if (refusedAt > 0 && got.isEmpty() && System.currentTimeMillis() - refusedAt > 12_000) { finish(null, "Snapchat: HTTP Error 403"); return }
                // الطريق السريع شغال: التنقل ما يبداش إلا لو رجعنا للطريقة القديمة
                if (fast) { main.postDelayed(this, 500); return }
                w.evaluateJavascript(JS) { raw ->
                    if (done.count == 0L) return@evaluateJavascript
                    val o = runCatching { JSONObject(JSONObject("{\"v\":$raw}").getString("v")) }.getOrNull()
                    if (o != null) {
                        title = o?.optString("title") ?: ""
                        val pageUser = userOf(o.optString("url"))?.lowercase()
                        // بعد آخر لقطة سناب ممكن يفتح قصة حساب ثاني: ما ناخذوهاش
                        val id = idOf(o.optString("url")).takeIf { owner == null || pageUser == null || pageUser == owner }
                        val video = o.optString("video").takeIf { it.startsWith("http") } ?: ""
                        var img = o.optString("img").takeIf { it.startsWith("http") } ?: ""
                        // لقطة الفيديو ترسم صورة قبل ما الفيديو يتحمل: الصورة ما تنحسبش لقطة صورة إلا لو ما فيش فيديو
                        // في الصفحة 3 مرات ورا بعض (قسناها: من غير هذا لقطة فيديو تحملت صورة)
                        if (video.isEmpty() && img.isNotEmpty()) {
                            imageOnly = if (o.optBoolean("hasv")) 0 else imageOnly + 1
                            if (imageOnly < 3) img = ""
                        } else imageOnly = 0
                        if (id != null && (video.isNotEmpty() || img.isNotEmpty())) {
                            if (tFirst == 0L) tFirst = System.currentTimeMillis()
                            if (id !in got) {
                                got[id] = Snapshot(id, video, if (video.isEmpty()) img else "", o.optInt(if (video.isEmpty()) "iw" else "vh"),
                                    if (video.isEmpty()) o.optInt("ih") else o.optInt("vh"), o.optString("poster"))
                                lastNew = System.currentTimeMillis()
                            }
                            when {
                                // رابط المشاركة: لقيناها
                                wanted != null && id == wanted -> { got.keys.retainAll(setOf(id)); finish(build(), null); return@evaluateJavascript }
                                wanted == null && !profile -> { finish(build(), null); return@evaluateJavascript }
                                // دورنا في القصة كلها (أو 5 ثواني ما تغيرتش) وما لقيناهاش: انتهت
                                wanted != null && (got.size >= 60 || System.currentTimeMillis() - lastNew > 5000) -> { finish(null, "SNAP:ended"); return@evaluateJavascript }
                                wanted != null -> { steps++; w.evaluateJavascript(NEXT, null) }
                                got.size >= 15 -> { finish(build(), null); return@evaluateJavascript }
                                // نمشوا للجاية؛ لو ما تغيرتش في 5 ثواني القصة خلصت
                                System.currentTimeMillis() - lastNew > 5000 -> { finish(build(), null); return@evaluateJavascript }
                                else -> { steps++; w.evaluateJavascript(NEXT, null) }
                            }
                        } else if (!opened && el > 6000) { opened = true; w.evaluateJavascript(OPEN, null) }
                        else if (el > 20_000 && got.isEmpty() && id == null && title.isNotEmpty()) { finish(null, if (wanted != null) "SNAP:ended" else "SNAP:nostory"); return@evaluateJavascript }
                    }
                    main.postDelayed(this, 900)
                }
            }
        }
        main.post { runCatching { open() }.onFailure { finish(null, "Snapchat: ${it.message}") }; main.postDelayed(poll, 1500) }
        val ok = done.await(timeoutMs + 10_000, TimeUnit.MILLISECONDS)
        main.post { runCatching { web?.stopLoading(); web?.destroy() }; web = null }
        if (!ok) throw RuntimeException("SNAP:timeout")
        error?.let { throw RuntimeException(it) }
        return result!!
    }
}
