package org.faufil.data

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.faufil.classify.Audience
import org.faufil.classify.Category
import org.faufil.classify.Classifier
import org.faufil.classify.Format
import org.faufil.classify.Guess
import org.faufil.classify.Kind
import java.io.File
import java.io.IOException
import java.util.UUID

/** Où en est le projet. Le nom des constantes est stocké en base. */
enum class Status {
    NONE, TODO, DOING, DONE;

    companion object {
        fun of(s: String?) = entries.find { it.name == s } ?: NONE
    }
}

data class Pattern(
    val id: Long = 0,
    val name: String,
    val brand: String? = null,
    val category: Category = Category.A_TRIER,
    val audience: Audience? = null,
    val sizes: String? = null,
    val notes: String = "",
    val addedAt: Long = System.currentTimeMillis(),
    val status: Status = Status.NONE,
    /** On l'a sur papier : pochette, magazine ou PDF déjà imprimé. */
    val paper: Boolean = false,
    val location: String? = null,
    val tags: List<String> = emptyList(),
    /** Nom de la photo choisie, dans [Library.imageOf]. */
    val image: String? = null,
    /** Adresses de modèles repérés ailleurs : Instagram, Pinterest, blog… */
    val links: List<String> = emptyList(),
    /** Renseignés seulement par [Library.patterns]. */
    val formats: List<Format> = emptyList(),
    val fileCount: Int = 0,
    val cover: String? = null,
)

data class PatternFile(
    val id: Long = 0,
    val patternId: Long,
    val name: String,
    val sha: String,
    val size: Long,
    val key: String,
    val format: Format,
    val kind: Kind,
    val pages: Int = 0,
)

/**
 * La bibliothèque : une base SQLite pour l'index, et les PDF stockés sous le nom de leur empreinte.
 * L'arborescence Rayon/Marque/Patron est calculée depuis l'index : reclasser ne déplace rien.
 */
class Library(context: Context) : SQLiteOpenHelper(context, "faufil.db", null, 3) {

    private val dir = File(context.filesDir, "pdf").apply { mkdirs() }

    private val images = File(context.filesDir, "images").apply { mkdirs() }

    fun fileOf(sha: String) = File(dir, "$sha.pdf")

    fun imageOf(name: String) = File(images, name)

    /** Range une photo de couverture et renvoie son nom, à enregistrer dans [Pattern.image]. */
    fun addImage(source: File): String {
        val name = "${UUID.randomUUID()}.jpg"
        try {
            Images.shrink(source, imageOf(name))
        } catch (e: Exception) {
            imageOf(name).delete()
            throw e
        }
        return name
    }

    /** Copie l'image désignée par [uri] ; null si elle est illisible. */
    fun addImage(context: Context, uri: Uri): String? {
        val source = File.createTempFile("cover", null, context.cacheDir)
        return try {
            val input = context.contentResolver.openInputStream(uri) ?: throw IOException("null stream")
            input.use { i -> source.outputStream().use(i::copyTo) }
            addImage(source)
        } catch (_: Exception) {
            null
        } finally {
            source.delete()
        }
    }

    override fun onConfigure(db: SQLiteDatabase) = db.setForeignKeyConstraintsEnabled(true)

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE pattern(
                id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, brand TEXT,
                category TEXT NOT NULL, audience TEXT, sizes TEXT, notes TEXT NOT NULL, added_at INTEGER NOT NULL)"""
        )
        db.execSQL(
            """CREATE TABLE file(
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                pattern_id INTEGER NOT NULL REFERENCES pattern(id) ON DELETE CASCADE,
                name TEXT NOT NULL, sha TEXT NOT NULL UNIQUE, size INTEGER NOT NULL, key TEXT NOT NULL,
                format TEXT NOT NULL, kind TEXT NOT NULL, pages INTEGER NOT NULL)"""
        )
        db.execSQL("CREATE INDEX file_pattern ON file(pattern_id)")
        onUpgrade(db, 1, 3)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE pattern ADD COLUMN status TEXT NOT NULL DEFAULT 'NONE'")
            db.execSQL("ALTER TABLE pattern ADD COLUMN paper INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE pattern ADD COLUMN location TEXT")
            db.execSQL("ALTER TABLE pattern ADD COLUMN tags TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE pattern ADD COLUMN image TEXT")
        }
        if (oldVersion < 3) db.execSQL("ALTER TABLE pattern ADD COLUMN links TEXT NOT NULL DEFAULT ''")
    }

    fun patterns(): List<Pattern> {
        val files = files().groupBy { it.patternId }
        return query("SELECT * FROM pattern", ::readPattern).map { p ->
            val own = files[p.id].orEmpty()
            p.copy(
                formats = own.map { it.format }.filter { it != Format.UNKNOWN }.distinct().sorted(),
                fileCount = own.size,
                cover = coverOf(p, own),
            )
        }.sortedBy { Classifier.normalize(it.name) }
    }

    /** Clé à donner à [Covers]. La première page du livret montre le vêtement, celle du patron souvent un carré-test. */
    fun coverOf(p: Pattern, files: List<PatternFile>): String? = p.image?.let(Covers::imageKey)
        ?: (files.find { it.kind == Kind.INSTRUCTIONS } ?: files.firstOrNull())?.sha

    fun tags(): List<String> = query("SELECT * FROM pattern", ::readPattern).flatMap { it.tags }.distinct().sortedBy(Classifier::normalize)

    fun pattern(id: Long) = query("SELECT * FROM pattern WHERE id=?", ::readPattern, id).firstOrNull()

    fun files(): List<PatternFile> = query("SELECT * FROM file ORDER BY id", ::readFile)

    fun files(patternId: Long) = query("SELECT * FROM file WHERE pattern_id=? ORDER BY kind, name", ::readFile, patternId)

    fun file(id: Long) = query("SELECT * FROM file WHERE id=?", ::readFile, id).firstOrNull()

    fun fileBySha(sha: String) = query("SELECT * FROM file WHERE sha=?", ::readFile, sha).firstOrNull()

    fun brands(): List<String> =
        query("SELECT DISTINCT brand FROM pattern WHERE brand IS NOT NULL ORDER BY brand COLLATE NOCASE", { it.getString(0) })

    fun save(p: Pattern): Long {
        val values = ContentValues().apply {
            put("name", p.name)
            put("brand", p.brand?.trim()?.ifEmpty { null })
            put("category", p.category.name)
            put("audience", p.audience?.name)
            put("sizes", p.sizes?.trim()?.ifEmpty { null })
            put("notes", p.notes)
            put("added_at", p.addedAt)
            put("status", p.status.name)
            put("paper", if (p.paper) 1 else 0)
            put("location", p.location?.trim()?.ifEmpty { null })
            put("tags", p.tags.joinToString("\n"))
            put("image", p.image)
            put("links", p.links.joinToString("\n"))
        }
        if (p.id == 0L) return writableDatabase.insertOrThrow("pattern", null, values)
        val oldImage = pattern(p.id)?.image
        writableDatabase.update("pattern", values, "id=?", arrayOf(p.id.toString()))
        if (oldImage != null && oldImage != p.image) imageOf(oldImage).delete()
        return p.id
    }

    fun addFile(f: PatternFile): Long = writableDatabase.insertOrThrow("file", null, ContentValues().apply {
        put("pattern_id", f.patternId)
        put("name", f.name)
        put("sha", f.sha)
        put("size", f.size)
        put("key", f.key)
        put("format", f.format.name)
        put("kind", f.kind.name)
        put("pages", f.pages)
    })

    /**
     * Le patron déjà rangé auquel ce fichier appartient, s'il n'y a aucun doute. La clé des fichiers
     * compte aussi : un patron renommé à la main continue d'attirer ses fichiers.
     */
    fun findMatch(g: Guess): Pattern? {
        if (g.key.isEmpty()) return null
        val keys = files().groupBy({ it.patternId }, { it.key })
        val candidates = query("SELECT * FROM pattern", ::readPattern).filter { p ->
            (g.brand == null || p.brand == null || Classifier.sameBrand(g.brand, p.brand)) &&
                (g.category == Category.A_TRIER || p.category == Category.A_TRIER || g.category == p.category) &&
                (g.audience == null || p.audience == null || g.audience == p.audience)
        }.map { it to keys[it.id].orEmpty() + Classifier.keyOf(it.name) }
        val exact = candidates.filter { (_, k) -> g.key in k }.map { it.first }
        if (exact.isEmpty()) return candidates.filter { (_, k) -> k.any { Classifier.looselySame(it, g.key) } }.singleOrNull()?.first
        return exact.singleOrNull() ?: exact.filter { g.brand != null && it.brand != null }.singleOrNull()
    }

    /** Range un fichier d'après [g] : dans un patron existant, qu'il complète, ou dans un nouveau. */
    fun place(g: Guess): Pair<Long, Boolean> {
        val found = findMatch(g) ?: return save(
            Pattern(name = g.name, brand = g.brand, category = g.category, audience = g.audience, sizes = g.sizes)
        ) to true
        save(
            found.copy(
                brand = found.brand ?: g.brand,
                category = if (found.category == Category.A_TRIER) g.category else found.category,
                audience = found.audience ?: g.audience,
                sizes = found.sizes ?: g.sizes,
            )
        )
        return found.id to false
    }

    /** Met le contenu de [from] dans [into], en complétant les champs vides. */
    fun merge(from: Long, into: Long) {
        if (from == into) return
        val a = pattern(from) ?: return
        val b = pattern(into) ?: return
        transaction {
            writableDatabase.execSQL("UPDATE file SET pattern_id=? WHERE pattern_id=?", arrayOf(into, from))
            save(
                b.copy(
                    brand = b.brand ?: a.brand,
                    category = if (b.category == Category.A_TRIER) a.category else b.category,
                    audience = b.audience ?: a.audience,
                    sizes = b.sizes ?: a.sizes,
                    notes = listOf(b.notes, a.notes).filter(String::isNotBlank).joinToString("\n"),
                    status = if (b.status == Status.NONE) a.status else b.status,
                    paper = a.paper || b.paper,
                    location = listOfNotNull(b.location, a.location).distinct().joinToString(", "),
                    tags = (b.tags + a.tags).distinctBy(Classifier::normalize),
                    image = b.image ?: a.image,
                    links = (b.links + a.links).distinct(),
                )
            )
            writableDatabase.delete("pattern", "id=?", arrayOf(from.toString()))
        }
        if (b.image != null) a.image?.let { imageOf(it).delete() }
    }

    /** Sort un fichier de son patron pour en faire un patron à part. */
    fun split(fileId: Long): Long? {
        val f = file(fileId) ?: return null
        val g = Classifier.classify(f.name, userBrands = brands())
        return transaction {
            val id = save(Pattern(name = g.name, brand = g.brand, category = g.category, audience = g.audience, sizes = g.sizes))
            writableDatabase.execSQL("UPDATE file SET pattern_id=? WHERE id=?", arrayOf(id, fileId))
            id
        }
    }

    fun setKind(fileId: Long, kind: Kind) {
        writableDatabase.execSQL("UPDATE file SET kind=? WHERE id=?", arrayOf<Any>(kind.name, fileId))
    }

    fun deletePattern(id: Long) {
        val shas = files(id).map { it.sha }
        val image = pattern(id)?.image
        writableDatabase.delete("pattern", "id=?", arrayOf(id.toString()))
        shas.forEach { fileOf(it).delete() }
        image?.let { imageOf(it).delete() }
    }

    fun deleteFile(f: PatternFile) {
        writableDatabase.delete("file", "id=?", arrayOf(f.id.toString()))
        fileOf(f.sha).delete()
    }

    fun <T> transaction(block: () -> T): T {
        val db = writableDatabase
        db.beginTransaction()
        try {
            return block().also { db.setTransactionSuccessful() }
        } finally {
            db.endTransaction()
        }
    }

    private fun <T> query(sql: String, read: (Cursor) -> T, vararg args: Any): List<T> =
        readableDatabase.rawQuery(sql, args.map(Any::toString).toTypedArray()).use { c ->
            buildList { while (c.moveToNext()) add(read(c)) }
        }

    private fun Cursor.str(col: String): String? = getString(getColumnIndexOrThrow(col))
    private fun Cursor.long(col: String) = getLong(getColumnIndexOrThrow(col))

    private fun readPattern(c: Cursor) = Pattern(
        c.long("id"), c.str("name")!!, c.str("brand"), Category.of(c.str("category")), Audience.of(c.str("audience")),
        c.str("sizes"), c.str("notes")!!, c.long("added_at"), Status.of(c.str("status")), c.long("paper") != 0L,
        c.str("location"), c.str("tags")!!.split('\n').filter(String::isNotEmpty), c.str("image"),
        c.str("links")!!.split('\n').filter(String::isNotEmpty),
    )

    private fun readFile(c: Cursor) = PatternFile(
        c.long("id"), c.long("pattern_id"), c.str("name")!!, c.str("sha")!!, c.long("size"), c.str("key")!!,
        Format.of(c.str("format")), Kind.of(c.str("kind")), c.long("pages").toInt(),
    )
}
