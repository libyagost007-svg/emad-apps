package ly.emad.docslab

import android.app.Application
import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.compose.*
import androidx.navigation.toRoute
import androidx.room3.*
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.HiltAndroidApp
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import javax.inject.Inject
import javax.inject.Singleton

@HiltAndroidApp class LabApp : Application()

@Entity data class Doc(@PrimaryKey(autoGenerate = true) val id: Long = 0, val title: String, val updated: Long)
@Entity(indices = [Index("doc", "pos")]) data class Block(@PrimaryKey(autoGenerate = true) val id: Long = 0, val doc: Long, val pos: Double, val body: String)
@Entity data class Whole(@PrimaryKey val id: Long, val body: String)
@Fts5(tokenizer = "trigram") @Entity data class Find(val doc: String, val norm: String)
@Dao interface LabDao {
    @Query("SELECT * FROM Doc ORDER BY updated DESC") fun docs(): Flow<List<Doc>>
    @Insert suspend fun add(d: Doc): Long
    @Insert suspend fun addAll(b: List<Block>): List<Long>
    @Update suspend fun save(b: Block)
    @Query("SELECT * FROM Block WHERE doc = :d ORDER BY pos") suspend fun blocks(d: Long): List<Block>
    @Upsert suspend fun whole(w: Whole)
    @Query("SELECT * FROM Whole WHERE id = :id") suspend fun whole(id: Long): Whole?
    @Insert suspend fun index(f: List<Find>)
    @Query("SELECT doc FROM Find WHERE Find MATCH :q") suspend fun find(q: String): List<String>
}
@Database(entities = [Doc::class, Block::class, Whole::class, Find::class], version = 1, exportSchema = false)
abstract class LabDb : RoomDatabase() { abstract fun dao(): LabDao }

@Module @InstallIn(SingletonComponent::class) object Mod {
    @Provides @Singleton fun db(@ApplicationContext c: Context): LabDb = Room.databaseBuilder<LabDb>(c, "lab.db").setDriver(BundledSQLiteDriver()).build()
    @Provides fun dao(d: LabDb) = d.dao()
}
@HiltViewModel class HomeVm @Inject constructor(private val dao: LabDao) : ViewModel() {
    val docs = dao.docs().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    fun add() { viewModelScope.launch { dao.add(Doc(title = "مستند", updated = System.currentTimeMillis())) } }
}
@Serializable object HomeR
@Serializable data class DocR(val id: Long)

@AndroidEntryPoint class MainActivity : ComponentActivity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        setContent { MaterialTheme { val nav = rememberNavController(); NavHost(nav, HomeR) {
            composable<HomeR> { val vm: HomeVm = hiltViewModel(); val d by vm.docs.collectAsState()
                Scaffold(floatingActionButton = { FloatingActionButton({ vm.add() }) { Text("+") } }) { p -> LazyColumn(Modifier.padding(p)) { items(d, key = { it.id }) { ListItem(headlineContent = { Text(it.title + " " + it.id) }, modifier = Modifier.clickable { nav.navigate(DocR(it.id)) }) } } } }
            composable<DocR> { Text("doc " + it.toRoute<DocR>().id) }
        } } }
    }
}
