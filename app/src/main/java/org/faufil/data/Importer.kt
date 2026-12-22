package org.faufil.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.OpenableColumns
import android.util.Log
import org.faufil.classify.Classifier
import org.faufil.classify.Format
import org.faufil.classify.Kind
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.charset.Charset
import java.security.DigestInputStream
import java.security.MessageDigest
import java.util.zip.ZipException
import java.util.zip.ZipFile

/** Copie des PDF dans la bibliothèque et les range d'après leur nom. À appeler hors du fil principal. */
class Importer(
    private val context: Context,
    private val library: Library,
    /** Patron auquel ajouter les fichiers, au lieu de les classer d'après leur nom. */
    private val target: Long? = null,
    private val onResult: (Result) -> Unit,
) {

    enum class Status { NEW, ADDED, DUPLICATE, NOT_PDF, EMPTY_ZIP, NO_SPACE, UNREADABLE }

    class Result(val file: String, val status: Status, val patternId: Long? = null)

    private val tmp = File(context.cacheDir, "import").apply { deleteRecursively(); mkdirs() }

    fun import(uris: List<Uri>) = uris.forEach { importUri(it, displayName(it), emptyList()) }

    /** Parcourt un dossier ; le nom des sous-dossiers aide au classement. */
    fun importTree(tree: Uri) = walk(tree, DocumentsContract.getTreeDocumentId(tree), emptyList(), 0)

    private fun walk(tree: Uri, docId: String, contexts: List<String>, depth: Int) {
        class Child(val id: String, val name: String, val mime: String?)
        val children = mutableListOf<Child>()
        try {
            context.contentResolver.query(
                DocumentsContract.buildChildDocumentsUriUsingTree(tree, docId),
                arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE), null, null, null,
            )?.use { c -> while (c.moveToNext()) children += Child(c.getString(0), c.getString(1).orEmpty(), c.getString(2)) }
        } catch (_: Exception) {
            return onResult(Result(contexts.firstOrNull() ?: docId, Status.UNREADABLE))
        }
        for (child in children.sortedBy { it.name }) when {
            child.mime == Document.MIME_TYPE_DIR -> if (depth < 8) walk(tree, child.id, listOf(child.name) + contexts, depth + 1)
            isPdfName(child.name) || isZipName(child.name) || child.mime == "application/pdf" ->
                importUri(DocumentsContract.buildDocumentUriUsingTree(tree, child.id), child.name, contexts)
        }
    }

    private fun importUri(uri: Uri, name: String, contexts: List<String>) = guarded(name) {
        // Un file:// venu d'une autre app pourrait viser nos propres données.
        if (uri.scheme != "content") throw IOException("scheme")
        val input = context.contentResolver.openInputStream(uri) ?: throw IOException("null stream")
        val (file, sha) = input.use(::copy)
        try {
            if (isZip(file)) importZip(file, name, contexts) else store(file, sha, name, contexts, null)
        } finally {
            file.delete()
        }
    }

    private fun importZip(file: File, zipName: String, contexts: List<String>) = openZip(file).use { zip ->
        val manifest = zip.getEntry(Backup.MANIFEST)?.let { e ->
            try {
                Backup.readManifest(zip.getInputStream(e).use { it.readBytes() }.decodeToString())
            } catch (_: org.json.JSONException) {
                null
            }
        }
        val restore = manifest?.let { Restore(zip, it) }
        val entries = zip.entries().asSequence()
            .filter { !it.isDirectory && isPdfName(it.name) && !it.name.startsWith("__MACOSX/") && !it.name.substringAfterLast('/').startsWith("._") }
            .toList()
        if (entries.isEmpty() && manifest?.cards.isNullOrEmpty()) onResult(Result(zipName, Status.EMPTY_ZIP))
        for (e in entries) {
            val path = e.name.replace('\\', '/').split('/')
            val known = manifest?.files?.get(e.name)
            guarded(path.last()) {
                val (pdf, sha) = zip.getInputStream(e).use(::copy)
                try {
                    val around = if (manifest == null) path.dropLast(1).reversed() + zipName + contexts else emptyList()
                    store(pdf, sha, known?.name ?: path.last(), around, known?.let { restore?.at(it) })
                } finally {
                    pdf.delete()
                }
            }
        }
        restore?.cardsWithoutFiles()
    }

    /** Suit les fiches d'une sauvegarde déjà recréées, pour ne le faire qu'une fois chacune. */
    private inner class Restore(private val zip: ZipFile, private val manifest: Backup.Manifest) {
        private val done = mutableMapOf<Int, Long>()

        inner class Slot(val entry: Backup.Entry) {
            fun found(patternId: Long) { done.putIfAbsent(entry.index, patternId) }

            /** Identifiant de la fiche, et vrai si elle vient d'être créée. */
            fun place(): Pair<Long, Boolean> = done[entry.index]?.let { it to false } ?: (create(entry.index) to true)
        }

        fun at(entry: Backup.Entry) = Slot(entry)

        /** Les patrons papier n'ont pas de PDF pour les ramener : on les recrée à part. */
        fun cardsWithoutFiles() {
            val withFiles = manifest.files.values.map { it.index }.toSet()
            val present = library.patterns()
            manifest.cards.forEachIndexed { i, card ->
                val p = card.pattern
                if (i in withFiles) return@forEachIndexed
                val same = present.find {
                    it.name == p.name && it.brand == p.brand && it.category == p.category && it.audience == p.audience && it.sizes == p.sizes
                }
                guarded(p.name) {
                    onResult(if (same != null) Result(p.name, Status.DUPLICATE, same.id) else Result(p.name, Status.NEW, create(i)))
                }
            }
        }

        private fun create(index: Int): Long {
            val card = manifest.cards[index]
            return library.save(card.pattern.copy(image = card.image?.let(::photo)))
        }

        /** Une photo abîmée ne doit pas empêcher de retrouver le patron. */
        private fun photo(path: String): String? = try {
            zip.getEntry(path)?.let { e ->
                val (file, _) = zip.getInputStream(e).use(::copy)
                try { library.addImage(file) } finally { file.delete() }
            }
        } catch (e: Exception) {
            Log.w("Faufil", "Photo ignorée", e)
            null
        }
    }

    private fun store(tmpFile: File, sha: String, name: String, contexts: List<String>, slot: Restore.Slot?) {
        val known = slot?.entry
        library.fileBySha(sha)?.let { f ->
            slot?.found(f.patternId)
            return onResult(Result(name, Status.DUPLICATE, f.patternId))
        }
        if (!Pdf.isPdf(tmpFile)) return onResult(Result(name, Status.NOT_PDF))

        val guess = Classifier.classify(name, contexts, library.brands())
        val info = Pdf.info(tmpFile)
        val stored = library.fileOf(sha)
        val size = tmpFile.length()
        if (!tmpFile.renameTo(stored)) throw IOException("rename")
        try {
            val (id, isNew) = library.transaction {
                val placed = slot?.place() ?: target?.takeIf { library.pattern(it) != null }?.let { it to false } ?: library.place(guess)
                val format = (known?.format ?: guess.format).takeIf { it != Format.UNKNOWN } ?: info?.format ?: Format.UNKNOWN
                library.addFile(
                    PatternFile(0, placed.first, name, sha, size, known?.key ?: guess.key, format, known?.kind ?: guess.kind, info?.pages ?: 0)
                )
                placed
            }
            slot?.found(id)
            onResult(Result(name, if (isNew) Status.NEW else Status.ADDED, id))
        } catch (e: Exception) {
            stored.delete()
            throw e
        }
    }

    private fun guarded(name: String, block: () -> Unit) = try {
        block()
    } catch (_: NoSpace) {
        onResult(Result(name, Status.NO_SPACE))
    } catch (e: Exception) {
        // Fichier illisible, accès révoqué, ZIP corrompu : on le signale et on passe au suivant.
        Log.w("Faufil", "Import impossible", e)
        onResult(Result(name, Status.UNREADABLE))
    }

    private class NoSpace : IOException()

    /** Copie en calculant l'empreinte ; garde toujours une marge d'espace libre (ZIP piégé, stockage plein). */
    private fun copy(input: InputStream): Pair<File, String> {
        val digest = MessageDigest.getInstance("SHA-256")
        val out = File.createTempFile("import", ".tmp", tmp)
        try {
            out.outputStream().use { o ->
                val source = DigestInputStream(input, digest)
                val buffer = ByteArray(1 shl 16)
                var untilCheck = 0
                while (true) {
                    if (untilCheck-- <= 0) {
                        if (tmp.usableSpace < 64L shl 20) throw NoSpace()
                        untilCheck = 128
                    }
                    val n = source.read(buffer)
                    if (n < 0) break
                    o.write(buffer, 0, n)
                }
            }
        } catch (e: Exception) {
            out.delete()
            throw e
        }
        return out to digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun displayName(uri: Uri): String = try {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }
    } catch (_: Exception) {
        null
    } ?: uri.lastPathSegment?.substringAfterLast('/') ?: "?"

    private fun isPdfName(n: String) = n.endsWith(".pdf", ignoreCase = true)
    private fun isZipName(n: String) = n.endsWith(".zip", ignoreCase = true)
    private fun isZip(f: File) = f.inputStream().use { it.read() == 'P'.code && it.read() == 'K'.code }

    /** Les ZIP faits sous Windows codent souvent les accents en CP850 au lieu d'UTF-8. */
    private fun openZip(file: File): ZipFile {
        try {
            val zip = ZipFile(file)
            try {
                if (zip.entries().asSequence().none { '\uFFFD' in it.name }) return zip
            } catch (_: IllegalArgumentException) {
            }
            zip.close()
        } catch (_: ZipException) {
        }
        return ZipFile(file, Charset.forName("IBM850"))
    }
}
