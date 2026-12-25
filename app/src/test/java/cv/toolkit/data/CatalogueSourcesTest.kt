package cv.toolkit.data

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CatalogueSourcesTest {
    private fun json(text: String) = JsonParser.parseString(text) as JsonObject

    private val entries = List(130) { i ->
        CatalogueEntry("set_$i", if (i % 10 == 0) "Births $i" else "Prices $i", agency = "DOSM", topic = if (i < 100) "Health" else "Economy")
    }

    @Test
    fun pagesFollowEachOtherWithoutGapsOrRepeats() {
        val seen = ArrayList<String>()
        var offset: Int? = 0
        while (offset != null) {
            val page = pageOf(entries, "", null, offset, size = 60)
            assertEquals(130, page.total)
            seen += page.entries.map { it.id }
            offset = page.next
        }
        assertEquals(entries.map { it.id }, seen)
        assertTrue(pageOf(entries, "", null, 200).entries.isEmpty())
    }

    @Test
    fun topicCountsFollowTheSearchButNotTheChosenTopic() {
        val page = pageOf(entries, "births", "Economy", 0)
        assertEquals(3, page.total)
        assertEquals(mapOf("Health" to 10, "Economy" to 3), page.topics!!.associate { it.name to it.count })
    }

    @Test
    fun searchNeedsEveryWordAndPrefersTitles() {
        val list = listOf(
            CatalogueEntry("a", "Rainfall by month", agency = "Weather service"),
            CatalogueEntry("b", "Weather stations"),
            CatalogueEntry("resale_prices", "Flats"),
        )
        assertEquals(listOf("b", "a"), searchCatalogue(list, "weather").map { it.id })
        assertEquals(listOf("a"), searchCatalogue(list, " month  RAIN ").map { it.id })
        assertEquals(listOf("resale_prices"), searchCatalogue(list, "resale_prices").map { it.id })
        assertTrue(searchCatalogue(list, "weather prices").isEmpty())
    }

    @Test
    fun bundledListsAreComplete() {
        val assets = File("src/main/assets")
        val malaysia = readMalaysiaList(File(assets, "my_datasets.tsv").readText())
        val singapore = readSingaporeList(File(assets, "sg_datasets.tsv").readText())
        assertEquals(368, malaysia.size)
        assertEquals(5627, singapore.size)
        for (list in listOf(malaysia, singapore)) {
            assertEquals(list.size, list.map { it.id }.toSet().size)
            assertTrue(list.none { it.title.isBlank() || it.topic.isNullOrBlank() })
        }
    }

    @Test
    fun ckanPageKnowsWhatFollows() {
        val result = json(
            """{"count":3,"results":[
                {"id":"1","title":"Bus stops","title_translated":{"en":"Bus stops (all)"},"organization":{"title":"NTA"},
                 "metadata_modified":"2026-03-12T08:00:00.1","resources":[{"format":"PDF"},{"format":"csv"},{"format":"CSV"}]},
                {"id":"2","name":"no-title"}],
              "search_facets":{"theme":{"items":[{"name":"transport","display_name":"Transport","count":2},{"name":"health","count":5}]}}}""",
        )
        val page = readCkanPage(result, "theme", offset = 0, filtered = false)
        assertEquals(CatalogueEntry("1", "Bus stops (all)", "NTA", "12 Mar 2026", "CSV, PDF"), page.entries[0])
        assertEquals("no-title", page.entries[1].title)
        assertEquals(2, page.next)
        assertEquals(listOf(Topic("health", "health", 5), Topic("transport", "Transport", 2)), page.topics)
        assertNull("the last page", readCkanPage(result, "theme", offset = 1, filtered = false).next)
        assertNull("the server counts only the chosen topic", readCkanPage(result, "theme", offset = 0, filtered = true).topics)
        assertNull("an empty page ends the list", readCkanPage(json("""{"count":9,"results":[]}"""), "theme", 6, false).next)
    }

    @Test
    fun searchSyntaxIsTakenOut() {
        assertEquals("housing cork city", searchWords("housing: (cork) \"city\""))
        assertEquals("Éire 2024", searchWords("Éire/2024"))
    }
}
