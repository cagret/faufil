package org.faufil.classify

import org.faufil.classify.Category.*

/**
 * Le vocabulaire du classement. C'est ici qu'on ajoute un mot ou une marque.
 * Les accents, majuscules, espaces et pluriels en -s/-x sont ignorés à la comparaison.
 */
internal object Vocabulary {

    /** En français le premier mot porte le sens : « robe chemise » est une robe. */
    val french: Map<Category, List<String>> = mapOf(
        ROBE to listOf("robe", "robe pull", "robe chemise", "chasuble"),
        JUPE to listOf("jupe", "jupe culotte", "jupon"),
        PANTALON to listOf("pantalon", "jean", "pantacourt", "sarouel"),
        SHORT to listOf("bermuda"),
        COMBINAISON to listOf("combinaison", "combi", "salopette", "combishort", "barboteuse"),
        TOP to listOf("haut", "débardeur", "marinière", "tunique", "caraco", "tee shirt"),
        CHEMISE to listOf("chemise", "chemisier"),
        PULL to listOf("pull", "gilet", "sweat à capuche"),
        VESTE to listOf("veste", "manteau", "blouson", "cape", "veste en jean", "imperméable"),
        NUIT to listOf(
            "culotte", "soutien-gorge", "chemise de nuit", "robe de chambre", "peignoir",
            "nuisette", "gigoteuse", "turbulette", "caleçon", "sous-vêtement",
        ),
        BAIN to listOf("maillot de bain", "maillot", "short de bain"),
        SAC to listOf("sac", "sac à dos", "sac à main", "trousse", "pochette", "cabas", "sacoche", "banane"),
        ACCESSOIRE to listOf(
            "chapeau", "bonnet", "bob", "casquette", "écharpe", "foulard", "gants", "moufles",
            "ceinture", "chouchou", "bavoir", "tablier", "chaussons", "chaussettes", "cravate",
            "noeud papillon", "snood", "masque", "béguin", "portefeuille",
        ),
        MAISON to listOf(
            "coussin", "rideau", "nappe", "housse", "plaid", "tapis", "manique",
            "torchon", "couverture", "panier", "tour de lit",
        ),
        JOUET to listOf("doudou", "peluche", "poupée", "vêtements de poupée", "robe de poupée"),
        DEGUISEMENT to listOf("déguisement", "costume de carnaval"),
    )

    /** En anglais c'est le dernier : « shirt dress » est une robe. Les mots communs aux deux langues sont ici. */
    val english: Map<Category, List<String>> = mapOf(
        ROBE to listOf("dress", "dresses", "gown", "pinafore", "kleid"),
        JUPE to listOf("skirt", "skort", "rock"),
        PANTALON to listOf("pants", "trousers", "leggings", "joggers", "jogging", "chino", "hose"),
        SHORT to listOf("short"),
        COMBINAISON to listOf("jumpsuit", "romper", "playsuit", "overalls", "dungarees", "coverall", "boilersuit"),
        TOP to listOf("top", "t-shirt", "tee", "tank", "tank top", "cami", "camisole", "polo", "body", "bodysuit", "tunic", "henley"),
        CHEMISE to listOf("shirt", "blouse", "button up", "button down", "bluse"),
        PULL to listOf("sweater", "sweatshirt", "sweat", "hoodie", "cardigan", "pullover", "jumper"),
        VESTE to listOf("jacket", "coat", "blazer", "parka", "trench", "bomber", "anorak", "kimono", "vest", "waistcoat", "jean jacket", "jacke"),
        NUIT to listOf(
            "pyjama", "pajama", "nightgown", "nightdress", "robe de nuit", "bra", "bralette", "panties", "underwear",
            "briefs", "boxer", "boxer briefs", "lingerie", "sleep sack", "bathrobe",
        ),
        BAIN to listOf("swimsuit", "swimwear", "bikini", "bikini top", "bikini bottom", "swim shorts", "one piece swimsuit"),
        SAC to listOf("bag", "tote", "tote bag", "backpack", "pouch", "purse", "handbag", "clutch"),
        ACCESSOIRE to listOf(
            "hat", "beanie", "cap", "bucket hat", "scarf", "gloves", "mittens", "belt", "apron",
            "slippers", "socks", "bib", "scrunchie", "headband", "bandana", "wallet", "tie", "mask", "legwarmer",
        ),
        MAISON to listOf("cushion", "pillow", "curtain", "quilt", "blanket", "potholder", "table runner", "basket"),
        JOUET to listOf("doll", "doll dress", "doll clothes", "softie", "plushie", "stuffed animal"),
        DEGUISEMENT to listOf("costume", "cosplay"),
    )

    /** Expressions qui contiennent un mot-clé sans désigner le vêtement. */
    val neutral = listOf(
        "short sleeve", "taille haute", "haut de gamme", "tie front", "tie neck", "tie waist",
        "top stitch", "bra cup", "in the hoop", "rock and roll",
    )

    val audience: Map<Audience, List<String>> = mapOf(
        Audience.FEMME to listOf("femme", "women", "woman", "womens", "ladies", "dame", "misses", "damen"),
        Audience.HOMME to listOf("homme", "men", "man", "mens", "herren"),
        Audience.ENFANT to listOf(
            "enfant", "kid", "kids", "child", "children", "childrens", "fille", "petite fille", "garçon",
            "girl", "girls", "boy", "boys", "ado", "teen", "toddler", "kinder",
        ),
        Audience.BEBE to listOf("bébé", "baby", "babies", "newborn", "naissance", "layette", "infant"),
    )

    val instructions = listOf(
        "instruction", "livret", "livret d'instructions", "livret de couture", "notice", "tutoriel", "tuto",
        "tutorial", "explication", "booklet", "sewing guide", "guide", "guide de couture", "manual",
        "mode d'emploi", "pas à pas", "anleitung",
    )

    val noise = listOf(
        "pdf", "patron", "patron de couture", "pattern", "sewing pattern", "sewing", "couture", "schnittmuster",
        "final", "copy", "copie", "print", "printable", "print at home", "imprimer", "à imprimer", "file", "fichier",
        "version", "planche", "sheet", "assembler", "à assembler", "tiled", "layered", "layers", "calques", "avec calques",
        "download", "téléchargement", "document", "scan", "mes", "my", "fr", "en", "eng", "french", "english",
        "français", "anglais", "gratuit", "free", "taille", "size", "sizes", "format", "numérique", "digital", "us", "cm",
    )

    /** Mots de liaison retirés seulement en début ou fin de nom. */
    val connectors = setOf(
        "de", "du", "des", "d", "la", "le", "les", "l", "et", "and", "the", "by", "par", "pour", "for", "en", "a", "avec", "with", "of", "s",
    )

    /** Nom affiché, puis autres graphies. « & », « and » et « et » sont équivalents. */
    val brands: List<List<String>> = listOf(
        listOf("Deer & Doe"), listOf("Closet Core Patterns", "Closet Core", "Closet Case Patterns", "Closet Case"),
        listOf("Tilly and the Buttons", "Tilly & the Buttons", "TATB"), listOf("Atelier Brunette"),
        listOf("Pauline Alice"), listOf("Named Clothing", "Named Patterns"), listOf("Sew Over It"),
        listOf("Grainline Studio", "Grainline"), listOf("Helen's Closet"), listOf("True Bias"),
        listOf("Megan Nielsen"), listOf("Cashmerette"), listOf("Colette Patterns"), listOf("Seamwork"),
        listOf("Burda", "Burda Style"), listOf("Simplicity"), listOf("McCall's"), listOf("Vogue Patterns", "Vogue"),
        listOf("Butterick"), listOf("New Look"), listOf("Kwik Sew"), listOf("Make My Lemonade", "Wear Lemonade"),
        listOf("I AM Patterns", "I AM"), listOf("Ikatee"), listOf("Maison Fauve"), listOf("Cousette"),
        listOf("République du Chiffon"), listOf("Aime comme Marie"), listOf("Vanessa Pouzet"),
        listOf("Ready to Sew"), listOf("La Maison Victor"), listOf("Fibre Mood"), listOf("Papercut Patterns", "Papercut"),
        listOf("Merchant & Mills"), listOf("Jalie"), listOf("Itch to Stitch"), listOf("Love Notions"),
        listOf("Patterns for Pirates", "P4P"), listOf("Ellie & Mac"), listOf("Mood Fabrics", "Mood Sewciety"),
        listOf("Friday Pattern Company", "Friday Pattern Co"), listOf("Opian"), listOf("Slow Sunday Paris"),
        listOf("Anne Kerdilès Couture", "Anne Kerdilès"), listOf("Blousette Rose"), listOf("Les Patronnes"),
        listOf("Orageuse"), listOf("Lise Tailor"), listOf("Clématisse Pattern", "Clématisse"), listOf("Scroop Patterns"),
        listOf("Sewaholic"), listOf("Liesl + Co", "Liesl and Co"), listOf("Oliver + S", "Oliver and S"),
        listOf("Muna & Broad"), listOf("Elbe Textiles"), listOf("Peppermint Magazine", "Peppermint"),
        listOf("Fabrics-Store"), listOf("Thread Theory"), listOf("Wardrobe By Me"), listOf("Style Arc"),
        listOf("Tessuti"), listOf("In the Folds"), listOf("The Assembly Line"), listOf("Charm Patterns"),
        listOf("Coralie Bijasson"), listOf("Sacôtin"), listOf("Ottobre", "Ottobre Design"),
    )
}
