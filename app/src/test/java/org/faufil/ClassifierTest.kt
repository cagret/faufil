package org.faufil

import org.faufil.classify.*
import org.faufil.classify.Audience.*
import org.faufil.classify.Category.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class ClassifierTest {
    private fun g(name: String, vararg ctx: String) = Classifier.classify(name, ctx.toList())

    private fun check(file: String, category: Category, brand: String?, name: String, sizes: String? = null, format: Format = Format.UNKNOWN) {
        val r = g(file)
        assertEquals(file, listOf(category, brand, name, sizes, format), listOf(r.category, r.brand, r.name, r.sizes, r.format))
    }

    @Test fun nomsMondialTissus() {
        check("VESTE-MATELASSEE_A4_PATRON.pdf", VESTE, null, "Veste Matelassee", null, Format.A4)
        check("patron_A4_ma_blouse_Giulia.pdf", g("blouse.pdf").category, null, "Blouse Giulia", null, Format.A4)
        check("Ma_Robe_Penelope_patrona4_2.pdf", ROBE, null, "Robe Penelope", null, Format.A4)
    }

    @Test fun nomsCourants() {
        check("Deer&Doe - Robe Magnolia - 34-46 - A4.pdf", ROBE, "Deer & Doe", "Robe Magnolia", "34–46", Format.A4)
        check("deer-and-doe_magnolia_dress_A0.pdf", ROBE, "Deer & Doe", "Magnolia Dress", null, Format.A0)
        check("DeerAndDoeMagnoliaDressA4.pdf", ROBE, "Deer & Doe", "Magnolia Dress", null, Format.A4)
        check("Helen's Closet Blackwood Cardigan Copy Shop.pdf", PULL, "Helen's Closet", "Blackwood Cardigan", null, Format.A0)
        check("helens_closet_blackwood_cardigan_projector.pdf", PULL, "Helen's Closet", "Blackwood Cardigan", null, Format.PROJECTOR)
        check("BURDA 6234 jupe.pdf", JUPE, "Burda", "6234 Jupe")
        check("McCalls_M7969_dress_US Letter.pdf", ROBE, "McCall's", "M7969 Dress", null, Format.LETTER)
        check("patron-sac-a-dos-pdf-a4 (1).pdf", SAC, null, "Sac a Dos", null, Format.A4)
        check("Pantalon_taille_38.pdf", PANTALON, null, "Pantalon", "38")
        check("Ogden Cami XXS-3XL.pdf", TOP, null, "Ogden Cami", "XXS–3XL")
        check("Atelier Lin - Robe Capucine - 34-46 - A4.pdf", ROBE, "Atelier Lin", "Robe Capucine", "34–46", Format.A4)
        check("Capucine - robe - A4.pdf", ROBE, null, "Capucine Robe", null, Format.A4)
        check("scan_0412.pdf", A_TRIER, null, "Scan 0412")
        check("facture_4521.pdf", A_TRIER, null, "Facture 4521")
    }

    @Test fun leMotPrincipalDependDeLaLangue() {
        assertEquals(ROBE, g("robe chemise Lou.pdf").category)
        assertEquals(ROBE, g("Lou shirt dress.pdf").category)
        assertEquals(ROBE, g("t-shirt dress.pdf").category)
        assertEquals(VESTE, g("veste en jean Stan.pdf").category)
        assertEquals(VESTE, g("Audrey jean jacket.pdf").category)
        assertEquals(NUIT, g("robe de chambre.pdf").category)
        assertEquals(NUIT, g("Chemise de nuit Eglantine.pdf").category)
        assertEquals(BAIN, g("short de bain homme.pdf").category)
        assertEquals(TOP, g("short sleeve top.pdf").category)
        assertEquals(PANTALON, g("pantalon taille haute.pdf").category)
        assertEquals(JUPE, g("jupes été.pdf").category)
    }

    @Test fun accentsDecomposesDeMacOS() = assertEquals(TOP, g("De\u0301bardeur Lea.pdf").category)

    @Test fun publicEtAges() {
        assertEquals(ENFANT to "2–12 ans", g("Robe Lili 2-12 ans.pdf").run { audience to sizes })
        assertEquals(BEBE to "3–36 mois", g("Bloomer 3-36 mois.pdf").run { audience to sizes })
        assertEquals(ENFANT to "6 mois–4 ans", g("Ikatee sweat 6 mois - 4 ans.pdf").run { audience to sizes })
        assertEquals(HOMME, g("chemise homme Paul.pdf").audience)
        assertEquals(null, g("T-shirt homme femme.pdf").audience)
    }

    @Test fun datesEtNumerosNeSontPasDesTailles() {
        assertEquals(null, g("robe 2024-01-12.pdf").sizes)
        assertEquals(null, g("jupe partie 1-2.pdf").sizes)
        assertEquals("34–46", g("robe_Anna_34_46.pdf").sizes)
    }

    @Test fun lesFichiersDunMemePatronPartagentLeurCle() {
        val keys = listOf(
            "Deer&Doe Robe Magnolia A4.pdf", "Magnolia dress - instructions.pdf", "Livret d'instructions Magnolia.pdf",
            "MAGNOLIA_A0_v2.pdf", "magnolia-projecteur-34-46.pdf",
        ).map { g(it).key }
        assertEquals(setOf("magnolia"), keys.toSet())
        assertEquals(Kind.INSTRUCTIONS, g("Livret d'instructions Magnolia.pdf").kind)
        assertNotEquals(g("robe Anna.pdf").key, g("robe Lea.pdf").key)
    }

    @Test fun leDossierCombleLesManques() {
        val r = g("A4.pdf", "Deer and Doe - Robe Magnolia 34-46.zip")
        assertEquals(listOf("Robe Magnolia", "magnolia", "Deer & Doe", ROBE, "34–46", Format.A4), listOf(r.name, r.key, r.brand, r.category, r.sizes, r.format))
        val j = g("Anna.pdf", "Jupes", "Mes patrons")
        assertEquals("Anna" to JUPE, j.name to j.category)
    }

    @Test fun nomTropGeneriqueNeRegroupePas() {
        assertEquals("", g("robe.pdf").key)
        assertEquals("", g("A4.pdf").key)
        assertEquals("A4", g("A4.pdf").name)
    }

    @Test fun marquesDeLaBibliotheque() {
        val r = Classifier.classify("atelier_zoe_lou_jupe.pdf", userBrands = listOf("Atelier Zoé"))
        assertEquals("Atelier Zoé" to "Lou Jupe", r.brand to r.name)
    }
}
