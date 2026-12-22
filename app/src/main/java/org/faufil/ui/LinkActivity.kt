package org.faufil.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import org.faufil.App
import org.faufil.R
import org.faufil.classify.Classifier
import org.faufil.data.Links
import org.faufil.data.Pattern

/** Reçoit un lien ou une image partagés depuis une autre app, et demande à quel patron les attacher. */
class LinkActivity : Activity() {
    private val app get() = application as App
    private var all = emptyList<Pattern>()
    private var shown = emptyList<Pattern>()
    private val adapter = Cards()

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        setContentView(R.layout.activity_link)
        fitSystemBars()
        val url = Links.find(intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty())
        val image = if (intent.type?.startsWith("image/") == true) intent.uris().firstOrNull()?.takeIf { it.scheme == "content" } else null
        if (url == null && image == null) {
            Toast.makeText(this, R.string.no_link, Toast.LENGTH_LONG).show()
            return finish()
        }
        findViewById<View>(R.id.back).setOnClickListener { finish() }
        findViewById<TextView>(R.id.summary).text =
            if (image != null) getString(R.string.link_image) else url?.let { dots(Links.site(it), Links.path(it)) }
        findViewById<ListView>(R.id.list).let { list ->
            list.adapter = adapter
            list.setOnItemClickListener { _, _, i, _ -> if (image != null) attachImage(shown[i], image) else attachLink(shown[i], url!!) }
        }
        findViewById<EditText>(R.id.search).addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence, a: Int, b: Int, c: Int) = Unit
            override fun onTextChanged(s: CharSequence, a: Int, b: Int, c: Int) = Unit
            override fun afterTextChanged(s: Editable) = show()
        })
        App.async({ app.library.patterns() }) { found ->
            all = found.sortedByDescending { it.id == app.searchedFor }
            show()
        }
    }

    private fun show() {
        val words = Classifier.normalize(findViewById<EditText>(R.id.search).text.toString()).split(' ').filter(String::isNotEmpty)
        shown = all.filter { p -> Classifier.normalize(dots(p.name, where(p))).let { text -> words.all { it in text } } }
        adapter.notifyDataSetChanged()
        findViewById<View>(R.id.empty).visibility = if (all.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun attachLink(p: Pattern, url: String) {
        val library = app.library
        App.async({ library.pattern(p.id)?.let { library.save(it.copy(links = (it.links + url).distinct())) } }) { done(p) }
    }

    private fun attachImage(p: Pattern, uri: Uri) {
        if (p.image == null) return saveImage(p, uri)
        AlertDialog.Builder(this).setMessage(getString(R.string.replace_photo, p.name))
            .setPositiveButton(R.string.replace) { _, _ -> saveImage(p, uri) }.setNegativeButton(R.string.cancel, null).show()
    }

    private fun saveImage(p: Pattern, uri: Uri) {
        val app = app
        App.async({
            val name = app.library.addImage(app, uri)
            if (name != null) app.library.pattern(p.id)?.let { app.library.save(it.copy(image = name)) }
            name != null
        }) { ok -> if (ok) done(p) else Toast.makeText(app, R.string.photo_failed, Toast.LENGTH_LONG).show() }
    }

    /** On revient d'où l'on vient, pour continuer à flâner. */
    private fun done(p: Pattern) {
        Toast.makeText(this, getString(R.string.link_added, p.name), Toast.LENGTH_LONG).show()
        finish()
    }

    private inner class Cards : BaseAdapter() {
        override fun getCount() = shown.size
        override fun getItem(i: Int) = shown[i]
        override fun getItemId(i: Int) = shown[i].id
        override fun getView(i: Int, old: View?, parent: ViewGroup): View =
            (old ?: layoutInflater.inflate(R.layout.item_pattern, parent, false)).also { bindCard(it, shown[i]) }
    }
}
