package ly.emad.matn.data

import androidx.room3.ColumnInfo
import androidx.room3.Dao
import androidx.room3.Database
import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Fts5
import androidx.room3.Index
import androidx.room3.Insert
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.RoomDatabase
import androidx.room3.Transaction
import androidx.room3.Upsert
import androidx.room3.migration.Migration
import androidx.sqlite.SQLiteConnection
import kotlinx.coroutines.flow.Flow
import ly.emad.matn.model.Arabic
import ly.emad.matn.model.Block
import ly.emad.matn.model.Codec
import ly.emad.matn.model.Document
import ly.emad.matn.model.DocumentChange

@Entity(tableName = "document")
data class DocumentRow(
    @PrimaryKey val id: Long,
    val title: String,
    /** العنوان بعد توحيد الحروف، للبحث. */
    val titleKey: String,
    val autoTitle: Boolean,
    val preview: String,
    val createdAt: Long,
    val updatedAt: Long,
    val favorite: Boolean,
    val trashedAt: Long?,
    /** حجم الصفحة وهوامشها، تُستعمل من المرحلة الرابعة. */
    val page: String,
    val words: Int,
    val chars: Int,
    val revision: Long,
    val cursor: Int,
    /** من الإصدار 0.3: 1 للورقة المصوّرة. */
    @ColumnInfo(defaultValue = "0") val paper: Boolean = false,
)

@Entity(
    tableName = "block",
    foreignKeys = [ForeignKey(entity = DocumentRow::class, parentColumns = ["id"], childColumns = ["docId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("docId", "position")],
)
data class BlockRow(
    @PrimaryKey val id: Long,
    val docId: Long,
    val position: Long,
    /** p فقرة، c تكملة الفقرة التي قبلها. تُضاف الأنواع الأخرى في المراحل القادمة. */
    val type: String,
    val text: String,
    /** التنسيق بصيغة JSON، من المرحلة الثانية. */
    val style: String,
    val spans: String,
)

/** فهرس البحث: صف لكل فقرة، ورقم الصف هو رقم الفقرة. فلا يُعاد فهرسة المستند كله مع كل حفظ. */
@Fts5(tokenizer = "trigram", notIndexed = ["docId"])
@Entity(tableName = "find")
data class FindRow(@PrimaryKey @ColumnInfo(name = "rowid") val rowid: Long, val norm: String, val docId: Long)

data class FoundBlock(val id: Long, val docId: Long)
data class Usage(val documents: Int, val trashed: Int, val favorites: Int, val chars: Long)

@Dao
interface DocumentDao {
    @Query("SELECT * FROM document") fun all(): Flow<List<DocumentRow>>
    @Query("SELECT * FROM document WHERE id = :id") fun watch(id: Long): Flow<DocumentRow?>
    @Query("SELECT * FROM document WHERE id = :id") suspend fun get(id: Long): DocumentRow?
    @Query("SELECT * FROM block WHERE docId = :id ORDER BY position") suspend fun blocks(id: Long): List<BlockRow>
    @Query("SELECT COALESCE(MAX(id), 0) FROM block") suspend fun lastBlockId(): Long
    @Upsert suspend fun put(d: DocumentRow)
    @Upsert suspend fun putBlocks(b: List<BlockRow>)
    @Insert suspend fun index(f: List<FindRow>)
    @Query("DELETE FROM block WHERE id IN (:ids)") suspend fun dropBlocks(ids: List<Long>)
    @Query("DELETE FROM find WHERE rowid IN (:ids)") suspend fun unindex(ids: List<Long>)
    @Query("SELECT id FROM block WHERE docId = :id") suspend fun blockIds(id: Long): List<Long>

    @Query("UPDATE document SET title = :title, titleKey = :key, autoTitle = :auto WHERE id = :id") suspend fun rename(id: Long, title: String, key: String, auto: Boolean)
    @Query("UPDATE document SET favorite = :on WHERE id = :id") suspend fun favorite(id: Long, on: Boolean)
    @Query("UPDATE document SET trashedAt = :at WHERE id = :id") suspend fun trash(id: Long, at: Long?)
    @Query("UPDATE document SET cursor = :at WHERE id = :id AND cursor <> :at") suspend fun cursor(id: Long, at: Int)
    @Query("DELETE FROM document WHERE id = :id") suspend fun drop(id: Long)
    @Query("SELECT id FROM document WHERE trashedAt IS NOT NULL AND trashedAt < :before") suspend fun expired(before: Long): List<Long>
    /** [like] رمز الخط بين علامتي تنصيص، كما يُكتب في عمود التنسيق. */
    @Query("SELECT COUNT(DISTINCT docId) FROM block WHERE spans LIKE :like") suspend fun withFont(like: String): Int
    @Query("SELECT id FROM document") suspend fun ids(): List<Long>
    @Query("DELETE FROM block") suspend fun dropAllBlocks()
    @Query("DELETE FROM find") suspend fun unindexAll()
    @Query("DELETE FROM document") suspend fun dropAll()

    @Query("SELECT rowid AS id, docId FROM find WHERE find MATCH :q LIMIT 20000") suspend fun match(q: String): List<FoundBlock>
    @Query("SELECT rowid AS id, docId FROM find WHERE norm LIKE :q ESCAPE '\\' LIMIT 20000") suspend fun like(q: String): List<FoundBlock>
    @Query("SELECT id FROM document WHERE titleKey LIKE :q ESCAPE '\\'") suspend fun titles(q: String): List<Long>
    @Query("SELECT * FROM block WHERE id IN (:ids)") suspend fun blocksById(ids: List<Long>): List<BlockRow>
    @Query("SELECT COUNT(*) AS documents, COALESCE(SUM(trashedAt IS NOT NULL), 0) AS trashed, COALESCE(SUM(favorite), 0) AS favorites, COALESCE(SUM(chars), 0) AS chars FROM document") fun usage(): Flow<Usage>

    /** يحفظ الفقرات التي تغيّرت وحدها، وفهرسها وبيانات المستند، في عملية واحدة: إما كلها أو لا شيء. */
    @Transaction suspend fun save(c: DocumentChange, now: Long) {
        val old = get(c.docId)
        if (old == null && !c.create) return
        val auto = old?.autoTitle ?: true
        val title = if (auto) c.title else old!!.title
        put(DocumentRow(c.docId, title, Arabic.key(title), auto, c.preview, old?.createdAt ?: now, now, old?.favorite ?: false, old?.trashedAt, old?.page ?: "", c.words, c.chars, c.revision, c.cursor, old?.paper ?: c.paper))
        (c.removed + c.upserts.map { it.id }).chunked(500).forEach { unindex(it) }
        c.removed.chunked(500).forEach { dropBlocks(it) }
        write(c.docId, c.upserts)
    }
    @Transaction suspend fun write(docId: Long, blocks: List<Block>) {
        blocks.chunked(500).forEach { part ->
            putBlocks(part.map { BlockRow(it.id, docId, it.position, if (it.joined) "c" else "p", it.text, Codec.style(it.style), Codec.runs(it.runs)) })
            index(part.mapNotNull { b -> Arabic.key(b.text).takeIf(String::isNotBlank)?.let { FindRow(b.id, it, docId) } })
        }
    }
    @Transaction suspend fun copy(d: DocumentRow, blocks: List<Block>) { put(d); write(d.id, blocks) }
    @Transaction suspend fun erase(ids: List<Long>) { for (id in ids) { blockIds(id).chunked(500).forEach { unindex(it) }; drop(id) } }
    @Transaction suspend fun eraseAll() { unindexAll(); dropAllBlocks(); dropAll() }
}

@Database(entities = [DocumentRow::class, BlockRow::class, FindRow::class], version = 2, exportSchema = true)
abstract class MatnDatabase : RoomDatabase() { abstract fun documents(): DocumentDao }

internal fun DocumentRow.toModel() = Document(id, title, autoTitle, preview, createdAt, updatedAt, favorite, trashedAt, words, chars, cursor, paper)

/** مستندات 0.1 و0.2 تبقى كما هي، ويُضاف لها عمود واحد. */
internal val PAPERS = object : Migration(1, 2) { override suspend fun migrate(connection: SQLiteConnection) { connection.prepare("ALTER TABLE document ADD COLUMN paper INTEGER NOT NULL DEFAULT 0").use { it.step() } } }
