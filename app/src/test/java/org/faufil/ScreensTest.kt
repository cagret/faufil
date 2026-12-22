package org.faufil

import android.app.Activity
import android.content.Intent
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import org.faufil.classify.Category
import org.faufil.data.Pattern
import org.faufil.data.Status
import org.faufil.ui.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlertDialog
import org.robolectric.shadows.ShadowPopupMenu

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 34], qualifiers = "fr-rFR")
class ScreensTest {
    private val app get() = RuntimeEnvironment.getApplication() as App

    private fun waitFor(what: String, condition: () -> Boolean) {
        repeat(200) {
            shadowOf(android.os.Looper.getMainLooper()).idle()
            if (condition()) return
            Thread.sleep(10)
        }
        fail("Jamais arrivé : $what")
    }

    private fun Activity.text(id: Int) = findViewById<TextView>(id).text.toString()

    private fun Activity.shown(id: Int) = findViewById<View>(id).visibility == View.VISIBLE

    /** Ce que la liste montre : « [Rayon · n] » pour un en-tête, sinon le nom du patron. */
    private fun Activity.rows(): List<String> = findViewById<ListView>(R.id.list).run {
        (0 until adapter.count).map { i ->
            val name = adapter.getView(i, null, this).findViewById<TextView>(R.id.name).text.toString()
            if (adapter.getItem(i) is Pattern) name else "[$name]"
        }
    }

    private fun Activity.chips(row: Int) = findViewById<LinearLayout>(row).let { r -> (0 until r.childCount).map { r.getChildAt(it) as TextView } }
    private fun Activity.chip(row: Int, text: String) = chips(row).first { it.text.toString() == text }

    /** Ouvre le menu déroulant [filter] et y touche [option]. */
    private fun Activity.choose(filter: String, option: String) {
        chip(R.id.filters, filter).performClick()
        val menu = ShadowPopupMenu.getLatestPopupMenu().menu
        val item = (0 until menu.size()).map(menu::getItem).first { it.title.toString() == option }
        menu.performIdentifierAction(item.itemId, 0)
    }

    @Test fun premierLancementPropositionsVisibles() {
        val main = Robolectric.setupActivity(MainActivity::class.java)
        waitFor("écran vide") { main.shown(R.id.empty_library) }
        assertFalse(main.shown(R.id.search_bar) || main.shown(R.id.add))
        main.findViewById<View>(R.id.option_paper).performClick()
        assertEquals(EditActivity::class.java.name, shadowOf(main).nextStartedActivity.component!!.className)
    }

    @Test fun sitesDePatronsLibres() {
        val main = Robolectric.setupActivity(MainActivity::class.java)
        waitFor("écran vide") { main.shown(R.id.empty_library) }
        main.findViewById<View>(R.id.option_find).performClick()
        val row = ShadowAlertDialog.getLatestAlertDialog().findViewById<TextView>(R.id.name)
        assertEquals("FreeSewing", row.text)
        ((row.parent as View).parent as View).performClick()
        assertEquals("https://freesewing.eu/designs/", shadowOf(main).nextStartedActivity.dataString)
        assertTrue(Site.entries.all { it.url.startsWith("https://") })
    }

    @Test fun listeParRayonEtRecherche() {
        app.library.save(Pattern(name = "Robe Éléa", brand = "Burda", category = Category.ROBE, sizes = "34–46"))
        app.library.save(Pattern(name = "Lou", category = Category.JUPE))
        app.library.save(Pattern(name = "scan"))
        val main = Robolectric.setupActivity(MainActivity::class.java)
        waitFor("liste") { main.rows().size == 6 }
        assertEquals(listOf("[À trier · 1]", "scan", "[Robes · 1]", "Robe Éléa", "[Jupes · 1]", "Lou"), main.rows())
        val search = main.findViewById<EditText>(R.id.search)
        search.setText("burda elea 46")
        assertEquals(listOf("[Robes · 1]", "Robe Éléa"), main.rows())
        search.setText("zzz")
        assertTrue(main.shown(R.id.no_result))
        main.findViewById<View>(R.id.clear_all).performClick()
        assertEquals(6, main.rows().size)
        assertEquals("", search.text.toString())
    }

    @Test fun rangerDepuisLaListe() {
        val id = app.library.save(Pattern(name = "scan"))
        val main = Robolectric.setupActivity(MainActivity::class.java)
        waitFor("liste") { main.rows() == listOf("[À trier · 1]", "scan") }
        val list = main.findViewById<ListView>(R.id.list)
        list.adapter.getView(1, null, list).findViewById<View>(R.id.sort).performClick()
        val dialog = ShadowAlertDialog.getLatestAlertDialog()
        shadowOf(dialog).clickOnItem(Category.JUPE.ordinal)
        waitFor("rangé") { app.library.pattern(id)!!.category == Category.JUPE && main.rows() == listOf("[Jupes · 1]", "scan") }
    }

    @Test fun modifierUnPatron() {
        val id = app.library.save(Pattern(name = "scan"))
        val edit = Robolectric.buildActivity(EditActivity::class.java, EditActivity.intent(app, id)).setup().get()
        edit.findViewById<EditText>(R.id.name).setText(" ")
        edit.findViewById<View>(R.id.save).performClick()
        assertFalse(edit.isFinishing)
        edit.findViewById<EditText>(R.id.name).setText("Robe Lou")
        edit.findViewById<android.widget.Spinner>(R.id.category).setSelection(Category.ROBE.ordinal)
        edit.findViewById<View>(R.id.save).performClick()
        assertTrue(edit.isFinishing)
        assertEquals("Robe Lou" to Category.ROBE, app.library.pattern(id)!!.let { it.name to it.category })

        val detail = Robolectric.buildActivity(DetailActivity::class.java, DetailActivity.intent(app, id)).setup().get()
        waitFor("fiche") { detail.text(R.id.name) == "Robe Lou" }
        app.library.deletePattern(id)
        val gone = Robolectric.buildActivity(DetailActivity::class.java, DetailActivity.intent(app, id)).setup().get()
        waitFor("fermeture") { gone.isFinishing }
    }

    @Test fun creerUnPatronPapier() {
        app.library.save(Pattern(name = "Lou", tags = listOf("Été")))
        val edit = Robolectric.buildActivity(EditActivity::class.java, EditActivity.intent(app, 0)).setup().get()
        assertEquals("Nouveau patron papier", edit.text(R.id.title))
        edit.findViewById<EditText>(R.id.name).setText("Robe Burda Anna")
        edit.chip(R.id.tags, "#Été").performClick()
        edit.chip(R.id.tags, "Nouvelle étiquette").performClick()
        ShadowAlertDialog.getLatestAlertDialog().run {
            findViewById<EditText>(R.id.tag).setText("ete, maille,  ,Maille, ")
            getButton(android.app.AlertDialog.BUTTON_POSITIVE).performClick()
        }
        shadowOf(android.os.Looper.getMainLooper()).idle()
        assertTrue(edit.chip(R.id.tags, "#maille").isSelected)
        edit.findViewById<EditText>(R.id.location).setText("Boîte 2")
        edit.findViewById<View>(R.id.save).performClick()
        val p = app.library.patterns().first { it.name == "Robe Burda Anna" }
        assertEquals("Burda" to Category.ROBE, p.brand to p.category)
        assertEquals(listOf(true, "Boîte 2", listOf("Été", "maille"), 0), listOf(p.paper, p.location, p.tags, p.fileCount))
        assertEquals(DetailActivity::class.java.name, shadowOf(edit).nextStartedActivity.component!!.className)

        val detail = Robolectric.buildActivity(DetailActivity::class.java, DetailActivity.intent(app, p.id)).setup().get()
        val status = { i: Int -> detail.findViewById<LinearLayout>(R.id.status).getChildAt(i) }
        waitFor("fiche") { status(0) != null }
        status(2).performClick()
        waitFor("cousu") { app.library.pattern(p.id)!!.status == Status.DONE && status(2).isSelected }
        status(2).performClick()
        waitFor("remis à zéro") { app.library.pattern(p.id)!!.status == Status.NONE && !status(2).isSelected }
    }

    @Test fun quitterSansPerdreSaSaisie() {
        val id = app.library.save(Pattern(name = "Lou"))
        val open = { Robolectric.buildActivity(EditActivity::class.java, EditActivity.intent(app, id)).setup().get() }
        open().run { findViewById<View>(R.id.back).performClick(); assertTrue(isFinishing) }
        val edit = open()
        edit.findViewById<EditText>(R.id.notes).setText("3 m")
        edit.findViewById<View>(R.id.back).performClick()
        assertFalse(edit.isFinishing)
        ShadowAlertDialog.getLatestAlertDialog().getButton(android.app.AlertDialog.BUTTON_POSITIVE).performClick()
        shadowOf(android.os.Looper.getMainLooper()).idle()
        assertTrue(edit.isFinishing)
        assertEquals("", app.library.pattern(id)!!.notes)
    }

    @Test fun filtresCumules() {
        app.library.save(Pattern(name = "Anna", status = Status.TODO, paper = true, tags = listOf("maille")))
        app.library.save(Pattern(name = "Lou", status = Status.DONE, tags = listOf("maille")))
        app.library.save(Pattern(name = "Zoe", status = Status.TODO))
        val main = Robolectric.setupActivity(MainActivity::class.java)
        val names = { main.rows().filter { !it.startsWith("[") } }
        waitFor("liste") { names().size == 3 }
        // Un seul rayon et personne de précisé : ces filtres n'auraient rien à trier.
        assertEquals(listOf("Avancement", "Étiquettes", "Support"), main.chips(R.id.filters).map { it.text.toString() })
        main.choose("Avancement", "À coudre  (2)"); assertEquals(listOf("Anna", "Zoe"), names())
        main.choose("Étiquettes", "#maille  (1)"); assertEquals(listOf("Anna"), names())
        main.choose("À coudre", "Cousu  (1)"); assertEquals(listOf("Lou"), names())
        main.chip(R.id.filters, "Effacer").performClick(); assertEquals(3, names().size)
        main.choose("Support", "Papier  (1)"); assertEquals(listOf("Anna"), names())
    }

    @Test fun lienPartageVersUnPatron() {
        app.library.save(Pattern(name = "Anna"))
        val zoe = app.library.save(Pattern(name = "Zoe", category = Category.JUPE))
        val detail = Robolectric.buildActivity(DetailActivity::class.java, DetailActivity.intent(app, zoe)).setup().get()
        waitFor("fiche") { detail.text(R.id.name) == "Zoe" }
        assertTrue(detail.shown(R.id.links_hint))
        detail.findViewById<View>(R.id.instagram).performClick()
        assertEquals("https://www.instagram.com/explore/tags/zoe/", shadowOf(detail).nextStartedActivity.dataString)

        val share = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "https://www.instagram.com/p/C1/?igsh=x")
        val link = Robolectric.buildActivity(LinkActivity::class.java, share).setup().get()
        val list = link.findViewById<ListView>(R.id.list)
        // Le patron qu'on vient de chercher passe devant.
        waitFor("choix") { list.adapter.count == 2 && (list.adapter.getItem(0) as Pattern).name == "Zoe" }
        list.performItemClick(null, 0, 0)
        waitFor("lien rangé") { link.isFinishing && app.library.pattern(zoe)!!.links == listOf("https://www.instagram.com/p/C1/") }

        val again = Robolectric.buildActivity(DetailActivity::class.java, DetailActivity.intent(app, zoe)).setup().get()
        waitFor("lien affiché") { again.findViewById<LinearLayout>(R.id.links).childCount == 1 }
        assertFalse(again.shown(R.id.links_hint))
    }

    @Test fun partageSansLien() {
        val share = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "coucou")
        assertTrue(Robolectric.buildActivity(LinkActivity::class.java, share).setup().get().isFinishing)
    }

    @Test fun importSansFichier() {
        val screen = Robolectric.setupActivity(ImportActivity::class.java)
        assertEquals("Aucun PDF à ranger.", screen.text(R.id.summary))
    }
}
