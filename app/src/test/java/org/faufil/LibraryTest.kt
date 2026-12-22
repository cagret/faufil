package org.faufil

import android.content.ContentProvider
import android.content.ContentValues
import android.content.pm.ProviderInfo
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import org.faufil.classify.*
import org.faufil.data.*
import org.faufil.data.Importer.Status.*
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.Charset
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Joue le rôle de l'app d'où viennent les fichiers. */
class FakeSource : ContentProvider() {
    override fun onCreate() = true
    private fun file(uri: Uri) = File(context!!.cacheDir, "source/" + uri.lastPathSegment)
    override fun query(uri: Uri, p: Array<String>?, s: String?, a: Array<String>?, o: String?) =
        MatrixCursor(arrayOf(OpenableColumns.DISPLAY_NAME)).apply { addRow(arrayOf(uri.lastPathSegment)) }
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor = ParcelFileDescriptor.open(file(uri), ParcelFileDescriptor.MODE_READ_ONLY)
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, v: ContentValues?): Uri? = null
    override fun delete(uri: Uri, s: String?, a: Array<String>?) = 0
    override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<String>?) = 0
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
class LibraryTest {
    private val app get() = RuntimeEnvironment.getApplication() as App
    private val library get() = app.library
    private val results = mutableListOf<Importer.Result>()
    private var target: Long? = null

    @Before fun source() {
        org.robolectric.shadows.ShadowLog.stream = System.out
        Robolectric.buildContentProvider(FakeSource::class.java).create(ProviderInfo().apply { authority = "test.source" })
        Robolectric.buildContentProvider(LibraryProvider::class.java).create(ProviderInfo().apply {
            authority = "io.github.cagret.faufil.debug.library"; exported = true; grantUriPermissions = true
            readPermission = android.Manifest.permission.MANAGE_DOCUMENTS; writePermission = readPermission
        })
    }

    private fun pdf(id: String) = "%PDF-1.4\n% $id".toByteArray()

    private fun source(name: String, bytes: ByteArray): Uri {
        File(app.cacheDir, "source").apply { mkdirs() }.resolve(name).writeBytes(bytes)
        return Uri.Builder().scheme("content").authority("test.source").appendPath(name).build()
    }

    private fun zip(vararg entries: Pair<String, ByteArray>, charset: Charset = Charsets.UTF_8) = ByteArrayOutputStream().also { o ->
        ZipOutputStream(o, charset).use { z -> entries.forEach { (n, b) -> z.putNextEntry(ZipEntry(n)); z.write(b); z.closeEntry() } }
    }.toByteArray()

    private fun import(name: String, bytes: ByteArray = pdf(name)): List<Importer.Status> {
        results.clear()
        Importer(app, library, target) { results += it }.import(listOf(source(name, bytes)))
        return results.map { it.status }
    }

    @Test fun lesFichiersDunPatronSontRegroupes() {
        assertEquals(listOf(NEW), import("Deer&Doe - Robe Magnolia - 34-46 - A4.pdf"))
        assertEquals(listOf(ADDED), import("magnolia_dress_A0.pdf"))
        assertEquals(listOf(ADDED), import("Livret d'instructions Magnolia.pdf"))
        val p = library.patterns().single()
        assertEquals(listOf("Robe Magnolia", "Deer & Doe", Category.ROBE, "34–46"), listOf(p.name, p.brand, p.category, p.sizes))
        assertEquals(listOf(Format.A0, Format.A4), p.formats)
    }

    @Test fun deuxMarquesNeSontPasConfondues() {
        import("Burda Robe Anna.pdf"); import("Simplicity Robe Anna.pdf"); import("Burda Jupe Anna.pdf")
        assertEquals(3, library.patterns().size)
        import("Anna A0.pdf") // Ambigu : on ne devine pas.
        assertEquals(4, library.patterns().size)
    }

    @Test fun marqueInconnue() {
        import("Atelier Lin Jupe Garance 36-48.pdf")
        assertEquals(listOf(ADDED), import("Garance_instructions.pdf"))
        import("Atelier Lin - Robe Capucine.pdf")
        assertEquals(listOf(ADDED), import("Livret Capucine.pdf"))
        import("Atelier Zou Capucine robe.pdf") // Deux « Capucine » possibles désormais.
        import("Capucine A0.pdf")
        assertEquals(listOf(NEW), import("scan_0412.pdf") )
        assertEquals(listOf(NEW), import("scan 0412.pdf"))
        assertEquals("Atelier Lin", library.patterns().first { it.name == "Robe Capucine" }.brand)
    }

    @Test fun doublonEtFauxPdf() {
        import("Robe Anna.pdf", pdf("x"))
        assertEquals(listOf(DUPLICATE), import("autre nom.pdf", pdf("x")))
        assertEquals(listOf(NOT_PDF), import("Robe Lea.pdf", "<html>".toByteArray()))
        assertEquals(1, library.patterns().size)
        assertEquals(1, File(app.filesDir, "pdf").list()!!.size)
        assertEquals(0, File(app.cacheDir, "import").list()!!.size)
    }

    @Test fun zipDeBoutique() {
        val z = zip("A4.pdf" to pdf("1"), "A0.pdf" to pdf("2"), "Instructions.pdf" to pdf("3"), "__MACOSX/._A4.pdf" to pdf("4"), "lisezmoi.txt" to pdf("5"))
        assertEquals(listOf(NEW, ADDED, ADDED), import("Deer and Doe - Robe Magnolia.zip", z))
        assertEquals("Robe Magnolia", library.patterns().single().name)
        assertEquals(listOf(EMPTY_ZIP), import("vide.zip", zip("a.txt" to pdf("6"))))
        assertEquals(listOf(UNREADABLE), import("casse.zip", "PK\u0003\u0004zzzz".toByteArray()))
    }

    @Test fun zipWindowsAvecAccents() {
        import("lot.zip", zip("Débardeur Léa.pdf" to pdf("1"), charset = Charset.forName("IBM850")))
        assertEquals("Débardeur Léa" to Category.TOP, library.patterns().single().let { it.name to it.category })
    }

    @Test fun lesCorrectionsSontRetenues() {
        import("Lou A4.pdf")
        val p = library.patterns().single()
        library.save(p.copy(name = "Ma jupe préférée", brand = "Atelier Zoé", category = Category.JUPE))
        assertEquals(listOf(ADDED), import("Lou A0.pdf"))
        assertEquals("Ma jupe préférée", library.patterns().single().name)
        import("atelier zoe - Pantalon Max.pdf")
        assertEquals("Atelier Zoé", library.patterns().first { it.category == Category.PANTALON }.brand)
    }

    @Test fun fusionPuisSeparation() {
        import("Robe Anna.pdf"); import("Jupe Lea.pdf")
        val (lea, anna) = library.patterns().partition { it.name == "Jupe Lea" }.let { it.first[0] to it.second[0] }
        library.merge(lea.id, anna.id)
        assertEquals(2, library.files(library.patterns().single().id).size)
        library.split(library.files().first { it.name.startsWith("Jupe") }.id)
        assertEquals(setOf("Robe Anna", "Jupe Lea"), library.patterns().map { it.name }.toSet())
        library.patterns().forEach { library.deletePattern(it.id) }
        assertEquals(0, library.files().size)
        assertEquals(0, File(app.filesDir, "pdf").list()!!.size)
    }

    @Test fun sauvegardePuisRestauration() {
        import("Deer&Doe Robe Magnolia A4.pdf"); import("Magnolia A0.pdf"); import("robe.pdf")
        val p = library.patterns().first { it.brand != null }
        library.save(p.copy(name = "Magnolia / fleurs", notes = "3 m de viscose", audience = Audience.FEMME))
        val before = library.patterns().map { it.copy(id = 0) }
        val out = ByteArrayOutputStream()
        Backup.write(library, out, { it.name }, "Sans marque")
        library.patterns().forEach { library.deletePattern(it.id) }

        assertEquals(listOf(NEW, NEW, ADDED).sorted(), import("faufil.zip", out.toByteArray()).sorted())
        assertEquals(before, library.patterns().map { it.copy(id = 0) })
        assertEquals(listOf(DUPLICATE, DUPLICATE, DUPLICATE), import("faufil.zip", out.toByteArray()))
        assertEquals(2, library.patterns().size)
    }

    private fun photo(w: Int = 2000, h: Int = 1000) = File(app.cacheDir, "p.png").apply {
        val b = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
        outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun images() = File(app.filesDir, "images").list()!!.size

    private fun bare(p: Pattern) = p.copy(id = 0, image = null, cover = null)

    @Test fun patronPapierSauvegardeEtRestaure() {
        val image = library.addImage(photo())
        library.save(
            Pattern(
                name = "Robe Anna", brand = "Burda", category = Category.ROBE, status = Status.TODO, paper = true,
                location = "Burda 05/2023", tags = listOf("maille", "cadeau"), image = image, links = listOf("https://pin.it/abc"),
            )
        )
        library.save(Pattern(name = "Jupe simple", category = Category.JUPE, paper = true))
        import("Pantalon Max.pdf")
        library.patterns().first { it.name == "Pantalon Max" }.let { library.save(it.copy(status = Status.DONE, tags = listOf("été"))) }
        val before = library.patterns().map(::bare)
        val out = ByteArrayOutputStream()
        Backup.write(library, out, { it.name }, "Sans marque")
        library.patterns().forEach { library.deletePattern(it.id) }
        assertEquals(0, images())

        assertEquals(listOf(NEW, NEW, NEW), import("s.zip", out.toByteArray()))
        assertEquals(before, library.patterns().map(::bare))
        assertEquals(1, images())
        assertTrue(library.imageOf(library.patterns().first { it.image != null }.image!!).length() > 0)
        assertEquals(listOf(DUPLICATE, DUPLICATE, DUPLICATE), import("s.zip", out.toByteArray()))
        assertEquals(3, library.patterns().size)
        assertEquals(1, images())
    }

    @Test fun unPdfRejointLePatronPapier() {
        library.save(Pattern(name = "Robe Anna", brand = "Burda", category = Category.ROBE, paper = true, tags = listOf("maille")))
        assertEquals(listOf(ADDED), import("burda_robe_anna_A4.pdf"))
        val p = library.patterns().single()
        assertEquals(listOf(true, listOf("maille"), 1), listOf(p.paper, p.tags, p.fileCount))
    }

    @Test fun ajoutDansUnPatronChoisi() {
        target = library.save(Pattern(name = "Robe Anna", category = Category.ROBE, paper = true))
        assertEquals(listOf(ADDED, ADDED), import("jupe zoe.zip", zip("xyz_A4.pdf" to pdf("1"), "Livret.pdf" to pdf("2"))))
        assertEquals(2, library.patterns().single().fileCount)
        val f = library.files().first { it.name == "xyz_A4.pdf" }
        library.setKind(f.id, Kind.INSTRUCTIONS)
        assertEquals(Kind.INSTRUCTIONS, library.file(f.id)!!.kind)
    }

    @Test fun ancienneSauvegardeSansNouveauxChamps() {
        val json = """{"version":1,"patterns":[{"name":"Lou","category":"JUPE","notes":"n","addedAt":5,"files":[{"path":"a/Lou.pdf","name":"Lou.pdf","key":"lou","format":"A4","kind":"PATTERN"}]}]}"""
        assertEquals(listOf(NEW), import("v1.zip", zip("faufil.json" to json.toByteArray(), "a/Lou.pdf" to pdf("1"))))
        val p = library.patterns().single()
        assertEquals(listOf("Lou", Category.JUPE, Status.NONE, false, emptyList<String>()), listOf(p.name, p.category, p.status, p.paper, p.tags))
    }

    @Test fun liensDeModeles() {
        assertEquals("https://www.instagram.com/p/Cxyz/", Links.find("Regarde ! https://www.instagram.com/p/Cxyz/?igsh=MWQ1&utm_source=ig."))
        assertEquals("https://blog.fr/a?id=3", Links.find("https://blog.fr/a?id=3&fbclid=z"))
        assertEquals("https://pin.it/4aBc", Links.find("Robe\nhttps://pin.it/4aBc"))
        for (t in listOf("rien", "javascript:alert(1)", "intent://x#Intent;end", "file:///data/x", "https://")) assertNull(t, Links.find(t))
        assertEquals(
            listOf("Instagram", "Pinterest", "Pinterest", "faux-pinterest.com.pirate.fr", "blog.fr"),
            listOf("https://www.instagram.com/p/x", "https://fr.pinterest.com/pin/1", "https://pin.it/x", "https://faux-pinterest.com.pirate.fr/", "https://blog.fr/a").map(Links::site),
        )
        val p = Pattern(name = "Robe Éléa n°2", brand = "Deer & Doe")
        assertEquals("https://www.pinterest.com/search/pins/?q=Robe%20%C3%89l%C3%A9a%20n%C2%B02%20Deer%20%26%20Doe", Links.pinterest(p))
        assertEquals("https://www.instagram.com/explore/tags/robeelean2/", Links.instagram(p))
    }

    @Test fun liensSuspectsRefusesALaRestauration() {
        val json = """{"version":3,"patterns":[{"name":"Lou","category":"JUPE","links":["intent://x","https://pin.it/a"],"files":[]}]}"""
        assertEquals(listOf("https://pin.it/a"), Backup.readManifest(json).cards.single().pattern.links)
    }

    @Test fun migrationDepuisLaPremiereVersion() {
        val path = app.getDatabasePath("faufil.db").apply { parentFile!!.mkdirs() }
        android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(path, null).use { db ->
            db.execSQL("CREATE TABLE pattern(id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, brand TEXT, category TEXT NOT NULL, audience TEXT, sizes TEXT, notes TEXT NOT NULL, added_at INTEGER NOT NULL)")
            db.execSQL("CREATE TABLE file(id INTEGER PRIMARY KEY AUTOINCREMENT, pattern_id INTEGER NOT NULL REFERENCES pattern(id) ON DELETE CASCADE, name TEXT NOT NULL, sha TEXT NOT NULL UNIQUE, size INTEGER NOT NULL, key TEXT NOT NULL, format TEXT NOT NULL, kind TEXT NOT NULL, pages INTEGER NOT NULL)")
            db.execSQL("INSERT INTO pattern(name, category, notes, added_at) VALUES('Robe Lou', 'ROBE', '', 1)")
            db.version = 1
        }
        val p = library.patterns().single()
        assertEquals("Robe Lou", p.name)
        library.save(p.copy(status = Status.DONE, tags = listOf("a", "b")))
        assertEquals(listOf("a", "b"), library.pattern(p.id)!!.tags)
    }

    @Test fun photosReduitesEtNettoyees() {
        val a = library.addImage(photo())
        assertEquals(1200, Images.decode(library.imageOf(a), 5000)!!.width)
        val id = library.save(Pattern(name = "Robe Anna", image = a))
        val b = library.addImage(photo(100, 50))
        library.save(library.pattern(id)!!.copy(image = b))
        assertEquals(1, images())
        val other = library.save(Pattern(name = "Robe Lea", tags = listOf("Maille"), paper = true, location = "Boîte 2"))
        library.save(library.pattern(id)!!.copy(tags = listOf("maille", "été")))
        library.merge(id, other)
        val p = library.patterns().single()
        assertEquals(listOf(b, listOf("Maille", "été"), true, "Boîte 2"), listOf(p.image, p.tags, p.paper, p.location))
        assertEquals(1, images())
        assertThrows(Exception::class.java) { library.addImage(File(app.cacheDir, "x").apply { writeText("pas une image") }) }
        assertEquals(1, images())
    }

    @Test fun refuseLesCheminsDeFichiers() {
        val f = File(app.cacheDir, "Robe.pdf").apply { writeBytes(pdf("z")) }
        Importer(app, library, target) { results += it }.import(listOf(Uri.fromFile(f)))
        assertEquals(UNREADABLE, results.single().status)
    }

    @Test fun arborescencePourLesAutresApps() {
        import("Deer&Doe Robe Magnolia A4.pdf")
        val provider = LibraryProvider().apply {
            attachInfo(app, ProviderInfo().apply {
                authority = "t"; exported = true; grantUriPermissions = true
                readPermission = android.Manifest.permission.MANAGE_DOCUMENTS; writePermission = readPermission
            })
        }
        var id = "root"
        val names = mutableListOf<String>()
        repeat(4) {
            provider.queryChildDocuments(id, null, null as String?).use { c ->
                assertEquals(1, c.count); c.moveToFirst()
                val child = c.getString(c.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID))
                assertTrue(provider.isChildDocument(id, child) && provider.isChildDocument("root", child))
                id = child
                names += c.getString(c.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME))
            }
        }
        assertEquals(listOf("Dresses", "Deer & Doe", "Robe Magnolia", "Deer&Doe Robe Magnolia A4.pdf"), names)
        provider.openDocument(id, "r", null).close()
        assertThrows(java.io.FileNotFoundException::class.java) { provider.openDocument(id, "w", null) }
    }

    @Test fun formatDeduitDesDimensions() {
        assertEquals(Format.A4, Pdf.formatOf(595, 842))
        assertEquals(Format.LETTER, Pdf.formatOf(612, 792))
        assertEquals(Format.A0, Pdf.formatOf(2384, 3370))
        assertEquals(Format.UNKNOWN, Pdf.formatOf(300, 300))
    }
}
