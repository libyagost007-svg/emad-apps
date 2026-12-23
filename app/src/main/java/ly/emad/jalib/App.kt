package ly.emad.jalib

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.concurrent.thread

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        ctx = this
        Prefs.load(this)
        Library.load(this)
        Queue.load(this)
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH_DL, "التحميلات", NotificationManager.IMPORTANCE_LOW))
        nm.createNotificationChannel(NotificationChannel(CH_DONE, "اكتمال التحميل", NotificationManager.IMPORTANCE_DEFAULT))
        nm.createNotificationChannel(NotificationChannel(CH_BUBBLE, "الفقاعة العائمة", NotificationManager.IMPORTANCE_MIN))
        // تجهيز المحرك من البداية حتى يكون أول جلب سريعًا
        thread(name = "engine-init") { runCatching { Engine.init(this) }; Engine.autoUpdate(this) }
        if (Queue.jobs.any { it.state == St.QUEUED || it.state == St.WAITING }) DownloadService.kick(this)
        if (Prefs.bubble && android.provider.Settings.canDrawOverlays(this)) BubbleService.start(this)
    }

    companion object {
        lateinit var ctx: Context
        const val CH_DL = "dl"
        const val CH_DONE = "done"
        const val CH_BUBBLE = "bubble"
    }
}

/** الإعدادات: محفوظة في الجهاز ومربوطة بالواجهة مباشرة. */
object Prefs {
    private lateinit var sp: android.content.SharedPreferences
    var wifiOnly by mutableStateOf(false); private set
    var subs by mutableStateOf(true); private set
    var audioFmt by mutableStateOf("mp3"); private set
    var bubble by mutableStateOf(false); private set
    var lock by mutableStateOf(false); private set
    var wifiLimit by mutableStateOf(0); private set          // بالميقا: 0 = كل التحميلات تستنى الواي فاي
    var hideVideos by mutableStateOf(false); private set     // فيديوهات جالب مخفية من المعرض
    var statusAuto by mutableStateOf(false); private set     // يحفظ الحالات الجديدة لما يفتح جالب
    var statusTrees by mutableStateOf<Set<String>>(emptySet()); private set
    var lastClip: String
        get() = sp.getString("lastclip", "")!!
        set(v) { sp.edit().putString("lastclip", v).apply() }

    fun load(c: Context) {
        sp = c.getSharedPreferences("prefs", Context.MODE_PRIVATE)
        wifiOnly = sp.getBoolean("wifi", false); subs = sp.getBoolean("subs", true)
        audioFmt = sp.getString("afmt", "mp3")!!; bubble = sp.getBoolean("bubble", false); lock = sp.getBoolean("lock", false)
        wifiLimit = sp.getInt("wlimit", 0); hideVideos = sp.getBoolean("hidev", false); statusAuto = sp.getBoolean("sauto", false)
        statusTrees = sp.getStringSet("strees", emptySet())!!.toSet()
    }
    fun saveWifi(v: Boolean) { wifiOnly = v; sp.edit().putBoolean("wifi", v).apply() }
    fun saveSubs(v: Boolean) { subs = v; sp.edit().putBoolean("subs", v).apply() }
    fun saveAudio(v: String) { audioFmt = v; sp.edit().putString("afmt", v).apply() }
    fun saveBubble(v: Boolean) { bubble = v; sp.edit().putBoolean("bubble", v).apply() }
    fun saveLock(v: Boolean) { lock = v; sp.edit().putBoolean("lock", v).apply() }
    fun saveWifiLimit(v: Int) { wifiLimit = v; sp.edit().putInt("wlimit", v).apply() }
    fun saveHideVideos(v: Boolean) { hideVideos = v; sp.edit().putBoolean("hidev", v).apply() }
    fun saveStatusAuto(v: Boolean) { statusAuto = v; sp.edit().putBoolean("sauto", v).apply() }
    fun saveStatusTrees(v: Set<String>) { statusTrees = v; sp.edit().putStringSet("strees", v).apply() }
    fun savedStatuses(): Set<String> = sp.getStringSet("ssaved", emptySet())!!.toSet()
    @Synchronized fun markSaved(keys: Collection<String>) { sp.edit().putStringSet("ssaved", savedStatuses() + keys).commit() }
}
