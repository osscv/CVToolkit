package cv.toolkit.imaging

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.compose.material3.SnackbarHostState
import androidx.core.content.IntentCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
class ShareTest {
    @Test
    fun `sharing hands over readable copies, also when names repeat`() {
        val app = RuntimeEnvironment.getApplication() as Application
        val activity = Robolectric.buildActivity(android.app.Activity::class.java).setup().get()
        val exporter = ImageExporter(activity, CoroutineScope(Dispatchers.Main), SnackbarHostState())
        val first = byteArrayOf(1, 2, 3)
        val second = byteArrayOf(4, 5)

        exporter.share(listOf(ExportItem("photo.png", "image/png", first), ExportItem("photo.png", "image/png", second)))
        var chooser: Intent? = null
        val end = System.currentTimeMillis() + 5_000
        while (chooser == null && System.currentTimeMillis() < end) {
            Thread.sleep(20)
            ShadowLooper.idleMainLooper()
            chooser = shadowOf(app).nextStartedActivity
        }

        val send = IntentCompat.getParcelableExtra(chooser!!, Intent.EXTRA_INTENT, Intent::class.java)!!
        val uris = IntentCompat.getParcelableArrayListExtra(send, Intent.EXTRA_STREAM, Uri::class.java)!!
        assertEquals(Intent.ACTION_SEND_MULTIPLE, send.action)
        assertEquals(listOf("photo.png", "photo.png"), uris.map { it.lastPathSegment })
        assertArrayEquals(first, app.contentResolver.openInputStream(uris[0])!!.use { it.readBytes() })
        assertArrayEquals(second, app.contentResolver.openInputStream(uris[1])!!.use { it.readBytes() })
    }
}
