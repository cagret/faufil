package org.faufil.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.format.Formatter
import android.view.View
import android.view.WindowManager
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.TextView
import android.widget.Toast
import org.faufil.App
import org.faufil.R
import org.faufil.classify.Category
import org.faufil.classify.Kind
import org.faufil.data.LibraryProvider
import org.faufil.data.Links
import org.faufil.data.Pattern
import org.faufil.data.PatternFile
import org.faufil.data.Status

class DetailActivity : Activity() {
    companion object {
        private const val PICK = 1

        fun intent(c: Context, id: Long): Intent = Intent(c, DetailActivity::class.java).putExtra("id", id)
    }

    private val library get() = (application as App).library
    private val id get() = intent.getLongExtra("id", 0)

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        setContentView(R.layout.activity_detail)
        fitSystemBars()
        findViewById<View>(R.id.back).setOnClickListener { finish() }
        findViewById<View>(R.id.edit).setOnClickListener { startActivity(EditActivity.intent(this, id)) }
        findViewById<View>(R.id.add_file).setOnClickListener {
            try {
                startActivityForResult(pickIntent(true), PICK)
            } catch (_: ActivityNotFoundException) {
                Toast.makeText(this, R.string.no_camera, Toast.LENGTH_LONG).show()
            }
        }
        findViewById<View>(R.id.cover).setOnClickListener { startActivity(EditActivity.intent(this, id)) }
        findViewById<View>(R.id.more).setOnClickListener { anchor ->
            PopupMenu(this, anchor).run {
                menu.add(R.string.merge).setOnMenuItemClickListener { chooseMerge(); true }
                menu.add(R.string.delete_pattern).setOnMenuItemClickListener { confirmDelete(); true }
                show()
            }
        }
    }

    @Deprecated("L'équivalent moderne est dans AndroidX")
    override fun onActivityResult(request: Int, result: Int, data: Intent?) {
        val uris = data?.uris().orEmpty()
        if (request != PICK || result != RESULT_OK || uris.isEmpty()) return
        (application as App).imports.add(uris, id)
        startActivity(Intent(this, ImportActivity::class.java))
    }

    override fun onResume() {
        super.onResume()
        reload()
    }

    private fun reload() = App.async({ library.pattern(id) to library.files(id) }) { (p, files) ->
        if (p == null) finish() else show(p, files)
    }

    private fun show(p: Pattern, files: List<PatternFile>) {
        findViewById<TextView>(R.id.name).text = p.name
        findViewById<View>(R.id.root).line(R.id.brand, p.brand)
        showInfo(p)
        showLinks(p)
        findViewById<LinearLayout>(R.id.status).run {
            removeAllViews()
            Status.entries.filter { it != Status.NONE }.forEach { s ->
                addView(chip(getString(s.label), p.status == s) {
                    val next = if (p.status == s) Status.NONE else s
                    App.async({ library.pattern(p.id)?.let { library.save(it.copy(status = next)) } }) { reload() }
                })
            }
        }
        findViewById<StitchView>(R.id.stitch).category = p.category
        findViewById<View>(R.id.hero).clipToOutline = true
        val cover = library.coverOf(p, files)
        findViewById<ImageView>(R.id.cover).run {
            layoutParams = layoutParams.apply { height = ((if (cover == null) 200 else 340) * resources.displayMetrics.density).toInt() }
            showCover(cover, p.category, big = true)
        }
        findViewById<TextView>(R.id.notes).run {
            text = p.notes.ifBlank { getString(R.string.notes_empty) }
            setTextColor(getColor(if (p.notes.isBlank()) R.color.ink_soft else R.color.ink))
            setOnClickListener { startActivity(EditActivity.intent(this@DetailActivity, id = p.id)) }
        }
        findViewById<View>(R.id.sort).run {
            visibility = if (p.category == Category.A_TRIER) View.VISIBLE else View.GONE
            setOnClickListener { chooseShelf(p) { reload() } }
        }
        val list = findViewById<LinearLayout>(R.id.files)
        list.removeAllViews()
        for (f in files) {
            val v = layoutInflater.inflate(R.layout.item_file, list, false)
            // Ce que c'est d'abord ; le nom d'origine ne sert qu'à s'y retrouver.
            val booklet = f.kind == Kind.INSTRUCTIONS
            v.findViewById<TextView>(R.id.name).text =
                if (booklet) getString(R.string.instructions) else listOfNotNull(getString(R.string.pattern_sheet), label(f.format)).joinToString(" ")
            v.findViewById<ImageView>(R.id.icon).setImageResource(if (booklet) R.drawable.ic_booklet else R.drawable.ic_sheet)
            v.findViewById<TextView>(R.id.line2).text = f.name
            v.findViewById<TextView>(R.id.line1).text = dots(
                if (f.pages > 0) resources.getQuantityString(R.plurals.pages, f.pages, f.pages) else null,
                Formatter.formatShortFileSize(this, f.size),
            )
            v.setOnClickListener { open(f) }
            v.findViewById<View>(R.id.more).setOnClickListener { fileMenu(it, f, files.size > 1) }
            list.addView(v)
        }
    }

    private fun showInfo(p: Pattern) {
        val table = findViewById<LinearLayout>(R.id.info)
        table.removeAllViews()
        fun row(label: Int, value: String?) {
            if (value.isNullOrBlank()) return
            val v = layoutInflater.inflate(R.layout.item_info, table, false)
            v.findViewById<TextView>(R.id.label).setText(label)
            v.findViewById<TextView>(R.id.value).text = value
            table.addView(v)
        }
        row(R.string.category, getString(p.category.label))
        row(R.string.sizes, p.sizes)
        row(R.string.audience, p.audience?.let { getString(it.label) })
        row(R.string.tags, p.tags.joinToString(" ") { "#$it" })
        if (p.paper || p.location != null) row(R.string.paper, p.location ?: getString(R.string.yes))
    }

    private fun showLinks(p: Pattern) {
        val list = findViewById<LinearLayout>(R.id.links)
        list.removeAllViews()
        list.visibility = if (p.links.isEmpty()) View.GONE else View.VISIBLE
        findViewById<View>(R.id.links_hint).visibility = if (p.links.isEmpty()) View.VISIBLE else View.GONE
        for (url in p.links) {
            val v = layoutInflater.inflate(R.layout.item_file, list, false)
            v.findViewById<ImageView>(R.id.icon).setImageResource(R.drawable.ic_link)
            v.findViewById<TextView>(R.id.name).text = Links.site(url)
            v.line(R.id.line1, null)
            v.line(R.id.line2, Links.path(url))
            v.setOnClickListener { browse(url) }
            v.findViewById<View>(R.id.more).setOnClickListener { anchor ->
                PopupMenu(this, anchor).run {
                    menu.add(R.string.open).setOnMenuItemClickListener { browse(url); true }
                    menu.add(R.string.remove_link).setOnMenuItemClickListener { change { it.copy(links = it.links - url) }; true }
                    show()
                }
            }
            list.addView(v)
        }
        fun search(button: Int, url: String) = findViewById<View>(button).setOnClickListener {
            (application as App).searchedFor = p.id
            browse(url)
        }
        search(R.id.pinterest, Links.pinterest(p))
        search(R.id.instagram, Links.instagram(p))
        findViewById<View>(R.id.add_link).setOnClickListener { askLink() }
    }

    private fun change(edit: (Pattern) -> Pattern) = App.async({ library.pattern(id)?.let { library.save(edit(it)) } }) { reload() }

    /** L'app concernée si elle est installée, sinon le navigateur : Faufil lui-même n'a pas accès à Internet. */
    private fun browse(url: String) = try {
        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE))
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(this, R.string.no_browser, Toast.LENGTH_LONG).show()
    }

    private fun askLink() {
        val view = layoutInflater.inflate(R.layout.dialog_link, null)
        val input = view.findViewById<EditText>(R.id.link)
        val dialog = AlertDialog.Builder(this).setTitle(R.string.add_link).setView(view)
            .setPositiveButton(R.string.add_tag) { _, _ ->
                hideKeyboard(input)
                val text = input.text.toString().trim()
                val url = Links.find(text) ?: Links.find("https://$text").takeIf { '.' in text && ' ' !in text }
                if (url == null) Toast.makeText(this, R.string.no_link, Toast.LENGTH_LONG).show()
                else change { it.copy(links = (it.links + url).distinct()) }
            }
            .setNegativeButton(R.string.cancel) { _, _ -> hideKeyboard(input) }.create()
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
        dialog.show()
        input.requestFocus()
    }

    private fun fileMenu(anchor: View, f: PatternFile, canSplit: Boolean) = PopupMenu(this, anchor).run {
        menu.add(R.string.open).setOnMenuItemClickListener { open(f); true }
        menu.add(R.string.share).setOnMenuItemClickListener { share(f); true }
        val other = if (f.kind == Kind.INSTRUCTIONS) Kind.PATTERN else Kind.INSTRUCTIONS
        menu.add(if (other == Kind.INSTRUCTIONS) R.string.is_booklet else R.string.is_sheet).setOnMenuItemClickListener {
            App.async({ library.setKind(f.id, other) }) { reload() }
            true
        }
        if (canSplit) {
            menu.add(R.string.split).setOnMenuItemClickListener {
                App.async({ library.split(f.id) }) { new -> if (new != null) startActivity(intent(this@DetailActivity, new)) }
                true
            }
        }
        menu.add(R.string.delete).setOnMenuItemClickListener {
            confirm(getString(R.string.delete_file_text, f.name)) { App.async({ library.deleteFile(f) }) { reload() } }
            true
        }
        show()
    }

    private fun uri(f: PatternFile) = LibraryProvider.uri("$packageName.library", f)

    private fun open(f: PatternFile) = try {
        startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri(f), "application/pdf").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(this, R.string.no_pdf_viewer, Toast.LENGTH_LONG).show()
    }

    private fun share(f: PatternFile) {
        val send = Intent(Intent.ACTION_SEND).setType("application/pdf").putExtra(Intent.EXTRA_STREAM, uri(f))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = ClipData.newRawUri(f.name, uri(f))
        startActivity(Intent.createChooser(send, null))
    }

    private fun chooseMerge() = App.async({ library.patterns().filter { it.id != id } }) { others ->
        if (isFinishing || isDestroyed) return@async
        if (others.isEmpty()) return@async Toast.makeText(this, R.string.merge_none, Toast.LENGTH_SHORT).show()
        AlertDialog.Builder(this).setTitle(R.string.merge)
            .setItems(others.map { dots(it.name, it.brand) }.toTypedArray()) { _, i ->
                val into = others[i].id
                App.async({ library.merge(id, into) }) { startActivity(intent(this, into)); finish() }
            }
            .setNegativeButton(R.string.cancel, null).show()
    }

    private fun confirmDelete() = confirm(getString(R.string.delete_pattern_text, findViewById<TextView>(R.id.name).text)) {
        App.async({ library.deletePattern(id) }) { finish() }
    }

    private fun confirm(message: String, action: () -> Unit) {
        AlertDialog.Builder(this).setMessage(message).setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.delete) { _, _ -> action() }.show()
    }
}
