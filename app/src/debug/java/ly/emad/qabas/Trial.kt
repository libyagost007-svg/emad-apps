package ly.emad.qabas

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log

/** Only in the test build: which ways out of half a screen lead back to the front. The way is chosen by a file, since a side panel opens an app without any words. */
class Trial : Activity() {
    private val h = Handler(Looper.getMainLooper()); private fun say(s: String) = Log.i("TRIAL", s)
    override fun onCreate(b: Bundle?) { super.onCreate(b); val back = intent.getStringExtra("back"); val v = android.widget.TextView(this); v.text = back ?: "half"; v.textSize = 40f; v.setTextColor(-0x10000); v.gravity = 17; setContentView(v)
        if (back != null) { say("$back BACK in front, half=$isInMultiWindowMode"); return }
        val m = runCatching { java.io.File(getExternalFilesDir(null), "way").readText().trim() }.getOrDefault(""); val app = applicationContext; say("$m opened half=$isInMultiWindowMode"); fun again(ms: Long) = Handler(Looper.getMainLooper()).postDelayed({ say("$m starts"); runCatching { app.startActivity(Intent(app, Trial::class.java).putExtra("back", m).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.onFailure { say("$m threw $it") } }, ms)
        h.postDelayed({ when (m) { "remove" -> { finishAndRemoveTask(); again(600) }; "late" -> { finishAndRemoveTask(); again(12_000) }; "back" -> { moveTaskToBack(true); again(600) }; "backlate" -> { moveTaskToBack(true); again(12_000) }
            "front" -> again(0)
            "full" -> if (android.os.Build.VERSION.SDK_INT >= 34) { requestFullscreenMode(FULLSCREEN_MODE_REQUEST_ENTER, object : android.os.OutcomeReceiver<Void, Throwable> { override fun onResult(r: Void?) { say("full yes"); h.postDelayed({ say("full after, half=$isInMultiWindowMode ${windowManager.currentWindowMetrics.bounds}") }, 1500) }; override fun onError(e: Throwable) { say("full no $e") } }) } } }, 1200) }
    override fun onStop() { super.onStop(); say("stop") }
}
