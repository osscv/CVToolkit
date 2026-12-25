package cv.toolkit.data

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class SgLiveTest {
    private fun json(text: String) = JsonParser.parseString(text) as JsonObject

    // ── Bands ──

    @Test
    fun psiBandsChangeAtTheAgencysSteps() {
        val names = listOf(0, 50, 51, 100, 101, 200, 201, 300, 301).map { psiBand(it.toDouble()).name }
        assertEquals(
            listOf("Good", "Good", "Moderate", "Moderate", "Unhealthy", "Unhealthy", "Very unhealthy", "Very unhealthy", "Hazardous"),
            names,
        )
    }

    @Test
    fun hourlyPm25Bands() {
        assertEquals(listOf("Normal", "Elevated", "Elevated", "High", "Very high"), listOf(55, 56, 150, 250, 251).map { pm25Band(it.toDouble()).name })
    }

    @Test
    fun uvBands() {
        val names = listOf(0, 2, 3, 5, 6, 7, 8, 10, 11).map { uvBand(it.toDouble()).name }
        assertEquals(listOf("Low", "Low", "Moderate", "Moderate", "High", "High", "Very high", "Very high", "Extreme"), names)
    }

    @Test
    fun heatStressFollowsTheOfficialLimits() {
        assertEquals(listOf("Low", "Low", "Moderate", "Moderate", "High"), listOf(28.4, 30.9, 31.0, 32.9, 33.0).map { heatBand(it).name })
    }

    @Test
    fun carParksSayHowFullTheyAre() {
        fun band(free: Int) = CarPark("A", LotType.CAR, free, 100, null).band.name
        assertEquals(listOf("Full", "Almost full", "Filling up", "Lots free"), listOf(0, 5, 20, 21).map(::band))
    }

    // ── Places ──

    @Test
    fun regionsAreTheNearestLabelPoint() {
        assertEquals("Tuas is in the west, not the south", SgRegion.WEST, regionOf(1.294, 103.63))
        assertEquals(SgRegion.EAST, regionOf(1.357, 103.988))
        assertEquals(SgRegion.NORTH, regionOf(1.436, 103.786))
        assertEquals(SgRegion.SOUTH, regionOf(1.284, 103.851))
        assertEquals(SgRegion.CENTRAL, regionOf(1.351, 103.848))
    }

    @Test
    fun placesAreDescribedFromTheCentre() {
        assertEquals("Central Singapore", placeFromCentre(SgPlace(1.3575, 103.8205)))
        assertEquals("73 km east of central Singapore", placeFromCentre(SgPlace(1.4430, 104.4677)))
        assertEquals("67 km south of central Singapore", placeFromCentre(SgPlace(0.7574, 103.82)))
        assertNull(nearestArea(SgPlace(1.4, 103.8), emptyMap()))
        assertEquals("Bedok", nearestArea(SgPlace(1.33, 103.93), mapOf("Ang Mo Kio" to SgPlace(1.375, 103.839), "Bedok" to SgPlace(1.321, 103.924))))
    }

    @Test
    fun compassPoints() {
        assertEquals(listOf("N", "NNE", "E", "SW", "N"), listOf(0.0, 22.5, 90.0, 225.0, 359.0).map(::compassPoint))
    }

    @Test
    fun timesDropTheDateOnlyToday() {
        assertEquals("14:45", singaporeTime("2026-12-25T14:45:49+08:00", now = "2026-12-25T15:00:00"))
        assertEquals("24 Dec 2026, 14:45", singaporeTime("2026-12-24T14:45:49+08:00", now = "2026-12-25T00:10:00"))
        assertNull(singaporeTime(null))
        assertNull(singaporeTime("soon"))
    }

    // ── Air ──

    @Test
    fun regionsWithoutAReadingAreLeftOut() {
        val air = readAir(json("""{"data":{"items":[{"timestamp":"t","readings":{"psi_twenty_four_hourly":{"north":35,"south":null,"west":33}}}]}}"""))
        assertEquals(mapOf(SgRegion.NORTH to 35.0, SgRegion.WEST to 33.0), air.of("psi_twenty_four_hourly"))
        assertTrue(air.of("so2_twenty_four_hourly").isEmpty())
        assertTrue(readAir(json("""{"data":{"items":[]}}""")).values.isEmpty())
    }

    @Test
    fun uvHoursRunForwardAndEndNow() {
        val hours = readUv(
            json(
                """{"data":{"records":[{"index":[{"hour":"2026-12-25T14:00:00+08:00","value":6},
                {"hour":"2026-12-25T13:00:00+08:00","value":8},{"hour":"2026-12-25T07:00:00+08:00","value":0}]}]}}""",
            ),
        )
        assertEquals(listOf(0.0, 8.0, 6.0), hours.map { it.value })
        assertEquals("2026-12-25T14:00:00+08:00", hours.last().time)
    }

    // ── Stations ──

    @Test
    fun stationReadingsAreNestedInTheLatestRecord() {
        val rain = readStations(
            json(
                """{"data":{"stations":[{"id":"S1","name":"Bukit Batok"},{"id":"S2","name":"Clementi"}],
                "readings":[{"timestamp":"2026-12-25T14:40:00+08:00","data":[{"stationId":"S1","value":0.4},{"stationId":"S2","value":null},{"stationId":"S9","value":1}]}]}}""",
            ),
        )
        assertEquals(listOf(StationValue("S1", "Bukit Batok", 0.4), StationValue("S9", "S9", 1.0)), rain.stations)
        assertEquals(0.7, rain.average!!, 1e-9)
        assertNull(readStations(json("""{"data":{}}""")).average)
    }

    @Test
    fun heatStationsComeHottestFirst() {
        val heat = readHeat(
            json(
                """{"data":{"records":[{"datetime":"2026-12-25T14:30:00+08:00","item":{"readings":[
                {"station":{"id":"S1","name":"Upper Changi Road","townCenter":"Changi"},"wbgt":"27.4"},
                {"station":{"id":"S2","name":"Woodlands Street 13","townCenter":"Woodlands Stadium"},"wbgt":"31.5"},
                {"station":{"id":"S3","name":"Offline"},"wbgt":"NA"}]}}]}}""",
            ),
        )
        assertEquals(listOf("Woodlands Stadium", "Changi"), heat.stations.map { it.town })
    }

    // ── Lightning and floods ──

    @Test
    fun strikesHaveTextCoordinates() {
        val strikes = readStrikes(
            json(
                """{"data":{"records":[{"datetime":"2026-11-25T23:58:00+08:00","item":{"readings":[
                {"location":{"latitude":"1.4430","longitude":"104.4677"},"type":"G","datetime":"2026-11-25T23:56:38.885+08:00"},
                {"location":{"latitude":"1.30","longitude":"103.80"},"type":"C","datetime":"2026-11-25T23:57:10.000+08:00"},
                {"location":{"latitude":"","longitude":"103.80"},"type":"C"}]}}]}}""",
            ),
        )
        assertEquals(2, strikes.list.size)
        assertEquals(1, strikes.toGround)
        assertEquals("latest first", SgPlace(1.30, 103.80), strikes.list[0].place)
        assertTrue(readStrikes(json("""{"data":{"records":[{"datetime":"x","item":{"readings":[]}}]}}""")).list.isEmpty())
    }

    private fun floodMessage(time: String, type: String, id: String, references: String, area: String) =
        """{"datetime":"$time","item":{"msgType":"$type","identifier":"$id","references":"$references","readings":[
            {"headline":"Risk of flash floods","severity":"Moderate","area":{"areaDesc":"$area","circle":[1.33,103.75,0.5]},"instruction":"Avoid the area"}]}}"""

    @Test
    fun floodAlertsStandUntilTheyAreCancelled() {
        val floods = readFloods(
            json(
                """{"data":{"records":[
                ${floodMessage("2026-12-25T15:00:00+08:00", "Cancel", "c1", "pub@gov.sg, a1, 2026-12-25T14:00:00", "Bukit Timah Road")},
                ${floodMessage("2026-12-25T14:58:00+08:00", "Alert", "a2", "", "Jurong Town Hall Road")},
                ${floodMessage("2026-12-25T14:56:00+08:00", "Alert", "a2", "", "Jurong Town Hall Road")},
                ${floodMessage("2026-12-25T14:00:00+08:00", "Alert", "a1", "", "Bukit Timah Road")}]}}""",
            ),
        )
        assertEquals(listOf("Jurong Town Hall Road"), floods.active.map { it.area })
        assertEquals(SgPlace(1.33, 103.75), floods.active[0].place)
        assertEquals("2026-12-25T15:00:00+08:00", floods.time)
    }

    @Test
    fun emptyObservationsMeanNoFloods() {
        assertTrue(readFloods(json("""{"data":{"records":[{"datetime":"x","item":{"type":"observation","readings":[]}}]}}""")).active.isEmpty())
    }

    // ── Forecasts ──

    @Test
    fun missingTemperaturesStayMissing() {
        val day = readDayForecast(json("""{"data":{"records":[{"general":{"forecast":{"text":"Cloudy"},"temperature":{"high":31}}}]}}"""))!!
        assertNull(day.temperature)
        assertEquals("Cloudy", day.summary)
        assertNull(readDayForecast(json("""{"data":{"records":[]}}""")))
    }

    @Test
    fun townForecastsCarryTheirPositions() {
        val areas = readAreas(
            json(
                """{"data":{"area_metadata":[{"name":"Bedok","label_location":{"latitude":1.321,"longitude":103.924}}],
                "items":[{"valid_period":{"text":"2.30 pm to 4.30 pm"},"forecasts":[{"area":"Bedok","forecast":"Showers"}]}]}}""",
            ),
        )
        assertEquals(listOf("Bedok" to "Showers"), areas.areas)
        assertEquals(SgPlace(1.321, 103.924), areas.places["Bedok"])
        assertEquals("2.30 pm to 4.30 pm", areas.period)
    }

    @Test
    fun forecastsMapToOneIcon() {
        assertEquals(Sky.THUNDER, skyOf("Heavy Thundery Showers with Gusty Winds"))
        assertEquals(Sky.RAIN, skyOf("Light Rain"))
        assertEquals(Sky.CLOUD, skyOf("Partly Cloudy (Night)"))
        assertEquals(Sky.NIGHT, skyOf("Fair (Night)"))
        assertEquals(Sky.SUN, skyOf("Fair & Warm"))
        assertEquals(Sky.HAZE, skyOf("Slightly Hazy"))
    }

    // ── Transport ──

    @Test
    fun taxiPositionsListLongitudeFirst() {
        val taxis = readTaxis(
            json(
                """{"features":[{"geometry":{"coordinates":[[103.63,1.294],[103.988,1.357]]},
                "properties":{"timestamp":"2026-12-25T14:45:00+08:00","taxi_count":2}}]}""",
            ),
        )
        assertEquals(SgPlace(1.294, 103.63), taxis.places[0])
        assertEquals(mapOf(SgRegion.WEST to 1, SgRegion.EAST to 1), taxis.byRegion())
    }

    @Test
    fun carParksThatSayNothingAreLeftOut() {
        fun park(number: String, time: String, vararg lots: String) =
            """{"carpark_number":"$number","update_datetime":"$time","carpark_info":[${lots.joinToString(",")}]}"""
        fun lots(type: String, free: Int, total: Int) = """{"lot_type":"$type","lots_available":"$free","total_lots":"$total"}"""
        val root = json(
            """{"items":[{"timestamp":"2026-12-25T14:45:00+08:00","carpark_data":[
            ${park("ACB", "2026-12-25T14:40:00", lots("C", 30, 100), lots("Y", 5, 10))},
            ${park("EMPTY", "2026-12-25T14:40:00", lots("C", 0, 0))},
            ${park("OVER", "2026-12-25T14:40:00", lots("C", 120, 100))},
            ${park("OLD", "2019-01-01T00:00:00", lots("C", 9, 10))}]}]}""",
        )
        val list = readCarParks(root, oldest = "2026-12-24T14:45:00").list
        assertEquals(listOf("ACB" to LotType.CAR, "ACB" to LotType.MOTORCYCLE, "OVER" to LotType.CAR), list.map { it.number to it.type })
        assertEquals(0.7f, list[0].taken, 0.001f)
        assertEquals("never more free lots than there are", 100, list[2].free)
    }

    @Test
    fun addressesLoseTheirCapitals() {
        assertEquals("Blk 98A Aljunied Crescent", titleCase("BLK 98A ALJUNIED CRESCENT"))
        assertEquals("Blk 270/271 Albert Centre", titleCase("BLK 270/271 ALBERT CENTRE"))
        assertEquals("St. George's Road", titleCase("ST. GEORGE'S ROAD"))
    }

    // ── Intellectual property ──

    @Test
    fun patentsAndDesignsNameTheirPartsDifferently() {
        val patent = readIpApplications(
            json(
                """{"count":1,"items":[{"summary":{"applicationNum":"10202001949R","applicationStatus":"Pending (Not Published)",
                "filingDate":"2020-03-04","titleOfInvention":"Language model"},"applicant":[{"name":"NUS"}],"documents":[]}]}""",
            ),
        ).list.single()
        assertEquals("Language model", patent.title)
        assertEquals("Pending (Not Published)", patent.status)
        assertEquals("4 Mar 2020", patent.filed)
        assertNull(patent.image)

        val design = readIpApplications(
            json(
                """{"count":1,"items":[{"summary":{"applicationNum":"30202007699R","status":"Registered","classSubClass":"01-02"},
                "applicant":[{"name":"Lamb","articles":[{"articleName":"Cut Potato Product"}]}],"statementOfNovelty":"Shape.<br />",
                "documents":[{"docType":{"code":"RDIMG"},"url":"https://x/1.jpg"}]}]}""",
            ),
        ).list.single()
        assertEquals("Cut Potato Product", design.title)
        assertEquals("Shape.", design.novelty)
        assertEquals("https://x/1.jpg", design.image)
        assertEquals(0, readIpApplications(json("""{"count":0,"items":[]}""")).count)
    }

    @Test
    fun designsRegisteredAbroadAreListedToo() {
        val design = readIpApplications(
            json(
                """{"count":1,"items":[{"applicationNum":"D210176","summary":{"applicant":{"name":"Appliqu\u00ef\u00bf\u00bde"},
                "designationofArticle":"1. Detection apparatus","expectedExpiryRenewalDate":"2025-09-01",
                "internationalFilingDate":"2020-09-01","locarnoClassSubClass":"10-05","status":"Approved"},"documents":[]}]}""",
            ),
        ).list.single()
        assertEquals("D210176", design.number)
        assertEquals("Detection apparatus", design.title)
        assertEquals(listOf("Appliqu\uFFFDe"), design.applicants)
        assertEquals("1 Sep 2020", design.filed)
        assertEquals("1 Sep 2025", design.expires)
        assertEquals("10-05", design.classes)
    }

    @Test
    fun numberedArticlesBecomeAShortList() {
        assertEquals("Detection apparatus", articleNames("1. Detection apparatus"))
        assertEquals("Floor lamp, Base of floor lamp", articleNames("1.-12. Floor lamp; 13. Floor lamps; 14.-16. Floor lamp; 17.-20. Base of floor lamp"))
        assertEquals("Lamp 2.0", articleNames("Lamp 2.0"))
    }

    // ── Loading several things at once ──

    @Test
    fun oneFailedPartLeavesTheRest() = runBlocking {
        assertEquals(listOf("a", null), loadParts({ "a" }, { throw IOException("offline") }))
    }

    @Test
    fun allPartsFailingIsAnError() {
        assertThrows(IOException::class.java) {
            runBlocking { loadParts<String>({ throw IOException("offline") }, { throw IOException("offline") }) }
        }
    }
}
