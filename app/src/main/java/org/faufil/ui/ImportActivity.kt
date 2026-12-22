package org.faufil.ui

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.ListView
import android.widget.TextView
import org.faufil.App
import org.faufil.R
import org.faufil.classify.Category
import org.faufil.data.Importer.Result
import org.faufil.data.Importer.Status
import org.faufil.data.Pattern

/** Reçoit les fichiers partagés par d'autres apps et montre où chaque PDF a été rangé. */
class ImportActivity : Activity() {
    private val queue get() = (application as App).imports
    private var rows = emptyList<Pair<Result, Pattern?>>()
    private var loading = false
    private var stale = false
    private val adapter = ResultAdapter()

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        setContentView(R.layout.activity_import)
        fitSystemBars()
        findViewById<View>(R.id.back).setOnClickListener { finish() }
        findViewById<ListView>(R.id.list).let { list ->
            list.adapter = adapter
            list.setOnItemClickListener { _, _, i, _ -> rows[i].second?.let { startActivity(DetailActivity.intent(this, it.id)) } }
        }
        val shared = intent.action != null
        findViewById<TextView>(R.id.done).run {
            // Venu d'une autre app, « Terminé » y ramènerait sans avoir montré la bibliothèque.
            if (shared) setText(R.string.open_library)
            setOnClickListener {
                if (shared) startActivity(
                    Intent(this@ImportActivity, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                )
                finish()
            }
        }
        if (state == null) intent.uris().takeIf { it.isNotEmpty() }?.let(queue::add)
    }

    override fun onResume() {
        super.onResume()
        queue.listener = ::refresh
        refresh()
    }

    override fun onPause() {
        super.onPause()
        queue.listener = null
    }

    private fun refresh() {
        load()
        val running = queue.running
        findViewById<View>(R.id.progress).visibility = if (running) View.VISIBLE else View.INVISIBLE
        findViewById<View>(R.id.done).visibility = if (running) View.GONE else View.VISIBLE
        showSummary()
    }

    private fun showSummary() {
        val filed = rows.count { (r, p) -> (r.status == Status.NEW || r.status == Status.ADDED) && p != null && p.category != Category.A_TRIER }
        val toCheck = rows.count(::needsAttention)
        findViewById<TextView>(R.id.title).setText(
            when {
                queue.running -> R.string.importing
                filed > 0 && toCheck == 0 -> R.string.import_done
                else -> R.string.import_finished
            }
        )
        findViewById<TextView>(R.id.summary).text = if (queue.results.isEmpty() && !queue.running) getString(R.string.nothing_imported) else dots(
            if (filed > 0 || toCheck == 0) resources.getQuantityString(R.plurals.filed, filed, filed) else null,
            if (toCheck > 0) resources.getQuantityString(R.plurals.to_check, toCheck, toCheck) else null,
        )
    }

    private fun needsAttention(row: Pair<Result, Pattern?>) = row.second == null || row.second?.category == Category.A_TRIER

    /** Une seule relecture à la fois : un gros import notifie bien plus vite que l'écran ne se met à jour. */
    private fun load() {
        stale = loading
        if (loading) return
        loading = true
        val results = queue.results.toList()
        val library = (application as App).library
        App.async({ results.map { r -> r to r.patternId?.let(library::pattern) } }) {
            loading = false
            // Ce qui attend une décision d'abord, sans bousculer l'ordre du reste.
            rows = it.sortedByDescending(::needsAttention)
            adapter.notifyDataSetChanged()
            showSummary()
            if (stale) load()
        }
    }

    private inner class ResultAdapter : BaseAdapter() {
        override fun getCount() = rows.size
        override fun getItem(i: Int) = rows[i]
        override fun getItemId(i: Int) = i.toLong()
        override fun isEnabled(i: Int) = rows[i].second != null
        override fun getView(i: Int, old: View?, parent: ViewGroup): View {
            val v = old ?: LayoutInflater.from(parent.context).inflate(R.layout.item_result, parent, false)
            val (result, pattern) = rows[i]
            val status = when (result.status) {
                Status.NEW -> null
                Status.ADDED -> R.string.status_added
                Status.DUPLICATE -> R.string.status_duplicate
                Status.NOT_PDF -> R.string.status_not_pdf
                Status.EMPTY_ZIP -> R.string.status_empty_zip
                Status.NO_SPACE -> R.string.status_no_space
                Status.UNREADABLE -> R.string.status_unreadable
            }?.let(::getString)
            v.findViewById<TextView>(R.id.name).text = pattern?.name ?: result.file
            v.findViewById<TextView>(R.id.line1).text = if (pattern == null) status else dots(where(pattern), status)
            v.findViewById<TextView>(R.id.line2).run {
                text = result.file
                visibility = if (pattern == null) View.GONE else View.VISIBLE
            }
            v.findViewById<StitchView>(R.id.stitch).category = pattern?.category
            v.findViewById<View>(R.id.sort).run {
                visibility = if (pattern?.category == Category.A_TRIER) View.VISIBLE else View.GONE
                setOnClickListener { pattern?.let { chooseShelf(it, ::load) } }
            }
            return v
        }
    }
}
