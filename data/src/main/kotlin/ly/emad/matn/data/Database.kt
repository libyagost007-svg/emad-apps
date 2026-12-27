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
import ly.emad.matn.model.Clean
import ly.emad.matn.model.Codec
import ly.emad.matn.model.Document
import ly.emad.matn.model.DocumentChange
import ly.emad.matn.model.Seal
import ly.emad.matn.model.Trail
import ly.emad.matn.model.TrailEntry
import ly.emad.matn.model.TrailKind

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

/** سجل التغييرات، من الإصدار 0.5: صف لكل خطوة، لا يُعدَّل بعد أن يأتي ما بعده ولا يُحذف إلا مع مستنده. ختم كل صف في [mac] ومعه ختم الذي قبله. */
@Entity(tableName = "trail", primaryKeys = ["docId", "seq"], foreignKeys = [ForeignKey(entity = DocumentRow::class, parentColumns = ["id"], childColumns = ["docId"], onDelete = ForeignKey.CASCADE)])
data class TrailRow(val docId: Long, val seq: Long, val kind: String, val began: Long, val ended: Long,
    /** ما يأخذه الصف من المساحة، بالحروف. */
    val size: Int,
    /** ما يظهر في القائمة. */
    val note: String, val key: String, val mac: String,
    /** التعديلات كاملة، ليُرجع بها إلى ما قبلها. */
    val body: String)

/** رأس السجل: من أين يبدأ وأين ينتهي، وله ختم وحده. حذف آخر الصفوف أو أولها يظهر منه. */
@Entity(tableName = "trail_head", foreignKeys = [ForeignKey(entity = DocumentRow::class, parentColumns = ["id"], childColumns = ["docId"], onDelete = ForeignKey.CASCADE)])
data class TrailHead(@PrimaryKey val docId: Long, val origin: String, val born: Long, val first: Long, val base: String, val last: Long, val prev: String, val mac: String, val began: Long, val rows: Int, val letters: Long,
    /** وُجد السجل متغيّرًا من خارج التطبيق مرة، فيبقى ذلك مكتوبًا. */
    val broken: Boolean, val key: String, val seal: String)
data class TrailLine(val seq: Long, val kind: String, val began: Long, val ended: Long, val size: Int, val note: String)
data class TrailSize(val seq: Long, val size: Int)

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

    // ــ سجل التغييرات: يُضاف إليه ويُقرأ. آخر صف وحده يُكتب من جديد ما دامت كتابته مستمرة ــ
    @Query("SELECT * FROM trail_head WHERE docId = :id") suspend fun head(id: Long): TrailHead?
    @Upsert suspend fun putHead(h: TrailHead)
    @Upsert suspend fun putTrail(r: TrailRow)
    @Query("SELECT COUNT(*) FROM trail WHERE docId = :id") suspend fun trailRows(id: Long): Int
    @Query("SELECT seq, kind, began, ended, size, note FROM trail WHERE docId = :id ORDER BY seq DESC") suspend fun lines(id: Long): List<TrailLine>
    @Query("SELECT seq, size FROM trail WHERE docId = :id AND seq <= :upTo ORDER BY seq DESC LIMIT :n") suspend fun sizes(id: Long, upTo: Long, n: Int): List<TrailSize>
    @Query("SELECT * FROM trail WHERE docId = :id AND seq >= :from ORDER BY seq LIMIT :n") suspend fun trail(id: Long, from: Long, n: Int): List<TrailRow>
    @Query("SELECT * FROM trail WHERE docId = :id AND seq = :seq") suspend fun trailRow(id: Long, seq: Long): TrailRow?
    @Query("SELECT mac FROM trail WHERE docId = :id AND seq = :seq") suspend fun trailMac(id: Long, seq: Long): String?
    @Query("DELETE FROM trail WHERE docId = :id AND seq < :before") suspend fun trimTrail(id: Long, before: Long)

    /** يضيف إلى السجل. تُستدعى داخل عملية الحفظ نفسها، فلا يُحفظ نص بلا سجله ولا سجل بلا نصه. */
    @Transaction suspend fun note(docId: Long, origin: TrailEntry, entries: List<TrailEntry>, seal: Seal) {
        var h = head(docId)
        if (h == null) {
            // صفوف بلا رأس: حُذف من خارج التطبيق. تبقى الصفوف ويُكتب أن السجل تغيّر
            val left = sizes(docId, Long.MAX_VALUE, Int.MAX_VALUE)
            if (left.isNotEmpty()) h = TrailHead(docId, TrailKind.OTHER.code, 0, left.last().seq, "", left[0].seq, "", trailMac(docId, left[0].seq)!!, 0, left.size, left.sumOf { it.size.toLong() }, true, seal.id, "") else {
            val n = Trail.note(origin); val m = Seal.row(seal, docId, 1, origin.kind.code, origin.began, origin.ended, n, "", "")
            putTrail(TrailRow(docId, 1, origin.kind.code, origin.began, origin.ended, n.length, n, seal.id, m, ""))
            h = TrailHead(docId, origin.kind.code, origin.began, 1, "", 1, "", m, origin.began, 1, n.length.toLong(), false, seal.id, "") }
        } else if (h.key == seal.id && h.seal != Seal.head(seal, h) || trailMac(docId, h.last) != h.mac) h = h.copy(broken = true)
        // رقم سبق حفظه لخطوة أخرى لا يُكتب فوقه، ويأخذ ما بعده
        val moved = HashMap<Long, Long>()
        for (e in entries.sortedBy { it.seq }) {
            val again = e.seq == h!!.last && h.last > 1 && e.began == h.began && e.step
            val seq = if (again || e.seq > h.last) e.seq else h.last + 1; if (seq != e.seq) moved[e.seq] = seq
            val x = if (e.target in moved) TrailEntry(seq, e.kind, e.began, e.ended, e.edits, e.from, e.to, moved[e.target]!!, e.about, e.words) else e
            val n = Trail.note(x); val b = Trail.body(x); val prev = if (again) h.prev else h.mac; val size = n.length + b.length
            val old = if (again) sizes(docId, seq, 1)[0].size else 0
            val m = Seal.row(seal, docId, seq, x.kind.code, x.began, x.ended, n, b, prev)
            putTrail(TrailRow(docId, seq, x.kind.code, x.began, x.ended, size, n, seal.id, m, b))
            h = h.copy(last = seq, prev = prev, mac = m, began = x.began, rows = h.rows + if (again) 0 else 1, letters = h.letters + size - old)
        }
        if (h!!.rows > Trail.ROWS || h.letters > Trail.LETTERS && h.rows > 1) {
            // الأقدم يُحذف، ويقول السجل من أي رقم بدأ
            val all = sizes(docId, Long.MAX_VALUE, Int.MAX_VALUE); var n = 0; var sum = 0L; val keepRows = Trail.ROWS * 9 / 10; val keepLetters = Trail.LETTERS * 9 / 10
            for (s in all) { if (n > 0 && (n >= keepRows || sum + s.size > keepLetters)) break; n++; sum += s.size }
            val from = all[n - 1].seq; val base = all.getOrNull(n)?.let { trailMac(docId, it.seq) } ?: h.base
            trimTrail(docId, from); h = h.copy(first = from, base = base, rows = n, letters = sum)
        }
        h = h.copy(key = seal.id); putHead(h.copy(seal = Seal.head(seal, h)))
    }

    @Query("SELECT rowid AS id, docId FROM find WHERE find MATCH :q LIMIT 20000") suspend fun match(q: String): List<FoundBlock>
    @Query("SELECT rowid AS id, docId FROM find WHERE norm LIKE :q ESCAPE '\\' LIMIT 20000") suspend fun like(q: String): List<FoundBlock>
    @Query("SELECT id FROM document WHERE titleKey LIKE :q ESCAPE '\\'") suspend fun titles(q: String): List<Long>
    @Query("SELECT * FROM block WHERE id IN (:ids)") suspend fun blocksById(ids: List<Long>): List<BlockRow>
    @Query("SELECT COUNT(*) AS documents, COALESCE(SUM(trashedAt IS NOT NULL), 0) AS trashed, COALESCE(SUM(favorite), 0) AS favorites, COALESCE(SUM(chars), 0) AS chars FROM document") fun usage(): Flow<Usage>

    /** يحفظ الفقرات التي تغيّرت وحدها، وفهرسها وبيانات المستند، في عملية واحدة: إما كلها أو لا شيء. */
    @Transaction suspend fun save(c: DocumentChange, now: Long, seal: Seal, origin: TrailEntry? = null) {
        val old = get(c.docId)
        if (old == null && !c.create) return
        val auto = old?.autoTitle ?: true
        val title = if (auto) c.title else old!!.title
        put(DocumentRow(c.docId, title, Arabic.key(title), auto, c.preview, old?.createdAt ?: now, now, old?.favorite ?: false, old?.trashedAt, old?.page ?: "", c.words, c.chars, c.revision, c.cursor, old?.paper ?: c.paper))
        (c.removed + c.upserts.map { it.id }).chunked(500).forEach { unindex(it) }
        c.removed.chunked(500).forEach { dropBlocks(it) }
        write(c.docId, c.upserts)
        if (old == null || c.trail.isNotEmpty()) note(c.docId, origin ?: if (old == null) TrailEntry(1, TrailKind.BORN, now, now) else TrailEntry(1, TrailKind.OLDER, now, now), c.trail, seal)
    }
    @Transaction suspend fun write(docId: Long, blocks: List<Block>) {
        blocks.chunked(500).forEach { part ->
            putBlocks(part.map { BlockRow(it.id, docId, it.position, if (it.joined) "c" else "p", Clean.halves(it.text), Codec.style(it.style), Codec.runs(it.runs)) })
            index(part.mapNotNull { b -> Arabic.key(b.text).takeIf(String::isNotBlank)?.let { FindRow(b.id, it, docId) } })
        }
    }
    /** النسخة تأخذ سجل أصلها، وبعده صف يقول من أين نُسخت ومتى. */
    @Transaction suspend fun copy(d: DocumentRow, blocks: List<Block>, from: Long, title: String, whole: Boolean, now: Long, seal: Seal) {
        put(d); write(d.id, blocks); val h = head(from)
        if (h == null) { note(d.id, TrailEntry(1, TrailKind.OLDER, now, now), listOf(TrailEntry(2, TrailKind.COPIED, now, now, about = title)), seal); return }
        var prev = ""; var before = ""; var at = h.first
        while (true) { val part = trail(from, at, 100); if (part.isEmpty()) break
            for (r in part) { val m = Seal.row(seal, d.id, r.seq, r.kind, r.began, r.ended, r.note, r.body, prev); putTrail(r.copy(docId = d.id, key = seal.id, mac = m)); before = prev; prev = m }; at = part.last().seq + 1 }
        val n = h.copy(docId = d.id, base = "", prev = before, mac = prev, broken = h.broken || !whole, key = seal.id); putHead(n.copy(seal = Seal.head(seal, n)))
        note(d.id, TrailEntry(1, TrailKind.OLDER, now, now), listOf(TrailEntry(h.last + 1, TrailKind.COPIED, now, now, about = title)), seal)
    }
    @Transaction suspend fun erase(ids: List<Long>) { for (id in ids) { blockIds(id).chunked(500).forEach { unindex(it) }; drop(id) } }
    @Transaction suspend fun eraseAll() { unindexAll(); dropAllBlocks(); dropAll() }
}

@Database(entities = [DocumentRow::class, BlockRow::class, FindRow::class, TrailRow::class, TrailHead::class], version = 3, exportSchema = true)
abstract class MatnDatabase : RoomDatabase() { abstract fun documents(): DocumentDao }

internal fun DocumentRow.toModel() = Document(id, title, autoTitle, preview, createdAt, updatedAt, favorite, trashedAt, words, chars, cursor, paper)

/** مستندات 0.1 و0.2 تبقى كما هي، ويُضاف لها عمود واحد. */
internal val PAPERS = object : Migration(1, 2) { override suspend fun migrate(connection: SQLiteConnection) { connection.prepare("ALTER TABLE document ADD COLUMN paper INTEGER NOT NULL DEFAULT 0").use { it.step() } } }

private const val OWNER = "FOREIGN KEY(`docId`) REFERENCES `document`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE"
/** الإصدار 0.5: جدولان جديدان لسجل التغييرات، ولا يُمس شيء مما قبلهما. */
internal val TRAIL = object : Migration(2, 3) { override suspend fun migrate(connection: SQLiteConnection) { for (sql in listOf(
    "CREATE TABLE IF NOT EXISTS `trail` (`docId` INTEGER NOT NULL, `seq` INTEGER NOT NULL, `kind` TEXT NOT NULL, `began` INTEGER NOT NULL, `ended` INTEGER NOT NULL, `size` INTEGER NOT NULL, `note` TEXT NOT NULL, `key` TEXT NOT NULL, `mac` TEXT NOT NULL, `body` TEXT NOT NULL, PRIMARY KEY(`docId`, `seq`), $OWNER)",
    "CREATE TABLE IF NOT EXISTS `trail_head` (`docId` INTEGER NOT NULL, `origin` TEXT NOT NULL, `born` INTEGER NOT NULL, `first` INTEGER NOT NULL, `base` TEXT NOT NULL, `last` INTEGER NOT NULL, `prev` TEXT NOT NULL, `mac` TEXT NOT NULL, `began` INTEGER NOT NULL, `rows` INTEGER NOT NULL, `letters` INTEGER NOT NULL, `broken` INTEGER NOT NULL, `key` TEXT NOT NULL, `seal` TEXT NOT NULL, PRIMARY KEY(`docId`), $OWNER)",
)) connection.prepare(sql).use { it.step() } } }

internal fun Seal.Companion.row(s: Seal, docId: Long, seq: Long, kind: String, began: Long, ended: Long, note: String, body: String, prev: String) = of(s, "row", docId, seq, kind, began, ended, note, body, prev)
internal fun Seal.Companion.head(s: Seal, h: TrailHead) = of(s, "head", h.docId, h.origin, h.born, h.first, h.base, h.last, h.prev, h.mac, h.began, h.rows, h.letters, h.broken)
