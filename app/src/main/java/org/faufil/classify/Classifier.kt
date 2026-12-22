package org.faufil.classify

import java.text.Normalizer

/** Déduit marque, catégorie, public, tailles et format d'un nom de fichier. Kotlin pur, sans Android. */
object Classifier {

    private class Token(val text: String, val segment: Int) {
        val norm = normalize(text)
        var isCategory = false
    }

    private class Hit(val start: Int, val end: Int, val category: Category?, val french: Boolean)

    private const val I = "(?i)"
    private const val SEP = """\s*(?:-|–|—|à|a|au|to|bis)\s*"""
    private const val AGE = "mois|months|month|mths|mo|m|ans|an|years|year|yrs|yr|y"
    private const val LETTER = "[2-6]?xxs|xs|s|m|l|x{1,4}l|[2-6]xl"
    private const val PREFIX = """(?:tailles?|sizes?|t|eu|fr|us|uk)[\s.:]*"""

    private val copyNumber = Regex("""\(\d+\)""")
    private val date = Regex("""\b(?:19|20)\d{2}[-_. ]?(?:0[1-9]|1[0-2])[-_. ]?(?:0[1-9]|[12]\d|3[01])\b""")
    private val longNumber = Regex("""\b\d{7,}\b""")
    private val version = Regex("""$I\bv\s?\d+(?:\.\d+)*\b""")
    private val pages = Regex("""$I\b\d+\s?pages?\b""")

    private val ageRange = Regex("""$I\b(\d{1,2})\s*($AGE)?$SEP(\d{1,2})\s*($AGE)\b""")
    private val ageSingle = Regex("""$I\b(\d{1,2})\s*(mois|months?|ans|years?)\b""")
    private val letterRange = Regex("""$I\b(?:$PREFIX)?($LETTER)$SEP($LETTER)\b""")
    private val numberRange = Regex("""$I\b($PREFIX)?(\d{1,2})$SEP(\d{1,2})\b""")
    private val spacedRange = Regex("""\b([3-6]\d) ([3-6]\d)\b""")
    private val sizeSingle = Regex("""$I\b(?:tailles?\s*|sizes?\s*|t)(\d{2}|$LETTER)\b""")

    private val formats = listOf(
        Format.PROJECTOR to Regex("""$I\b(?:projector|projecteur|projo|projection|beamer)\b"""),
        Format.A0 to Regex("""$I\b(?:2?a0|copy[ -]?shop|large[ -]format|grand[ -]format)\b"""),
        Format.A3 to Regex("""$I\ba3\b"""),
        Format.A4 to Regex("""$I\ba4\b"""),
        Format.LETTER to Regex("""$I\b(?:us[ -]?)?letter\b"""),
    )

    private val brandIndex = Vocabulary.brands.flatMap { b -> b.flatMap(::brandForms).map { it to b[0] } }.toMap()
    private val categoryIndex = buildMap<String, Pair<Category?, Boolean>> {
        Vocabulary.english.forEach { (c, words) -> words.forEach { put(compact(it), c to false) } }
        Vocabulary.french.forEach { (c, words) -> words.forEach { put(compact(it), c to true) } }
        Vocabulary.neutral.forEach { put(compact(it), null to false) }
    }
    private val audienceIndex = Vocabulary.audience.flatMap { (a, w) -> w.map { compact(it) to a } }.toMap()
    private val instructionIndex = Vocabulary.instructions.associate { compact(it) to true }
    private val noiseIndex = Vocabulary.noise.associate { compact(it) to true }

    /**
     * @param contexts noms des dossiers ou du ZIP contenant le fichier, du plus proche au plus lointain ;
     * ils comblent ce que le nom du fichier ne dit pas (« A4.pdf » dans « Robe Magnolia.zip »).
     * @param userBrands marques déjà présentes dans la bibliothèque, reconnues en plus des marques connues.
     */
    fun classify(
        fileName: String,
        contexts: List<String> = emptyList(),
        userBrands: Collection<String> = emptyList(),
    ): Guess {
        val brands = brandIndex + userBrands.flatMap { b -> brandForms(b).map { it to b } }
        val own = parse(fileName, brands).let { g ->
            // « scan_0412 » : un numéro sans marque n'identifie aucun patron, autant garder le nom d'origine.
            if (g.brand == null && g.key.isNotEmpty() && g.key.none(Char::isLetter)) {
                g.copy(name = pretty(stem(fileName).replace('_', ' ').trim()), key = "")
            } else g
        }
        val around = contexts.map { parse(it, brands) }
        val all = listOf(own) + around
        val named = if (own.key.isNotEmpty()) own else around.find { it.key.isNotEmpty() }
        return own.copy(
            name = (named ?: all.find { it.name.isNotEmpty() })?.name ?: stem(fileName).trim(),
            key = named?.key.orEmpty(),
            brand = all.firstNotNullOfOrNull { it.brand },
            category = all.map { it.category }.find { it != Category.A_TRIER } ?: Category.A_TRIER,
            audience = all.firstNotNullOfOrNull { it.audience },
            sizes = all.firstNotNullOfOrNull { it.sizes },
        )
    }

    val knownBrands: List<String> = Vocabulary.brands.map { it[0] }

    /** Clé de regroupement d'un nom saisi à la main. */
    fun keyOf(name: String) = parse(name, emptyMap()).key

    /** Minuscules sans accents, pour comparer et chercher. */
    fun normalize(s: String): String =
        Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "").replace("œ", "oe").replace("æ", "ae").replace("ß", "ss")

    /** Vrai si une clé termine l'autre : « capucine » et « atelier lin capucine », dont la marque n'a pas été reconnue. */
    fun looselySame(a: String, b: String): Boolean {
        val (short, long) = if (a.length < b.length) a to b else b to a
        return short.length >= 4 && short.any(Char::isLetter) && long.endsWith(" $short")
    }

    fun sameBrand(a: String, b: String) = brandForms(a).any { it in brandForms(b) }

    private fun compact(s: String) = normalize(s).filter(Char::isLetterOrDigit)

    private fun brandForms(b: String): List<String> {
        val joined = normalize(b).replace(Regex("[&+]"), " and ")
        return listOf(compact(joined), compact(joined.replace(Regex("\\b(and|et)\\b"), " "))).distinct().filter { it.length > 1 }
    }

    private fun stem(fileName: String) = fileName.replace(Regex("(?i)(\\.(pdf|zip))+$"), "")

    private fun parse(raw: String, brands: Map<String, String>): Guess {
        var s = Normalizer.normalize(stem(raw), Normalizer.Form.NFC)
            .replace("%20", " ").replace(copyNumber, " ")
            .replace(Regex("(?<=\\p{Ll})(?=\\p{Lu})"), " ")
            .replace('_', ' ').replace(Regex("[\\[\\](){},;]"), " ")
            // « patrona4 2 » : format collé au mot, puis numéro de copie ajouté par le site.
            .replace(Regex("(?i)\\b(patron|pattern)(?=a[034]\\b)"), "$1 ")
            .replace(Regex("(?i)(?<=\\ba[034])\\s+\\d\\s*$"), "")
        listOf(date, longNumber, version, pages).forEach { s = s.replace(it, " ") }

        var sizes: String? = null
        var audience: Audience? = null
        fun take(regex: Regex, read: (MatchResult) -> String?) {
            if (sizes != null) return
            for (m in regex.findAll(s)) {
                sizes = read(m) ?: continue
                s = s.replaceRange(m.range, " ")
                return
            }
        }
        fun age(unit: String) = if (unit.lowercase().startsWith("m")) Audience.BEBE else Audience.ENFANT
        fun unit(u: String) = if (age(u) == Audience.BEBE) "mois" else "ans"
        take(ageRange) { m ->
            val (a, u1, b, u2) = m.destructured
            audience = age(u2)
            if (u1.isNotEmpty() && unit(u1) != unit(u2)) "$a ${unit(u1)}–$b ${unit(u2)}" else "$a–$b ${unit(u2)}"
        }
        take(ageSingle) { m -> audience = age(m.groupValues[2]); "${m.groupValues[1]} ${unit(m.groupValues[2])}" }
        take(numberRange) { m ->
            val a = m.groupValues[2].toInt()
            val b = m.groupValues[3].toInt()
            val plausible = m.groupValues[1].isNotEmpty() || a >= 30 || (a % 2 == 0 && b % 2 == 0 && b - a >= 4)
            if (a < b && plausible) "$a–$b" else null
        }
        take(letterRange) { m -> "${m.groupValues[1].uppercase()}–${m.groupValues[2].uppercase()}" }
        take(spacedRange) { m ->
            val (a, b) = m.destructured
            if (a.toInt() < b.toInt() && a.toInt() % 2 == 0 && b.toInt() % 2 == 0) "$a–$b" else null
        }
        take(sizeSingle) { m -> m.groupValues[1].uppercase() }

        val found = formats.filter { (_, regex) -> regex.containsMatchIn(s) }
        found.forEach { (_, regex) -> s = s.replace(regex, " ") }
        val format = found.firstOrNull()?.first ?: Format.UNKNOWN

        val tokens = s.replace(Regex("(?<=\\p{L})['’](?=[sS]\\b)"), "")
            .split(Regex("\\s[-–—]\\s")).flatMapIndexed { i, segment ->
                segment.split(Regex("[^\\p{L}\\p{M}\\p{N}]+")).filter(String::isNotEmpty).map { Token(it, i) }
            }.toMutableList()

        val knownBrand = cut(tokens, brands).firstOrNull()
        val kind = if (cut(tokens, instructionIndex).isNotEmpty()) Kind.INSTRUCTIONS else Kind.PATTERN
        val category = findCategory(tokens)
        val audiences = cut(tokens, audienceIndex) { !it.isCategory }.distinct()
        if (audience == null) audience = audiences.singleOrNull()
        cut(tokens, noiseIndex) { !it.isCategory }
        val brand = knownBrand ?: cutLeadingBrand(tokens)
        while (tokens.isNotEmpty() && tokens.first().norm in Vocabulary.connectors) tokens.removeAt(0)
        // « Ma robe Pénélope » : le possessif ne fait pas partie du nom.
        if (tokens.size > 1 && tokens[0].norm in setOf("ma", "mon", "mes") && tokens[1].isCategory) tokens.removeAt(0)
        while (tokens.isNotEmpty() && tokens.last().norm in Vocabulary.connectors) tokens.removeAt(tokens.lastIndex)

        val key = tokens.filter { !it.isCategory && it.norm !in Vocabulary.connectors }.joinToString(" ") { it.norm }
        return Guess(tokens.joinToString(" ") { pretty(it.text) }, key, brand, category, audience, sizes, format, kind)
    }

    /** « Atelier Lin - Robe Capucine » : une marque inconnue se devine à sa place, avant le vêtement et son nom. */
    private fun cutLeadingBrand(tokens: MutableList<Token>): String? {
        val lead = tokens.takeWhile { it.segment == tokens.first().segment }
        val next = tokens.drop(lead.size).let { rest -> rest.takeWhile { it.segment == rest.first().segment } }
        val isBrand = lead.none { it.isCategory } && lead.any { t -> t.norm.any(Char::isLetter) } &&
            next.firstOrNull()?.isCategory == true && next.any { !it.isCategory }
        if (!isBrand) return null
        repeat(lead.size) { tokens.removeAt(0) }
        return lead.joinToString(" ") { pretty(it.text) }
    }

    private fun findCategory(tokens: List<Token>): Category {
        val hits = windows(tokens, categoryIndex) { true }
            .map { (range, value) -> Hit(range.first, range.last, value.first, value.second) }
            .filter { it.category != null }
        hits.forEach { h -> (h.start..h.end).forEach { tokens[it].isCategory = true } }
        val best = hits.filter { it.french }.minByOrNull { it.start } ?: hits.maxByOrNull { it.start }
        return best?.category ?: Category.A_TRIER
    }

    /** Retire des jetons toutes les expressions de l'index et renvoie leurs valeurs, dans l'ordre. */
    private fun <V> cut(tokens: MutableList<Token>, index: Map<String, V>, allowed: (Token) -> Boolean = { true }): List<V> {
        val hits = windows(tokens, index, allowed)
        hits.asReversed().forEach { (range, _) -> repeat(range.count()) { tokens.removeAt(range.first) } }
        return hits.map { it.second }
    }

    /** Expressions reconnues sans chevauchement, la plus longue d'abord à chaque position. */
    private fun <V> windows(tokens: List<Token>, index: Map<String, V>, allowed: (Token) -> Boolean): List<Pair<IntRange, V>> {
        val out = mutableListOf<Pair<IntRange, V>>()
        var i = 0
        while (i < tokens.size) {
            val hit = (minOf(6, tokens.size - i) downTo 1).firstNotNullOfOrNull { n ->
                val slice = tokens.subList(i, i + n)
                val word = slice.joinToString("") { it.norm }
                val value = index[word] ?: index[word.dropLastWhile { it == 's' || it == 'x' }]
                if (value != null && slice.all(allowed)) (i until i + n) to value else null
            }
            if (hit == null) i++ else { out += hit; i = hit.first.last + 1 }
        }
        return out
    }

    private fun pretty(s: String) = when {
        s.length > 3 && s.all { !it.isLetter() || it.isUpperCase() } -> s.lowercase().replaceFirstChar(Char::uppercase)
        s.lowercase() in Vocabulary.connectors -> s.lowercase()
        else -> s.replaceFirstChar(Char::uppercase)
    }
}
