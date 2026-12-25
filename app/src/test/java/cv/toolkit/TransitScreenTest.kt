package cv.toolkit

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import cv.toolkit.screens.TransitPage
import cv.toolkit.transit.NetworkState
import cv.toolkit.transit.RouteCatalog
import cv.toolkit.transit.Timetable
import cv.toolkit.transit.TransitNetwork
import cv.toolkit.transit.TransitTracker
import cv.toolkit.transit.parseVehicles
import cv.toolkit.ui.theme.CVToolkitTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The live map's lists and panels, with answers recorded from data.gov.my. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w400dp-h880dp-xhdpi")
class TransitScreenTest {
    @get:Rule
    val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private fun show(dark: Boolean = false) {
        val tracker = TransitTracker(rule.activity.applicationContext)
        tracker.timetable = Timetable.read(checkNotNull(javaClass.getResourceAsStream("/transit/ktmb.zip")))
        tracker.catalog = RouteCatalog.load(rule.activity)
        val feeds = mapOf(
            TransitNetwork.KTMB to "ktmb", TransitNetwork.JOHOR to "johor",
            TransitNetwork.KUCHING to "kuching", TransitNetwork.MRT_FEEDER to "mrt-feeder",
        ).mapValues { (network, file) -> parseVehicles(network, checkNotNull(javaClass.getResourceAsStream("/transit/$file.pb")).readBytes()) }
        val now = (feeds.getValue(TransitNetwork.KTMB).maxOf { it.time } + 12) * 1000
        feeds.forEach { (network, vehicles) -> tracker.networks[network] = NetworkState(vehicles, now - 9_000, now - 10_000) }
        rule.setContent {
            CVToolkitTheme(darkTheme = dark) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { TransitPage(tracker, {}, { now }) }
            }
        }
    }

    /** Sheets open in two steps: they are measured first and slide in after that. */
    private fun settle() = repeat(4) {
        rule.mainClock.advanceTimeBy(400)
        rule.waitForIdle()
    }

    @OptIn(ExperimentalRoborazziApi::class)
    private fun save(name: String) {
        System.getProperty("cvtoolkit.screenshots")?.let { captureScreenRoboImage("$it/$name.png") }
    }

    private fun openTrain(dark: Boolean = false) {
        rule.mainClock.autoAdvance = false
        show(dark)
        rule.mainClock.advanceTimeBy(500)
        rule.onNodeWithText("List").performClick()
        settle()
        rule.onNodeWithText("Route, destination or number plate").performTextInput("ETS203")
        rule.mainClock.advanceTimeBy(500)
        rule.onNodeWithText("To Ipoh").assertIsDisplayed()
    }

    @Test
    fun findsATrainAndShowsItsTrip() {
        openTrain()
        save("light/transit_search")
        rule.onNodeWithText("To Ipoh").performClick()
        settle()
        rule.onNodeWithText("About 41 min late").assertIsDisplayed()
        save("light/transit_train")
        rule.onNodeWithText("All stops").performClick()
        settle()
        rule.onNodeWithText("KL Sentral to Ipoh").assertIsDisplayed()
        save("light/transit_stops")
    }

    @Test
    fun listsVehiclesAndAreas() {
        rule.mainClock.autoAdvance = false
        show(dark = true)
        rule.mainClock.advanceTimeBy(500)
        rule.onNodeWithText("List").performClick()
        settle()
        save("dark/transit_vehicles")
        rule.onNodeWithText("Areas").performClick()
        settle()
        rule.onNodeWithText("myBAS Johor Bahru").assertIsDisplayed()
        save("dark/transit_areas")
    }
}
