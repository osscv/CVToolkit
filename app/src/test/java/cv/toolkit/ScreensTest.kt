package cv.toolkit

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasProgressBarRangeInfo
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.navigation.compose.rememberNavController
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import cv.toolkit.ads.LocalAdsEnabled
import cv.toolkit.data.LegalDocument
import cv.toolkit.navigation.Screen
import cv.toolkit.navigation.ToolRegistry
import cv.toolkit.screens.MainScreen
import cv.toolkit.screens.MainTab
import cv.toolkit.ui.AppRoot
import cv.toolkit.ui.theme.CVToolkitTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * Opens every screen in the app and fails if one crashes.
 *
 * With `-Dcvtoolkit.screenshots=<dir>` it also saves a picture of each, in light and dark.
 * Narrow it down with `-Dcvtoolkit.routes=ping_test,gdp`.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w400dp-h880dp-xhdpi")
class ScreensTest(private val name: String) {
    @get:Rule
    val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    @Test
    fun opens() {
        val folder = System.getProperty("cvtoolkit.screenshots")
        show(dark = false)
        if (folder != null) save(File(folder, "light/${name.replace('/', '_')}.png"))
    }

    @Test
    fun opensInDarkTheme() {
        val folder = System.getProperty("cvtoolkit.screenshots") ?: return
        if (System.getProperty("cvtoolkit.dark") == "false") return
        show(dark = true)
        save(File(folder, "dark/${name.replace('/', '_')}.png"))
    }

    private fun show(dark: Boolean) {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            CompositionLocalProvider(LocalAdsEnabled provides false) {
                CVToolkitTheme(darkTheme = dark) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { Subject() }
                }
            }
        }
        rule.mainClock.advanceTimeBy(1_000)
    }

    @Composable
    private fun Subject() {
        val controller = rememberNavController()
        val tab = MainTab.entries.find { "tab_${it.name.lowercase()}" == name }
        if (tab != null) {
            MainScreen(controller, initialTab = tab)
        } else {
            AppRoot(controller)
            androidx.compose.runtime.LaunchedEffect(Unit) { controller.navigate(name) }
        }
    }

    @OptIn(ExperimentalRoborazziApi::class)
    private fun save(file: File) {
        // Give data screens time to get an answer: wait for the spinner to go away.
        val spinner: SemanticsMatcher = hasProgressBarRangeInfo(ProgressBarRangeInfo.Indeterminate)
        val end = System.currentTimeMillis() + (System.getProperty("cvtoolkit.wait")?.toLong() ?: 4_000)
        do {
            Thread.sleep(150)
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            rule.mainClock.advanceTimeBy(300)
        } while (System.currentTimeMillis() < end && rule.onAllNodes(spinner).fetchSemanticsNodes().isNotEmpty())
        rule.mainClock.advanceTimeBy(700)
        rule.onAllNodes(isRoot()).fetchSemanticsNodes()
        file.parentFile?.mkdirs()
        captureScreenRoboImage(file.path)
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun names(): List<String> {
            val all = MainTab.entries.map { "tab_${it.name.lowercase()}" } +
                LegalDocument.entries.map(Screen.Legal::of) + ToolRegistry.all.map { it.route }
            val only = System.getProperty("cvtoolkit.routes")?.split(',') ?: return all
            return all.filter { it in only }
        }
    }
}
