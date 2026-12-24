package ly.emad.matn

import android.app.Application
import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.HiltAndroidApp
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import ly.emad.matn.data.DocumentRepository
import ly.emad.matn.model.DocumentList
import javax.inject.Inject
import javax.inject.Qualifier
import javax.inject.Singleton

@HiltAndroidApp class MatnApp : Application() {
    @Inject lateinit var repository: DocumentRepository
    @Inject lateinit var prefs: Prefs
    @Inject @AppScope lateinit var scope: CoroutineScope
    override fun onCreate() {
        super.onCreate()
        val now = System.currentTimeMillis(); val before = DocumentList.purgeBefore(now, prefs.opened(now))
        scope.launch { try { repository.purge(before) } catch (_: Exception) { } }   // قاعدة تالفة تعرضها الشاشة الأولى
    }
}

@Qualifier annotation class AppScope

@Module @InstallIn(SingletonComponent::class) object AppModule {
    @Provides @Singleton fun repository(@ApplicationContext c: Context) = DocumentRepository(c)
    @Provides @Singleton @AppScope fun scope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
}
/** باب الاختبارات إلى المستندات نفسها التي تعرضها الشاشات. */
@EntryPoint @InstallIn(SingletonComponent::class) interface Doors { fun repository(): DocumentRepository; fun prefs(): Prefs }

/** رسالة قصيرة تظهر أسفل الشاشة وتبقى إذا انتقل المستخدم إلى شاشة أخرى. */
class Message(val text: Int, val action: Int? = null, val act: (() -> Unit)? = null)
@Singleton class Messages @Inject constructor() {
    private val channel = Channel<Message>(Channel.BUFFERED); val flow = channel.receiveAsFlow()
    fun show(text: Int, action: Int? = null, act: (() -> Unit)? = null) { channel.trySend(Message(text, action, act)) }
}

/** المستندات المفتوحة والتي تُغلق الآن. من يقرأ مستندًا ينتظر آخر حفظ له، فلا يأخذ نسخة أقدم. */
@Singleton class Closing @Inject constructor() {
    private val jobs = HashMap<Long, Job>(); private val open = HashMap<Long, suspend () -> Boolean>()
    fun opened(id: Long, flush: suspend () -> Boolean) { open[id] = flush }
    fun closed(id: Long, job: Job) { open.remove(id); jobs[id] = job }
    suspend fun wait(id: Long) { jobs[id]?.join(); jobs.remove(id); open[id]?.invoke() }
    suspend fun waitAll() { jobs.values.toList().forEach { it.join() }; jobs.clear() }
}
