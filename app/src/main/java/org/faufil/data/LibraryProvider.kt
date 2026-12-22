package org.faufil.data

import android.content.Context
import android.content.res.AssetFileDescriptor
import android.database.Cursor
import android.database.MatrixCursor
import android.graphics.Point
import android.net.Uri
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.DocumentsContract.Root
import android.provider.DocumentsProvider
import org.faufil.App
import org.faufil.R
import org.faufil.classify.Category
import org.faufil.classify.Classifier
import org.faufil.ui.label
import java.io.File
import java.io.FileNotFoundException

/**
 * Montre la bibliothèque rangée (Rayon/Marque/Patron) dans l'app Fichiers d'Android et dans les
 * sélecteurs des autres apps, en lecture seule. Sert aussi à ouvrir et partager les PDF.
 *
 * Identifiants : `root`, `c:ROBE`, `b:ROBE:marque`, `p:12`, `f:34`.
 */
class LibraryProvider : DocumentsProvider() {

    companion object {
        fun uri(authority: String, file: PatternFile): Uri = DocumentsContract.buildDocumentUri(authority, "f:${file.id}")

        /** Où l'appareil photo dépose son cliché ; seul document accessible en écriture, et jamais listé. */
        private const val PHOTO = "photo"
        fun photoUri(authority: String): Uri = DocumentsContract.buildDocumentUri(authority, PHOTO)
        fun photoFile(c: Context) = File(c.cacheDir, "photo.jpg")
    }

    private val library get() = App.library(context!!)

    /** Les fiches purement papier n'auraient que des dossiers vides à montrer. */
    private fun patterns() = library.patterns().filter { it.fileCount > 0 }

    override fun onCreate() = true

    override fun queryRoots(projection: Array<String>?): Cursor {
        val c = MatrixCursor(
            projection ?: arrayOf(Root.COLUMN_ROOT_ID, Root.COLUMN_DOCUMENT_ID, Root.COLUMN_TITLE, Root.COLUMN_FLAGS, Root.COLUMN_ICON, Root.COLUMN_MIME_TYPES)
        )
        c.newRow().add(Root.COLUMN_ROOT_ID, "root").add(Root.COLUMN_DOCUMENT_ID, "root")
            .add(Root.COLUMN_TITLE, context!!.getString(R.string.app_name))
            .add(Root.COLUMN_FLAGS, Root.FLAG_LOCAL_ONLY or Root.FLAG_SUPPORTS_SEARCH or Root.FLAG_SUPPORTS_IS_CHILD)
            .add(Root.COLUMN_ICON, R.mipmap.ic_launcher).add(Root.COLUMN_MIME_TYPES, "application/pdf")
        return c
    }

    override fun queryDocument(documentId: String, projection: Array<String>?): Cursor =
        cursor(projection).also { c ->
            val parts = documentId.split(":", limit = 3)
            when (parts[0]) {
                "root" -> c.dir("root", context!!.getString(R.string.app_name))
                "c" -> c.dir(documentId, context!!.getString(Category.of(parts[1]).label))
                "b" -> c.dir(documentId, parts[2].ifEmpty { context!!.getString(R.string.no_brand) })
                "p" -> (library.pattern(parts[1].toLong()) ?: throw FileNotFoundException(documentId)).let { c.dir(documentId, it.name) }
                "f" -> c.pdf(library.file(parts[1].toLong()) ?: throw FileNotFoundException(documentId))
                else -> throw FileNotFoundException(documentId)
            }
        }

    override fun queryChildDocuments(parentDocumentId: String, projection: Array<String>?, sortOrder: String?): Cursor =
        cursor(projection).also { c ->
            val parts = parentDocumentId.split(":", limit = 3)
            when (parts[0]) {
                "root" -> patterns().map { it.category }.distinct().sorted()
                    .forEach { c.dir("c:${it.name}", context!!.getString(it.label)) }
                "c" -> patterns().filter { it.category.name == parts[1] }.map { it.brand.orEmpty() }.distinct().sorted()
                    .forEach { c.dir("b:${parts[1]}:$it", it.ifEmpty { context!!.getString(R.string.no_brand) }) }
                "b" -> patterns().filter { it.category.name == parts[1] && it.brand.orEmpty() == parts[2] }
                    .forEach { c.dir("p:${it.id}", it.name) }
                "p" -> library.files(parts[1].toLong()).forEach { c.pdf(it) }
                else -> throw FileNotFoundException(parentDocumentId)
            }
        }

    override fun querySearchDocuments(rootId: String, query: String, projection: Array<String>?): Cursor =
        cursor(projection).also { c ->
            val q = Classifier.normalize(query)
            library.files().filter { q in Classifier.normalize(it.name) }.forEach { c.pdf(it) }
        }

    override fun isChildDocument(parentDocumentId: String, documentId: String): Boolean {
        val pattern = when (documentId.substringBefore(':')) {
            "f" -> library.file(documentId.drop(2).toLong())?.let { library.pattern(it.patternId) }
            "p" -> library.pattern(documentId.drop(2).toLong())
            "b" -> return parentDocumentId == "root" || parentDocumentId == "c:" + documentId.split(":")[1]
            else -> return parentDocumentId == "root"
        } ?: return false
        return parentDocumentId in listOf("root", "c:${pattern.category}", "b:${pattern.category}:${pattern.brand.orEmpty()}", "p:${pattern.id}")
    }

    override fun openDocument(documentId: String, mode: String, signal: CancellationSignal?): ParcelFileDescriptor {
        if (documentId == PHOTO) return ParcelFileDescriptor.open(photoFile(context!!), ParcelFileDescriptor.parseMode(mode))
        if (mode != "r") throw FileNotFoundException("read-only")
        return ParcelFileDescriptor.open(library.fileOf(find(documentId).sha), ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun openDocumentThumbnail(documentId: String, sizeHint: Point, signal: CancellationSignal?): AssetFileDescriptor {
        val png = App.covers(context!!).pngFor(find(documentId).sha) ?: throw FileNotFoundException(documentId)
        return AssetFileDescriptor(ParcelFileDescriptor.open(png, ParcelFileDescriptor.MODE_READ_ONLY), 0, png.length())
    }

    private fun find(documentId: String) =
        documentId.takeIf { it.startsWith("f:") }?.drop(2)?.toLongOrNull()?.let(library::file) ?: throw FileNotFoundException(documentId)

    private fun cursor(projection: Array<String>?) = MatrixCursor(
        projection ?: arrayOf(
            Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE,
            Document.COLUMN_SIZE, Document.COLUMN_FLAGS, Document.COLUMN_LAST_MODIFIED,
        )
    )

    // RowBuilder.add(nom, valeur) ignore les colonnes absentes de la projection.
    private fun MatrixCursor.dir(id: String, name: String) {
        newRow().add(Document.COLUMN_DOCUMENT_ID, id).add(Document.COLUMN_DISPLAY_NAME, name)
            .add(Document.COLUMN_MIME_TYPE, Document.MIME_TYPE_DIR).add(Document.COLUMN_FLAGS, 0)
    }

    private fun MatrixCursor.pdf(f: PatternFile) {
        newRow().add(Document.COLUMN_DOCUMENT_ID, "f:${f.id}").add(Document.COLUMN_DISPLAY_NAME, f.name)
            .add(Document.COLUMN_MIME_TYPE, "application/pdf").add(Document.COLUMN_SIZE, f.size)
            .add(Document.COLUMN_FLAGS, Document.FLAG_SUPPORTS_THUMBNAIL)
    }
}
