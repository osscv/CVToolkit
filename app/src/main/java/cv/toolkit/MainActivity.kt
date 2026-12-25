package cv.toolkit

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.lifecycleScope
import androidx.navigation.compose.rememberNavController
import cv.toolkit.ads.AdMobManager
import cv.toolkit.data.LocaleHelper
import cv.toolkit.data.ThemeHelper
import cv.toolkit.data.UpdateChecker
import cv.toolkit.data.UpdateInfo
import cv.toolkit.ui.AppRoot
import cv.toolkit.ui.UpdateDialog
import cv.toolkit.ui.theme.CVToolkitTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleHelper.wrapContext(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeHelper.load(this)
        enableEdgeToEdge()
        lifecycleScope.launch(Dispatchers.Default) { AdMobManager.initialize(applicationContext) }

        setContent {
            val darkTheme = when (ThemeHelper.theme) {
                ThemeHelper.THEME_DARK -> true
                ThemeHelper.THEME_LIGHT -> false
                else -> isSystemInDarkTheme()
            }

            CVToolkitTheme(darkTheme = darkTheme, dynamicColor = ThemeHelper.dynamicColor) {
                var updateInfo by remember { mutableStateOf<UpdateInfo?>(null) }
                LaunchedEffect(Unit) {
                    updateInfo = UpdateChecker.checkForUpdate(BuildConfig.VERSION_CODE)
                }

                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    AppRoot(rememberNavController())
                }

                updateInfo?.let { info ->
                    UpdateDialog(
                        updateInfo = info,
                        onDismiss = { updateInfo = null },
                        onUpdate = { UpdateChecker.openDownloadUrl(this, info.downloadUrl) },
                    )
                }
            }
        }
    }
}
