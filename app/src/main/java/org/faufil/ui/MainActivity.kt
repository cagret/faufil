package org.faufil.ui

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.DragEvent
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.PopupMenu
import android.widget.TextView
import android.widget.Toast
import org.faufil.App
import org.faufil.R
import org.faufil.classify.Audience
import org.faufil.classify.Category
import org.faufil.classify.Classifier
import org.faufil.data.Backup
import org.faufil.data.Pattern
import org.faufil.data.Status
import java.io.IOException
import java.time.LocalDate

/** La bibliothèque, présentée rayon par rayon. */
class MainActivity : Activity() {

    /** Chaque groupe est un menu déroulant ; on y choisit une valeur, sauf pour les étiquettes qui se cumulent. */
    private enum class Group(val title: Int, val any: Int) {
        SHELF(R.string.category, R.string.any_shelf),
        PROGRESS(R.string.status, R.string.any_progress),
        AUDIENCE(R.string.audience, R.string.any_audience),
        TAG(R.string.tags, R.string.any_tag),
        SUPPORT(R.string.support, R.string.any_support),
    }

    private data class Filter(val group: Group, val value: String) {
        fun accepts(p: Pattern) = when (group) {
            Group.SHELF -> p.category.name == value
            Group.PROGRESS -> p.status.name == value
            Group.AUDIENCE -> p.audience?.name == value
            Group.TAG -> value in p.tags
            Group.SUPPORT -> if (value == PAPER) p.paper else p.fileCount > 0
        }
    }

    private companion object {
        const val PICK = 1
        const val TREE = 2
        const val EXPORT = 3
        const val PAPER = "PAPER"
        const val PDF = "PDF"
    }

    private val app get() = application as App
    private var all: List<Pair<Pattern, String>>? = null
    private val filters = linkedSetOf<Filter>()
    private val adapter = ShelfAdapter()
    private val search get() = findViewById<EditText>(R.id.search)
    private val back = BackGuard(this) { clear() }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        setContentView(R.layout.activity_main)
        fitSystemBars()
        state?.getStringArray("filters")?.forEach {
            val (group, value) = it.split(':', limit = 2)
            filters += Filter(Group.valueOf(group), value)
        }
        findViewById<ListView>(R.id.list).let { list ->
            list.adapter = adapter
            list.setOnItemClickListener { _, _, i, _ -> (adapter.items[i] as? Pattern)?.let { startActivity(DetailActivity.intent(this, it.id)) } }
        }
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence, a: Int, b: Int, c: Int) = Unit
            override fun onTextChanged(s: CharSequence, a: Int, b: Int, c: Int) = Unit
            override fun afterTextChanged(s: Editable) = show()
        })
        search.setOnEditorActionListener { v, _, _ -> hideKeyboard(v); true }
        findViewById<View>(R.id.clear_search).setOnClickListener { search.setText("") }
        findViewById<View>(R.id.clear_all).setOnClickListener { clear() }
        findViewById<View>(R.id.add).setOnClickListener { showAddDialog() }
        findViewById<View>(R.id.more).setOnClickListener(::showMenu)
        findViewById<View>(R.id.root).setOnDragListener { _, e -> onDrag(e) }
        bindAddOptions(findViewById(R.id.empty_library)) {}
        findViewById<StitchView>(R.id.example_stitch).category = Category.ROBE
    }

    override fun onSaveInstanceState(state: Bundle) {
        super.onSaveInstanceState(state)
        state.putStringArray("filters", filters.map { "${it.group}:${it.value}" }.toTypedArray())
    }

    override fun onResume() {
        super.onResume()
        reload()
    }

    @SuppressLint("GestureBackNavigation") // BackGuard s'en charge à partir d'Android 13.
    @Deprecated("Remplacé par BackGuard depuis Android 13")
    override fun onBackPressed() {
        @Suppress("DEPRECATION")
        if (!back.intercept()) super.onBackPressed()
    }

    private fun clear() {
        filters.clear()
        hideKeyboard(search)
        search.setText("")
        show()
    }

    private fun reload() = App.async({
        app.library.patterns().map { p ->
            val text = dots(
                p.name, where(p), p.sizes, p.formats.mapNotNull(::label).joinToString(" "), p.notes, p.location, p.tags.joinToString(" "),
                if (p.paper) getString(R.string.paper) else null, if (p.status == Status.NONE) null else getString(p.status.label),
            )
            p to Classifier.normalize(text)
        }
    }) { all = it; show() }

    private fun show() {
        val all = all ?: return
        val patterns = all.map { it.first }
        filters.retainAll { f -> patterns.any(f::accepts) }
        val words = Classifier.normalize(search.text.toString()).split(' ').filter(String::isNotEmpty)
        val matching = all.filter { (_, text) -> words.all { it in text } }.map { it.first }
        val found = matching.filter { p -> filters.all { it.accepts(p) } }

        adapter.items = found.groupBy { it.category }.toList().sortedBy { (c, _) -> rank(c) }
            .flatMap { (c, own) -> listOf(Header(c, own.size)) + own }
        adapter.notifyDataSetChanged()
        showFilters(patterns, matching)

        val filtering = filters.isNotEmpty() || words.isNotEmpty()
        back.enabled = filtering
        visible(R.id.empty_library, all.isEmpty())
        visible(R.id.no_result, all.isNotEmpty() && found.isEmpty())
        visible(R.id.search_bar, all.isNotEmpty())
        visible(R.id.filter_scroll, all.isNotEmpty())
        visible(R.id.add, all.isNotEmpty())
        visible(R.id.clear_search, search.text.isNotEmpty())
    }

    private fun visible(id: Int, yes: Boolean) {
        findViewById<View>(id).visibility = if (yes) View.VISIBLE else View.GONE
    }

    /** « À trier » passe devant : c'est le seul rayon qui attend quelque chose. */
    private fun rank(c: Category) = if (c == Category.A_TRIER) -1 else c.ordinal

    private fun optionsOf(group: Group, patterns: List<Pattern>): List<Filter> = when (group) {
        Group.SHELF -> patterns.map { it.category }.distinct().sortedBy(::rank).map { it.name }
        Group.PROGRESS -> Status.entries.filter { s -> s != Status.NONE && patterns.any { it.status == s } }.map { it.name }
        Group.AUDIENCE -> Audience.entries.filter { a -> patterns.any { it.audience == a } }.map { it.name }
        Group.TAG -> patterns.flatMap { it.tags }.distinct().sortedBy(Classifier::normalize)
        Group.SUPPORT -> if (patterns.any { it.paper }) listOf(PAPER, PDF) else emptyList()
    }.map { Filter(group, it) }.filter { f -> patterns.any(f::accepts) }

    private fun label(f: Filter): String = when (f.group) {
        Group.SHELF -> getString(Category.of(f.value).label)
        Group.PROGRESS -> getString(Status.of(f.value).label)
        Group.AUDIENCE -> Audience.of(f.value)?.let { getString(it.label) } ?: f.value
        Group.TAG -> "#${f.value}"
        Group.SUPPORT -> getString(if (f.value == PAPER) R.string.paper else R.string.pdf)
    }

    private fun showFilters(patterns: List<Pattern>, matching: List<Pattern>) {
        val row = findViewById<LinearLayout>(R.id.filters)
        row.removeAllViews()
        if (filters.isNotEmpty()) row.addView(chip(getString(R.string.clear), false) { filters.clear(); show() }.icon(R.drawable.ic_close))
        for (group in Group.entries) {
            val options = optionsOf(group, patterns)
            val active = filters.filter { it.group == group }
            // Un filtre qui garderait tout, ou rien, n'aide personne.
            if (active.isEmpty() && options.none { f -> patterns.any { !f.accepts(it) } }) continue
            val text = if (active.isEmpty()) getString(group.title) else active.joinToString(" ", transform = ::label)
            val view = chip(text, active.isNotEmpty()) {}.icon(R.drawable.ic_down, end = true)
            view.setOnClickListener { showOptions(view, group, options, matching) }
            row.addView(view)
        }
    }

    private fun showOptions(anchor: View, group: Group, options: List<Filter>, matching: List<Pattern>) = PopupMenu(this, anchor).run {
        val others = filters.filter { it.group != group || group == Group.TAG }
        val single = group != Group.TAG
        val none = filters.none { it.group == group }
        menu.add(if (single) 0 else 1, options.size + 1, 0, group.any).setOnMenuItemClickListener { filters.removeAll { it.group == group }; show(); true }
        options.forEachIndexed { i, f ->
            val count = matching.count { p -> f.accepts(p) && others.all { it.accepts(p) } }
            menu.add(0, i + 1, 0, "${label(f)}  ($count)").setOnMenuItemClickListener {
                val wasOn = f in filters
                if (group != Group.TAG) filters.removeAll { it.group == group }
                if (wasOn) filters -= f else filters += f
                this@MainActivity.show()
                true
            }
        }
        // Ronds pour un choix unique, cases pour les étiquettes : la forme dit ce qu'on peut cumuler.
        menu.setGroupCheckable(0, true, single)
        options.forEachIndexed { i, f -> if (f in filters) menu.findItem(i + 1).isChecked = true }
        if (single && none) menu.findItem(options.size + 1).isChecked = true
        show()
    }

    /** Les trois façons d'ajouter, expliquées, au même endroit. */
    private fun showAddDialog() {
        val content = layoutInflater.inflate(R.layout.add_options, null)
        val dialog = AlertDialog.Builder(this).setTitle(R.string.add).setView(content).create()
        dialog.window?.setGravity(Gravity.BOTTOM)
        bindAddOptions(content) { dialog.dismiss() }
        dialog.show()
    }

    private fun bindAddOptions(root: View, done: () -> Unit) {
        fun bind(id: Int, action: () -> Unit) = root.findViewById<View>(id).setOnClickListener { done(); action() }
        bind(R.id.option_files) { pick(true) }
        bind(R.id.option_folder) { launch(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), TREE) }
        bind(R.id.option_find) { showSites() }
        bind(R.id.option_paper) { startActivity(EditActivity.intent(this, 0)) }
    }

    private fun showSites() {
        val content = layoutInflater.inflate(R.layout.dialog_sites, null)
        val dialog = AlertDialog.Builder(this).setTitle(R.string.option_find).setView(content).setNegativeButton(R.string.cancel, null).create()
        for (site in Site.entries) {
            val group = content.findViewById<LinearLayout>(if (site.direct) R.id.sites_direct else R.id.sites_steps)
            val v = layoutInflater.inflate(R.layout.item_site, group, false)
            v.findViewById<TextView>(R.id.name).text = site.title
            v.findViewById<TextView>(R.id.line1).setText(site.about)
            v.setOnClickListener { dialog.dismiss(); browse(site.url) }
            group.addView(v)
        }
        dialog.show()
    }

    private fun showMenu(anchor: View) = PopupMenu(this, anchor).run {
        menu.add(R.string.back_up).setOnMenuItemClickListener {
            launch(
                Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/zip")
                    .putExtra(Intent.EXTRA_TITLE, "faufil-${LocalDate.now()}.zip"), EXPORT,
            )
            true
        }
        menu.add(R.string.restore).setOnMenuItemClickListener { pick(false); true }
        menu.add(R.string.about).setOnMenuItemClickListener {
            val version = packageManager.getPackageInfo(packageName, 0).versionName
            AlertDialog.Builder(this@MainActivity).setTitle(R.string.app_name).setMessage(getString(R.string.about_text, version))
                .setPositiveButton(R.string.ok, null).show()
            true
        }
        show()
    }

    private fun pick(pdf: Boolean) = launch(pickIntent(pdf), PICK)

    private fun launch(intent: Intent, code: Int) = try {
        startActivityForResult(intent, code)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(this, R.string.no_camera, Toast.LENGTH_LONG).show()
    }

    @Deprecated("L'équivalent moderne est dans AndroidX")
    override fun onActivityResult(request: Int, result: Int, data: Intent?) {
        if (result != RESULT_OK || data == null) return
        when (request) {
            PICK -> import(data.uris())
            TREE -> data.data?.let { app.imports.addTree(it); startActivity(Intent(this, ImportActivity::class.java)) }
            EXPORT -> data.data?.let(::export)
        }
    }

    private fun import(uris: List<Uri>) {
        if (uris.isEmpty()) return
        app.imports.add(uris)
        startActivity(Intent(this, ImportActivity::class.java))
    }

    private fun export(uri: Uri) {
        Toast.makeText(this, R.string.backup_running, Toast.LENGTH_SHORT).show()
        val app = app
        App.async({
            try {
                val out = app.contentResolver.openOutputStream(uri, "wt") ?: throw IOException("null stream")
                out.use { o -> Backup.write(app.library, o, { app.getString(it.label) }, app.getString(R.string.no_brand)) }
                R.string.backup_done
            } catch (_: Exception) {
                R.string.backup_failed
            }
        }) { Toast.makeText(app, it, Toast.LENGTH_LONG).show() }
    }

    /** Glisser-déposer depuis une autre app, en écran partagé. */
    private fun onDrag(e: DragEvent): Boolean {
        if (e.action != DragEvent.ACTION_DROP) return true
        requestDragAndDropPermissions(e) ?: return false
        import((0 until e.clipData.itemCount).mapNotNull { e.clipData.getItemAt(it).uri })
        return true
    }

    private class Header(val category: Category, val count: Int)

    /** Des en-têtes de rayon, chacun suivi de ses patrons. */
    private inner class ShelfAdapter : BaseAdapter() {
        var items = emptyList<Any>()
        override fun getCount() = items.size
        override fun getItem(i: Int) = items[i]
        override fun getItemId(i: Int) = i.toLong()
        override fun getViewTypeCount() = 2
        override fun getItemViewType(i: Int) = if (items[i] is Header) 0 else 1
        override fun areAllItemsEnabled() = false
        override fun isEnabled(i: Int) = items[i] is Pattern
        override fun getView(i: Int, old: View?, parent: ViewGroup): View {
            val item = items[i]
            val layout = if (item is Header) R.layout.item_shelf else R.layout.item_pattern
            val v = old ?: LayoutInflater.from(parent.context).inflate(layout, parent, false)
            if (item is Header) bind(v, item) else bind(v, item as Pattern)
            return v
        }

        private fun bind(v: View, h: Header) {
            v.findViewById<TextView>(R.id.name).text = getString(R.string.shelf_count, getString(h.category.label), h.count)
            v.findViewById<StitchView>(R.id.stitch).category = h.category
            v.findViewById<View>(R.id.hint).visibility = if (h.category == Category.A_TRIER) View.VISIBLE else View.GONE
        }

        private fun bind(v: View, p: Pattern) {
            bindCard(v, p)
            v.findViewById<View>(R.id.sort).run {
                visibility = if (p.category == Category.A_TRIER) View.VISIBLE else View.GONE
                setOnClickListener { chooseShelf(p) { reload() } }
            }
        }
    }
}

fun pickIntent(pdf: Boolean): Intent {
    val zip = arrayOf("application/zip", "application/x-zip-compressed")
    return Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
        .putExtra(Intent.EXTRA_MIME_TYPES, if (pdf) arrayOf("application/pdf") + zip else zip)
        .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, pdf)
}

@Suppress("DEPRECATION")
fun Intent.uris(): List<Uri> {
    val clip = clipData
    return when {
        action == Intent.ACTION_SEND_MULTIPLE -> getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM).orEmpty()
        action == Intent.ACTION_SEND -> listOfNotNull(getParcelableExtra<Uri>(Intent.EXTRA_STREAM))
        clip != null -> (0 until clip.itemCount).mapNotNull { clip.getItemAt(it).uri }
        else -> listOfNotNull(data)
    }
}
