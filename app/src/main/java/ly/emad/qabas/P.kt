package ly.emad.qabas

import android.content.Context

/** The few choices he makes. Nothing that was selected or copied is ever kept. */
object P {
    private fun sp(c: Context) = c.getSharedPreferences("p", Context.MODE_PRIVATE)
    /** "" = not chosen yet, "own" = the phone's assistant, "ask" = asks before each picture. */
    fun way(c: Context) = sp(c).getString("way", "")!!
    fun way(c: Context, v: String) = sp(c).edit().putString("way", v).apply()
    fun quick(c: Context) = sp(c).getBoolean("quick", false)
    fun quick(c: Context, v: Boolean) = sp(c).edit().putBoolean("quick", v).apply()
    fun direct(c: Context) = sp(c).getBoolean("direct", false)
    fun direct(c: Context, v: Boolean) = sp(c).edit().putBoolean("direct", v).apply()
    /** How long the side panel is given to slide away before the picture is taken. */
    fun wait(c: Context) = sp(c).getInt("wait", 400)
    fun wait(c: Context, v: Int) = sp(c).edit().putInt("wait", v).apply()
    /** When he was sent to the phone's page to choose the assistant; 0 = not on the way there. */
    fun sent(c: Context) = sp(c).getLong("sent", 0)
    fun sent(c: Context, v: Long) = sp(c).edit().putLong("sent", v).commit()
    /** Whether this phone has let a page come back by itself after half a screen: only seen by doing. */
    fun back(c: Context) = sp(c).getBoolean("back", false)
    fun back(c: Context, v: Boolean) { if (back(c) != v) sp(c).edit().putBoolean("back", v).apply() }
    /** Which way he takes to the double of WhatsApp: its own first page, or the phone's list. */
    fun door(c: Context) = sp(c).getBoolean("door", false)
    fun door(c: Context, v: Boolean) = sp(c).edit().putBoolean("door", v).apply()
    /** How often a short word of help was shown. */
    fun hints(c: Context, k: String) = sp(c).getInt("hint-$k", 0)
    fun hint(c: Context, k: String) = sp(c).edit().putInt("hint-$k", hints(c, k) + 1).apply()
}
