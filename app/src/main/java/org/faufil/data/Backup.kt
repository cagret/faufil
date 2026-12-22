package org.faufil.data

import org.faufil.classify.Audience
import org.faufil.classify.Category
import org.faufil.classify.Format
import org.faufil.classify.Kind
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Sauvegarde : un ZIP lisible partout, rangé en Rayon/Marque/Patron/fichier.pdf, plus un index JSON. */
object Backup {
    const val MANIFEST = "faufil.json"

    private const val IMAGES = "Photos"

    /** Une fiche de la sauvegarde. [image] est le chemin de sa photo dans le ZIP. */
    class Card(val pattern: Pattern, val image: String?)

    class Manifest(val cards: List<Card>, val files: Map<String, Entry>)

    class Entry(val index: Int, val name: String, val key: String, val format: Format, val kind: Kind)

    fun safeName(s: String) = s.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "-").trim(' ', '.').take(120).ifEmpty { "-" }

    fun write(library: Library, out: OutputStream, folder: (Category) -> String, noBrand: String) {
        val used = mutableSetOf<String>()
        val paths = mutableListOf<Pair<String, PatternFile>>()
        val photos = mutableListOf<Pair<String, String>>()
        val json = JSONArray()
        for (p in library.patterns()) {
            val files = JSONArray()
            val base = listOf(folder(p.category), p.brand ?: noBrand, p.name).joinToString("/") { safeName(it) }
            for (f in library.files(p.id)) {
                val name = safeName(f.name.removeSuffix(".pdf"))
                val path = generateSequence(1) { it + 1 }
                    .map { n -> if (n == 1) "$base/$name.pdf" else "$base/$name ($n).pdf" }
                    .first { used.add(it.lowercase()) }
                paths += path to f
                files.put(
                    JSONObject().put("path", path).put("name", f.name).put("key", f.key)
                        .put("format", f.format.name).put("kind", f.kind.name)
                )
            }
            val photo = p.image?.takeIf { library.imageOf(it).exists() }?.let { "$IMAGES/${photos.size + 1}.jpg" }
            if (photo != null) photos += photo to p.image
            json.put(
                JSONObject().put("name", p.name).put("brand", p.brand).put("category", p.category.name)
                    .put("audience", p.audience?.name).put("sizes", p.sizes).put("notes", p.notes)
                    .put("addedAt", p.addedAt).put("status", p.status.name).put("paper", p.paper)
                    .put("location", p.location).put("tags", JSONArray(p.tags)).put("links", JSONArray(p.links)).put("image", photo).put("files", files)
            )
        }
        ZipOutputStream(out.buffered()).use { zip ->
            zip.putNextEntry(ZipEntry(MANIFEST))
            zip.write(JSONObject().put("version", 3).put("patterns", json).toString(1).toByteArray())
            zip.closeEntry()
            val sources = paths.map { (path, f) -> path to library.fileOf(f.sha) } + photos.map { (path, name) -> path to library.imageOf(name) }
            for ((path, source) in sources) {
                zip.putNextEntry(ZipEntry(path))
                source.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
    }

    fun readManifest(text: String): Manifest {
        val cards = mutableListOf<Card>()
        val entries = mutableMapOf<String, Entry>()
        val patterns = JSONObject(text).getJSONArray("patterns")
        for (i in 0 until patterns.length()) {
            val o = patterns.getJSONObject(i)
            val p = Pattern(
                name = o.getString("name"), brand = o.text("brand"), category = Category.of(o.text("category")),
                audience = Audience.of(o.text("audience")), sizes = o.text("sizes"), notes = o.text("notes").orEmpty(),
                addedAt = o.optLong("addedAt", System.currentTimeMillis()),
                // Absents des sauvegardes plus anciennes.
                status = Status.of(o.text("status")), paper = o.optBoolean("paper"), location = o.text("location"),
                tags = o.list("tags"),
                // Un lien s'ouvre d'un appui : une sauvegarde trafiquée ne doit pas en glisser d'un autre genre.
                links = o.list("links").mapNotNull(Links::find),
            )
            cards += Card(p, o.text("image"))
            val files = o.getJSONArray("files")
            for (j in 0 until files.length()) {
                val f = files.getJSONObject(j)
                entries[f.getString("path")] =
                    Entry(i, f.getString("name"), f.text("key").orEmpty(), Format.of(f.text("format")), Kind.of(f.text("kind")))
            }
        }
        return Manifest(cards, entries)
    }

    private fun JSONObject.list(k: String) = optJSONArray(k)?.let { a -> (0 until a.length()).map(a::getString) }.orEmpty()
    private fun JSONObject.text(k: String) = if (isNull(k)) null else optString(k)
}
