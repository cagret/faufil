package org.faufil.classify

/** Rayons de la bibliothèque. Le nom des constantes est stocké en base : ne pas le changer. */
enum class Category {
    ROBE, JUPE, PANTALON, SHORT, COMBINAISON, TOP, CHEMISE, PULL, VESTE, NUIT, BAIN,
    SAC, ACCESSOIRE, MAISON, JOUET, DEGUISEMENT, A_TRIER;

    companion object {
        fun of(s: String?) = entries.find { it.name == s } ?: A_TRIER
    }
}

enum class Audience {
    FEMME, HOMME, ENFANT, BEBE;

    companion object {
        fun of(s: String?) = entries.find { it.name == s }
    }
}

enum class Format(val label: String?) {
    PROJECTOR(null), A0("A0"), A3("A3"), A4("A4"), LETTER("US Letter"), UNKNOWN(null);

    companion object {
        fun of(s: String?) = entries.find { it.name == s } ?: UNKNOWN
    }
}

enum class Kind {
    PATTERN, INSTRUCTIONS;

    companion object {
        fun of(s: String?) = entries.find { it.name == s } ?: PATTERN
    }
}

/** Ce qu'on a pu déduire d'un nom de fichier. */
data class Guess(
    val name: String,
    /** Nom normalisé servant à regrouper les fichiers d'un même patron ; vide si le nom est trop générique. */
    val key: String,
    val brand: String?,
    val category: Category,
    val audience: Audience?,
    val sizes: String?,
    val format: Format,
    val kind: Kind,
)
