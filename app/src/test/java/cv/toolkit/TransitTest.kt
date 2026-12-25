package cv.toolkit

import cv.toolkit.transit.RequestBudget
import cv.toolkit.transit.RouteCatalog
import cv.toolkit.transit.Timetable
import cv.toolkit.transit.TransitNetwork
import cv.toolkit.transit.clockTime
import cv.toolkit.transit.nextNetwork
import cv.toolkit.transit.parseCsv
import cv.toolkit.transit.parseVehicles
import cv.toolkit.transit.stationName
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.InputStream

/** Runs against answers recorded from data.gov.my on 24 December 2026. */
class TransitTest {
    private fun sample(name: String): InputStream = checkNotNull(javaClass.getResourceAsStream("/transit/$name"))
    private fun vehicles(network: TransitNetwork, file: String) = parseVehicles(network, sample(file).use { it.readBytes() })
    private val timetable = Timetable.read(sample("ktmb.zip"))
    private val catalog = RouteCatalog.parse(File("src/main/assets/transit_routes.json").reader())

    @Test
    fun everyTrainHasLineAndDestination() {
        val trains = vehicles(TransitNetwork.KTMB, "ktmb.pb")
        assertEquals(10, trains.size)
        trains.forEach { train ->
            val trip = timetable.trip(train.tripId)
            assertNotNull("trip ${train.tripId}", trip)
            val progress = timetable.progress(trip!!, train.latitude, train.longitude, train.time)
            println("${train.label} ${trip.line.code} ${trip.origin.name} > ${trip.destination.name} next=${progress.nextStop?.let { trip.stops[it].station.name }} at=${progress.atStop?.let { trip.stops[it].station.name }} delay=${progress.delayMinutes} speed=${train.speedKmh}")
        }
    }

    @Test
    fun speedIsAlreadyInKmh() {
        val fastest = vehicles(TransitNetwork.KTMB, "ktmb.pb").mapNotNull { it.speedKmh }.max()
        assertTrue("$fastest km/h", fastest in 60..160)
        assertTrue("0 for every bus means not measured", vehicles(TransitNetwork.KUCHING, "kuching.pb").all { it.speedKmh == null })
    }

    @Test
    fun busesFindTheirRoute() {
        fun share(network: TransitNetwork, file: String) = vehicles(network, file).let { all -> all.count { catalog.find(it) != null } * 100 / all.size }
        assertEquals(100, share(TransitNetwork.JOHOR, "johor.pb"))
        assertEquals("by the first part of the trip id", 100, share(TransitNetwork.KUCHING, "kuching.pb"))
        assertEquals("with Inbound or Outbound after the code", 100, share(TransitNetwork.MRT_FEEDER, "mrt-feeder.pb"))
    }

    @Test
    fun estimatesDelayAlongTheTrack() {
        val trip = checkNotNull(timetable.trip("9130"))
        val first = trip.stops[0]
        val second = trip.stops[1]
        // Standing at the first station two minutes after it should have left.
        val midnight = 1_766_505_600L // 24 December 2025, 00:00 in Malaysia
        val late = timetable.progress(trip, first.station.latitude, first.station.longitude, midnight + first.departure + 120)
        assertEquals(0, late.atStop)
        assertEquals(1, late.nextStop)
        assertEquals(2, late.delayMinutes)
        val arrived = timetable.progress(trip, second.station.latitude, second.station.longitude, midnight + second.arrival)
        assertEquals(1, arrived.atStop)
        assertEquals(0, arrived.delayMinutes)
        // Far out at sea there is nothing to compare with.
        assertNull(timetable.progress(trip, 4.0, 99.0, midnight).delayMinutes)
    }

    @Test
    fun expressTrainsFollowTheStationsTheyPass() {
        val trip = checkNotNull(timetable.trip("9130"))
        val line = timetable.line(trip)
        assertTrue("${line.size} stations for ${trip.stops.size} stops", line.size > trip.stops.size)
        assertEquals(trip.origin.id, line.first().id)
        assertEquals(trip.destination.id, line.last().id)
    }

    @Test
    fun staysWithinTheRequestLimit() {
        val budget = RequestBudget(limit = 4, windowMs = 60_000)
        repeat(4) { budget.record(it * 1_000L) }
        assertEquals(0, budget.left(4_000))
        assertEquals(56_000, budget.waitMs(4_000))
        assertEquals(1, budget.left(60_000))
        budget.block(60_000)
        assertEquals(60_000, budget.waitMs(60_000))
    }

    @Test
    fun asksForWhatIsOnScreenFirst() {
        val inView = setOf(TransitNetwork.KTMB, TransitNetwork.JOHOR)
        val none = TransitNetwork.entries.associateWith { null as Long? }
        assertTrue(nextNetwork(none, inView, 4) in inView)
        val fresh = none + inView.associateWith { 1_000L }
        assertTrue("then the rest of the country", nextNetwork(fresh, inView, 4) !in inView)
        assertNull("but the last request stays free", nextNetwork(fresh, inView, 1))
        assertEquals(TransitNetwork.JOHOR, nextNetwork(fresh + (TransitNetwork.JOHOR to 31_000L), inView, 1))
        assertNull(nextNetwork(none, inView, 0))
    }

    @Test
    fun readsTables() {
        assertEquals(listOf(mapOf("a" to "x, y", "b" to "say \"hi\"")), parseCsv("\uFEFFa,b\r\n\"x, y\",\"say \"\"hi\"\"\"\r\n"))
        assertEquals("01:56", clockTime(25 * 3600 + 56 * 60))
        assertEquals("KL Sentral", stationName("KL SENTRAL"))
        assertEquals("Pulau Sebang/Tampin", stationName("PULAU SEBANG/TAMPIN"))
    }
}
