package org.faufil.ui

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.view.View
import android.view.WindowManager
import android.widget.ArrayAdapter
import android.widget.AutoCompleteTextView
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import org.faufil.App
import org.faufil.R
import org.faufil.classify.Audience
import org.faufil.classify.Category
import org.faufil.classify.Classifier
import org.faufil.data.LibraryProvider
import org.faufil.data.Pattern

/** Modifie une fiche, ou en crée une pour un patron papier quand l'identifiant est 0. */
class EditActivity : Activity() {
    companion object {
        private const val CAMERA = 1
        private const val PICK = 2

        fun intent(c: Context, id: Long): Intent = Intent(c, EditActivity::class.java).putExtra("id", id)

        /** « Maille, maille , Cadeau » donne deux étiquettes, écrites comme les étiquettes déjà connues. */
        fun parseTags(text: String, known: List<String>) = text.split(',').map(String::trim).filter(String::isNotEmpty)
            .map { t -> known.find { Classifier.normalize(it) == Classifier.normalize(t) } ?: t }
            .distinctBy(Classifier::normalize)
    }

    private val library get() = (application as App).library
    private val audiences = listOf<Audience?>(null) + Audience.entries
    private lateinit var pattern: Pattern
    private var knownTags = emptyList<String>()

    /** Photo de la fiche telle qu'elle sera enregistrée. */
    private var image: String? = null
    private val tags = mutableListOf<String>()
    private val back = BackGuard(this) { leave() }
    private var saved = false

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        setContentView(R.layout.activity_edit)
        fitSystemBars()
        val id = intent.getLongExtra("id", 0)
        findViewById<TextView>(R.id.title).setText(if (id == 0L) R.string.new_paper else R.string.edit)
        findViewById<View>(R.id.back).setOnClickListener { leave() }
        // Une seule fiche, lue par sa clé primaire : assez rapide pour le fil principal,
        // et les champs existent avant la restauration d'état après rotation.
        pattern = if (id == 0L) Pattern(name = "", paper = true) else library.pattern(id) ?: return finish()
        knownTags = library.tags()

        spinner(R.id.category).adapter = labels(Category.entries.map { getString(it.label) })
        spinner(R.id.audience).adapter = labels(audiences.map { getString(it?.label ?: R.string.unspecified) })
        findViewById<AutoCompleteTextView>(R.id.brand).setAdapter(suggestions((library.brands() + Classifier.knownBrands).distinct().sorted()))
        if (state == null) {
            image = pattern.image
            field(R.id.name).setText(pattern.name)
            field(R.id.brand).setText(pattern.brand)
            field(R.id.sizes).setText(pattern.sizes)
            field(R.id.notes).setText(pattern.notes)
            field(R.id.location).setText(pattern.location)
            tags += pattern.tags
            findViewById<CheckBox>(R.id.paper).isChecked = pattern.paper
            spinner(R.id.category).setSelection(pattern.category.ordinal)
            spinner(R.id.audience).setSelection(audiences.indexOf(pattern.audience))
        } else {
            image = state.getString("image")
            tags += state.getStringArray("tags").orEmpty()
        }
        showTags()
        val paper = findViewById<CheckBox>(R.id.paper)
        fun showLocation() { findViewById<View>(R.id.location_block).visibility = if (paper.isChecked || text(R.id.location) != null) View.VISIBLE else View.GONE }
        paper.setOnCheckedChangeListener { _, _ -> showLocation() }
        showLocation()
        back.enabled = true
        findViewById<View>(R.id.cover_frame).clipToOutline = true
        showImage()
        findViewById<View>(R.id.change_cover).setOnClickListener(::imageMenu)
        findViewById<View>(R.id.save).setOnClickListener { save() }
    }

    override fun onSaveInstanceState(state: Bundle) {
        super.onSaveInstanceState(state)
        state.putString("image", image)
        state.putStringArray("tags", tags.toTypedArray())
    }

    override fun onDestroy() {
        super.onDestroy()
        if (isFinishing && !saved && ::pattern.isInitialized) replaceImage(pattern.image)
    }

    @SuppressLint("GestureBackNavigation") // BackGuard s'en charge à partir d'Android 13.
    @Deprecated("Remplacé par BackGuard depuis Android 13")
    override fun onBackPressed() {
        @Suppress("DEPRECATION")
        if (!back.intercept()) super.onBackPressed()
    }

    /** On ne quitte pas une saisie en cours sans le dire. */
    private fun leave() {
        if (read() == pattern) return finish()
        AlertDialog.Builder(this).setMessage(R.string.discard_text)
            .setPositiveButton(R.string.discard) { _, _ -> finish() }.setNegativeButton(R.string.keep_editing, null).show()
    }

    /** Les étiquettes déjà connues s'activent d'un appui ; la dernière pastille en crée une. */
    private fun showTags() {
        val row = findViewById<LinearLayout>(R.id.tags)
        row.removeAllViews()
        row.addView(chip(getString(R.string.new_tag), false) { askTag() }.icon(R.drawable.ic_add))
        for (t in (tags + knownTags).distinctBy(Classifier::normalize)) {
            row.addView(chip("#$t", t in tags) { if (!tags.remove(t)) tags += t; showTags() })
        }
    }

    private fun askTag() {
        val view = layoutInflater.inflate(R.layout.dialog_tag, null)
        val input = view.findViewById<EditText>(R.id.tag)
        // Sans champ actif au retour, le clavier reste fermé et laisse voir la nouvelle pastille.
        findViewById<View>(R.id.form).requestFocus()
        val dialog = AlertDialog.Builder(this).setTitle(R.string.new_tag).setView(view)
            .setPositiveButton(R.string.add_tag) { _, _ ->
                hideKeyboard(input)
                val added = parseTags(input.text.toString(), tags + knownTags)
                tags += added.filter { it !in tags }
                showTags()
            }
            .setNegativeButton(R.string.cancel) { _, _ -> hideKeyboard(input) }.create()
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
        dialog.show()
        input.requestFocus()
    }

    /** Change la photo en effaçant la précédente, sauf si c'est celle de la fiche enregistrée. */
    private fun replaceImage(name: String?) {
        image?.takeIf { it != name && it != pattern.image }?.let { library.imageOf(it).delete() }
        image = name
    }

    private fun showImage() {
        val files = if (pattern.id == 0L) emptyList() else library.files(pattern.id)
        findViewById<ImageView>(R.id.cover).showCover(library.coverOf(pattern.copy(image = image), files), pattern.category)
    }

    private fun imageMenu(anchor: View) = PopupMenu(this, anchor).run {
        menu.add(R.string.take_photo).setOnMenuItemClickListener {
            val uri = LibraryProvider.photoUri("$packageName.library")
            LibraryProvider.photoFile(this@EditActivity).run { delete(); createNewFile() }
            launch(Intent(MediaStore.ACTION_IMAGE_CAPTURE).putExtra(MediaStore.EXTRA_OUTPUT, uri)
                .addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)
                .apply { clipData = ClipData.newRawUri(null, uri) }, CAMERA)
            true
        }
        menu.add(R.string.pick_photo).setOnMenuItemClickListener {
            launch(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"), PICK)
            true
        }
        if (image != null) menu.add(R.string.remove_photo).setOnMenuItemClickListener { replaceImage(null); showImage(); true }
        show()
    }

    private fun launch(intent: Intent, code: Int) = try {
        startActivityForResult(intent, code)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(this, R.string.no_camera, Toast.LENGTH_LONG).show()
    }

    @Deprecated("L'équivalent moderne est dans AndroidX")
    override fun onActivityResult(request: Int, result: Int, data: Intent?) {
        if (result != RESULT_OK) return
        when (request) {
            CAMERA -> loadImage(null)
            PICK -> data?.data?.let(::loadImage)
        }
    }

    /** [uri] null : le cliché que l'appareil photo vient de déposer. */
    private fun loadImage(uri: Uri?) {
        val app = application as App
        App.async(work@{
            if (uri != null) return@work app.library.addImage(app, uri)
            val photo = LibraryProvider.photoFile(app)
            try {
                app.library.addImage(photo)
            } catch (_: Exception) {
                null
            } finally {
                photo.delete()
            }
        }) { name ->
            when {
                name == null -> Toast.makeText(app, R.string.photo_failed, Toast.LENGTH_LONG).show()
                isDestroyed -> app.library.imageOf(name).delete()
                else -> { replaceImage(name); showImage() }
            }
        }
    }

    private fun save() {
        var p = read()
        if (p.name.isEmpty()) {
            field(R.id.name).error = getString(R.string.name_required)
            field(R.id.name).requestFocus()
            return
        }
        if (p.id == 0L) {
            // Un nouveau patron se range d'après son nom, comme un PDF ; ce qui est saisi l'emporte.
            val guess = Classifier.classify(p.name, userBrands = library.brands())
            p = p.copy(
                brand = p.brand ?: guess.brand,
                category = if (p.category == Category.A_TRIER) guess.category else p.category,
                audience = p.audience ?: guess.audience,
            )
        }
        val id = library.save(p)
        saved = true
        if (p.id == 0L) startActivity(DetailActivity.intent(this, id))
        finish()
    }

    /** La fiche telle qu'elle est à l'écran. */
    private fun read() = pattern.copy(
        name = text(R.id.name).orEmpty(),
        brand = text(R.id.brand),
        category = Category.entries[spinner(R.id.category).selectedItemPosition],
        audience = audiences[spinner(R.id.audience).selectedItemPosition],
        sizes = text(R.id.sizes),
        notes = text(R.id.notes).orEmpty(),
        paper = findViewById<CheckBox>(R.id.paper).isChecked,
        location = text(R.id.location),
        tags = tags.toList(),
        image = image,
    )

    private fun text(id: Int) = field(id).text.toString().trim().ifEmpty { null }
    private fun field(id: Int) = findViewById<EditText>(id)
    private fun spinner(id: Int) = findViewById<Spinner>(id)
    private fun suggestions(items: List<String>) = ArrayAdapter(this, android.R.layout.simple_dropdown_item_1line, items)
    private fun labels(items: List<String>) =
        ArrayAdapter(this, android.R.layout.simple_spinner_item, items).apply { setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }
}
