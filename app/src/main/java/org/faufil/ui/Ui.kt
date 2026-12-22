package org.faufil.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.drawable.LayerDrawable
import android.net.Uri
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.inputmethod.InputMethodManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import org.faufil.App
import org.faufil.R
import org.faufil.classify.Audience
import org.faufil.classify.Category
import org.faufil.classify.Format
import org.faufil.data.Covers
import org.faufil.data.Pattern
import org.faufil.data.Status

val Category.label: Int
    get() = when (this) {
        Category.ROBE -> R.string.cat_robe
        Category.JUPE -> R.string.cat_jupe
        Category.PANTALON -> R.string.cat_pantalon
        Category.SHORT -> R.string.cat_short
        Category.COMBINAISON -> R.string.cat_combinaison
        Category.TOP -> R.string.cat_top
        Category.CHEMISE -> R.string.cat_chemise
        Category.PULL -> R.string.cat_pull
        Category.VESTE -> R.string.cat_veste
        Category.NUIT -> R.string.cat_nuit
        Category.BAIN -> R.string.cat_bain
        Category.SAC -> R.string.cat_sac
        Category.ACCESSOIRE -> R.string.cat_accessoire
        Category.MAISON -> R.string.cat_maison
        Category.JOUET -> R.string.cat_jouet
        Category.DEGUISEMENT -> R.string.cat_deguisement
        Category.A_TRIER -> R.string.cat_a_trier
    }

val Audience.label: Int
    get() = when (this) {
        Audience.FEMME -> R.string.aud_femme
        Audience.HOMME -> R.string.aud_homme
        Audience.ENFANT -> R.string.aud_enfant
        Audience.BEBE -> R.string.aud_bebe
    }

val Status.label: Int
    get() = when (this) {
        Status.NONE -> R.string.unspecified
        Status.TODO -> R.string.status_todo
        Status.DOING -> R.string.status_doing
        Status.DONE -> R.string.status_done
    }

fun Context.label(f: Format): String? = if (f == Format.PROJECTOR) getString(R.string.projector) else f.label

fun dots(vararg parts: String?) = parts.filter { !it.isNullOrBlank() }.joinToString(" · ")

fun Context.where(p: Pattern) = dots(getString(p.category.label), p.brand, p.audience?.let { getString(it.label) })

/** Écarte le contenu des barres système et du clavier : l'affichage bord à bord est imposé depuis Android 15. */
fun Activity.fitSystemBars() {
    findViewById<View>(R.id.root).setOnApplyWindowInsetsListener { v, insets ->
        if (Build.VERSION.SDK_INT >= 30) {
            val i = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime())
            v.setPadding(i.left, i.top, i.right, i.bottom)
        } else {
            @Suppress("DEPRECATION")
            v.setPadding(insets.systemWindowInsetLeft, insets.systemWindowInsetTop, insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
        }
        insets
    }
}

/** Une pastille à choisir, au même aspect partout. */
fun Context.chip(text: String, selected: Boolean, onClick: () -> Unit) = TextView(this).apply {
    val dp = resources.displayMetrics.density
    this.text = text
    textSize = 15f
    setTextColor(getColorStateList(R.color.chip_text))
    setBackgroundResource(R.drawable.chip)
    gravity = Gravity.CENTER
    minHeight = (48 * dp).toInt()
    setPadding((18 * dp).toInt(), 0, (18 * dp).toInt(), 0)
    isSelected = selected
    setOnClickListener { onClick() }
    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        .apply { marginEnd = (8 * dp).toInt() }
}

fun TextView.icon(res: Int, end: Boolean = false) = apply {
    val icon = context.getDrawable(res)!!.mutate().apply { setTintList(context.getColorStateList(R.color.chip_text)) }
    setCompoundDrawablesRelativeWithIntrinsicBounds(if (end) null else icon, null, if (end) icon else null, null)
    compoundDrawablePadding = (6 * resources.displayMetrics.density).toInt()
}

fun View.line(id: Int, text: String?) = findViewById<TextView>(id).run {
    this.text = text
    visibility = if (text.isNullOrEmpty()) View.GONE else View.VISIBLE
}

fun Activity.hideKeyboard(v: View) {
    (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(v.windowToken, 0)
    v.clearFocus()
}

/** Range un patron en deux appuis, sans passer par le formulaire. */
fun Activity.chooseShelf(p: Pattern, done: () -> Unit) {
    val shelves = Category.entries.filter { it != Category.A_TRIER }
    val library = App.library(this)
    AlertDialog.Builder(this).setTitle(getString(R.string.choose_shelf, p.name))
        .setItems(shelves.map { getString(it.label) }.toTypedArray()) { _, i ->
            App.async({ library.pattern(p.id)?.let { library.save(it.copy(category = shelves[i])) } }) { done() }
        }
        .setNegativeButton(R.string.cancel, null).show()
}

/** L'app concernée si elle est installée, sinon le navigateur : Faufil lui-même n'a pas accès à Internet. */
fun Activity.browse(url: String) = try {
    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE))
} catch (_: ActivityNotFoundException) {
    Toast.makeText(this, R.string.no_browser, Toast.LENGTH_LONG).show()
}

/** Où trouver des patrons. [direct] : le PDF s'obtient sans compte, e-mail ni panier ; sinon la description dit ce qui est demandé. */
enum class Site(val title: String, val about: Int, val direct: Boolean, val url: String) {
    MONDIAL_TISSUS("Mondial Tissus", R.string.site_mondial, true, "https://www.mondialtissus.fr/patrons/patron-de-couture-gratuit.html"),
    AUTUMN("It's Always Autumn", R.string.site_autumn, true, "https://www.itsalwaysautumn.com/category/sewing/patterns"),
    DK("The Sewing Book (DK)", R.string.site_dk, true, "https://dk.com/blogs/resources/the-sewing-book-patterns"),
    FREESEWING("FreeSewing", R.string.site_freesewing, false, "https://freesewing.eu/designs/"),
    MOOD("Mood Sewciety", R.string.site_mood, false, "https://blog.moodfabrics.com/category/free-sewing-patterns/"),
    PEPPERMINT("Peppermint Magazine", R.string.site_peppermint, false, "https://peppermintmag.com/sewing-school/?pattern-category=free"),
}

/** Intercepte le geste retour tant que [enabled] est vrai, sur toutes les versions d'Android. */
class BackGuard(private val activity: Activity, private val action: () -> Unit) {
    private val callback: Any? = if (Build.VERSION.SDK_INT >= 33) OnBackInvokedCallback { action() } else null

    var enabled = false
        set(value) {
            if (value == field) return
            field = value
            if (Build.VERSION.SDK_INT < 33) return
            val dispatcher = activity.onBackInvokedDispatcher
            if (value) dispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, callback as OnBackInvokedCallback)
            else dispatcher.unregisterOnBackInvokedCallback(callback as OnBackInvokedCallback)
        }

    /** Pour `onBackPressed`, seul appelé avant Android 13. */
    fun intercept() = enabled.also { if (it) action() }
}

/**
 * Affiche la vignette dès qu'elle est prête : une photo remplit le cadre, une page de PDF s'y pose comme une feuille
 * sur la couleur du rayon. Sans image, on dessine le vêtement.
 */
fun ImageView.showCover(key: String?, category: Category, big: Boolean = false) {
    tag = key
    val dp = resources.displayMetrics.density
    setBackgroundColor(category.thread and 0xFFFFFF or 0x38000000)
    val page = key != null && !Covers.isImage(key)
    val margin = if (page) ((if (big) 20 else 12) * dp).toInt() else 0
    setPadding(margin, margin, margin, margin)
    fun show(bitmap: Bitmap?) {
        if (bitmap != null) {
            scaleType = if (page) ImageView.ScaleType.FIT_CENTER else ImageView.ScaleType.CENTER_CROP
            imageTintList = null
            setImageBitmap(bitmap)
        } else {
            scaleType = ImageView.ScaleType.CENTER
            imageTintList = ColorStateList.valueOf(category.thread)
            val size = ((if (big) 120 else 52) * dp).toInt()
            setImageDrawable(LayerDrawable(arrayOf(context.getDrawable(category.drawing)!!.mutate())).apply { setLayerSize(0, size, size) })
        }
    }
    val covers = App.covers(context)
    val ready = if (big) null else key?.let(covers::cached)
    if (key == null || ready != null) return show(ready)
    setImageDrawable(null)
    App.async({ if (big) covers.loadBig(key) else covers.load(key) }) { if (tag == key) show(it) }
}

/** Le fil de chaque rayon. */
val THREADS = intArrayOf(0xFFE0465C.toInt(), 0xFF3F7FE0.toInt(), 0xFF2A9A68.toInt(), 0xFFDB7F22.toInt(), 0xFF9763D3.toInt(), 0xFF1A9BAB.toInt())

val Category.thread: Int get() = if (this == Category.A_TRIER) 0xFF8A95A1.toInt() else THREADS[ordinal % THREADS.size]

private val Category.drawing: Int
    get() = when (this) {
        Category.ROBE -> R.drawable.ic_dress
        Category.JUPE -> R.drawable.ic_skirt
        Category.PANTALON, Category.SHORT, Category.COMBINAISON -> R.drawable.ic_trousers
        Category.TOP, Category.CHEMISE, Category.PULL, Category.VESTE, Category.NUIT -> R.drawable.ic_top
        Category.SAC -> R.drawable.ic_bag
        else -> R.drawable.ic_spool
    }

/** Remplit une carte de patron, la même partout où l'on en montre. */
fun Context.bindCard(v: View, p: Pattern) {
    v.findViewById<View>(R.id.card).clipToOutline = true
    v.findViewById<TextView>(R.id.name).text = p.name
    v.line(R.id.line1, p.brand)
    v.line(R.id.line2, dots(p.sizes, p.audience?.let { getString(it.label) }))
    v.line(R.id.formats, (p.formats.mapNotNull(::label) + listOfNotNull(if (p.paper) getString(R.string.paper) else null)).joinToString(" · "))
    v.findViewById<TextView>(R.id.badge).showStatus(p.status)
    v.findViewById<StitchView>(R.id.stitch).category = p.category
    v.findViewById<ImageView>(R.id.cover).showCover(p.cover, p.category)
}

fun TextView.showStatus(s: Status) {
    visibility = if (s == Status.NONE) View.GONE else View.VISIBLE
    if (s == Status.NONE) return
    val (back, front) = s.colors
    setText(s.label)
    setTextColor(context.getColor(front))
    backgroundTintList = context.getColorStateList(back)
}

private val Status.colors: Pair<Int, Int>
    get() = when (this) {
        Status.DOING -> R.color.doing to R.color.on_doing
        Status.DONE -> R.color.done to R.color.on_done
        else -> R.color.todo to R.color.on_todo
    }
