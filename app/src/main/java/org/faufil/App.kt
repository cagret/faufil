package org.faufil

import android.app.Application
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import org.faufil.data.Covers
import org.faufil.data.Importer
import org.faufil.data.Library
import java.util.concurrent.Executors

class App : Application() {
    /** Le patron dont on vient de chercher des modèles : c'est sûrement à lui que va le prochain lien partagé. */
    var searchedFor: Long = 0

    val library by lazy { Library(this) }
    val covers by lazy { Covers(this, library) }
    val imports by lazy { ImportQueue(this) }

    companion object {
        fun library(c: Context) = (c.applicationContext as App).library
        fun covers(c: Context) = (c.applicationContext as App).covers

        private val main = Handler(Looper.getMainLooper())
        private val background = Executors.newFixedThreadPool(2)

        fun <T> async(work: () -> T, done: (T) -> Unit) = background.execute {
            val result = work()
            main.post { done(result) }
        }

        fun onMain(block: () -> Unit) = main.post(block)
    }
}

/** Import en cours ; survit aux rotations d'écran. À lire et modifier sur le fil principal. */
class ImportQueue(private val app: App) {
    private val executor = Executors.newSingleThreadExecutor()
    private var pending = 0

    val results = mutableListOf<Importer.Result>()
    val running get() = pending > 0
    var listener: (() -> Unit)? = null

    fun add(uris: List<Uri>, target: Long? = null) = start(target) { it.import(uris) }
    fun addTree(tree: Uri) = start { it.importTree(tree) }

    private fun start(target: Long? = null, work: (Importer) -> Unit) {
        if (!running) results.clear()
        pending++
        listener?.invoke()
        executor.execute {
            try {
                work(Importer(app, app.library, target) { r -> App.onMain { results += r; listener?.invoke() } })
            } finally {
                App.onMain { pending--; listener?.invoke() }
            }
        }
    }
}
