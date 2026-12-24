package ly.emad.matn.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import ly.emad.matn.model.SaveError
import ly.emad.matn.model.SaveState

/**
 * الحفظ التلقائي: بعد [QUIET] من آخر حرف، أو بعد [MAX] من أول حرف لم يُحفظ إن استمرت الكتابة.
 * إذا فشل الحفظ يبقى التغيير معلّقًا ويُعاد وحده بمهل متزايدة. لا يعمل أي مؤقّت ما دام لا يوجد تغيير.
 *
 * [take] يأخذ ما تغيّر (في خيط الشاشة)، و[write] يكتبه، و[done] يُستدعى بعد نجاح الكتابة وحده.
 */
class AutoSaver<T : Any>(
    private val scope: CoroutineScope,
    private val now: () -> Long,
    private val take: () -> T?,
    private val write: suspend (T) -> Unit,
    private val done: (T) -> Unit,
    private val reason: (Throwable) -> SaveError = { SaveError.OTHER },
) {
    private val _state = MutableStateFlow<SaveState>(SaveState.Saved)
    val state: StateFlow<SaveState> = _state
    private var since = NONE; private var last = 0L; private var fails = 0
    private var loop: Job? = null; private val lock = Mutex(); private var awake = true
    val pending get() = since != NONE

    fun changed() {
        last = now(); if (since == NONE) since = last
        if (_state.value !is SaveState.Failed) _state.value = SaveState.Saving
        run()
    }
    private fun run() {
        if (loop?.isActive == true || !awake) return
        loop = scope.launch {
            while (pending) {
                if (fails > 0) delay(BACKOFF[minOf(fails, BACKOFF.size) - 1])
                else while (true) { val wait = minOf(last + QUIET, since + MAX) - now(); if (wait <= 0) break; delay(wait) }
                flush()
            }
        }
    }
    /** يحفظ الآن. يعيد true إذا لم يبقَ شيء غير محفوظ. */
    suspend fun flush(): Boolean = withContext(NonCancellable) {
        lock.withLock {
            if (!pending) return@withLock true
            val began = since; val change = take(); since = NONE
            try { if (change != null) { write(change); done(change) } }
            catch (e: Exception) {
                since = began; fails++; _state.value = SaveState.Failed(reason(e))
                if (e is CancellationException) throw e
                return@withLock false
            }
            fails = 0; _state.value = if (pending) SaveState.Saving else SaveState.Saved
            !pending
        }
    }
    /** المستخدم طلب الإعادة: من غير انتظار المهلة. */
    fun retry() { loop?.cancel(); loop = null; scope.launch { flush(); run() } }
    /** التطبيق لم يعد ظاهرًا: تتوقف الإعادة حتى يعود، ولا يصرف التطبيق بطارية في الخلفية. */
    suspend fun sleep(): Boolean { awake = false; loop?.cancel(); loop = null; return flush() }
    fun wake() { awake = true; if (pending) run() }

    companion object { const val QUIET = 400L; const val MAX = 1000L; private const val NONE = Long.MIN_VALUE; private val BACKOFF = longArrayOf(2000, 4000, 8000, 15000, 30000) }
}
