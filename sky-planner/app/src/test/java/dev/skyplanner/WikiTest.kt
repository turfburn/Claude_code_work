package dev.skyplanner

import dev.skyplanner.astro.Planet
import dev.skyplanner.data.Catalog
import dev.skyplanner.data.Wiki
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Parser checks against real API responses captured 2026-12-14. */
class WikiTest {
    private fun article(res: String): Wiki.Article {
        val (t, e) = Wiki.extractFrom(javaClass.getResource("/$res")!!.readText())!!
        return Wiki.parse(t, e)
    }

    @Test fun andromedaSections() {
        val a = article("wiki_andromeda.json")
        assertEquals("Andromeda Galaxy", a.title)
        assertTrue(a.lead.first().startsWith("The Andromeda Galaxy is a barred spiral"))
        val titles = a.sections.map { it.title }
        assertEquals(Wiki.Group.HISTORY, a.sections.first { it.title == "Observation history" }.group)
        assertEquals(Wiki.Group.OBSERVING, a.sections.first { it.title == "Amateur observation" }.group)
        assertFalse(titles.any { it in setOf("References", "See also", "Notes", "External links", "Gallery") })
        // sub-headings kept inside their parent section
        assertTrue(a.sections.first { it.title == "Observation history" }.paras.any { it.subheading && it.text.contains("Island universes") })
        assertFalse(a.sections.flatMap { it.paras }.any { it.text.contains("displaystyle") })
        assertEquals("https://en.wikipedia.org/wiki/Andromeda_Galaxy", a.url)
    }

    @Test fun pleiadesStory() {
        val a = article("wiki_pleiades.json")
        val story = a.group(Wiki.Group.STORY).map { it.title }
        assertTrue(story.toString(), "Nomenclature and mythology" in story && "Origin of name" in story)
        assertEquals(Wiki.Group.HISTORY, Wiki.groupOf("Observational history"))
    }

    @Test fun shortArticleLeadOnly() {
        val a = article("wiki_ngc188.json")
        assertTrue(a.sections.isEmpty())
        assertTrue(a.lead.joinToString(" ").contains("John Herschel in 1831"))
    }

    @Test fun everyTargetHasATitle() {
        val map = Json.parseToJsonElement(File("src/main/assets/wiki.json").readText()).jsonObject
        val ids = Catalog.parse(File("src/main/assets/catalog.json").readText()).map { it.id } + Planet.entries.map { it.name } + "MOON"
        assertEquals(emptyList<String>(), ids.filter { it !in map })
    }
}
