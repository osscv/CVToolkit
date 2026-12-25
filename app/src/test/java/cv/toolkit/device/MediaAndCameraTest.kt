package cv.toolkit.device

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class MediaAndCameraTest {
    private fun aac(vararg profiles: Int) = Decoder("c2.android.aac.decoder", "audio/mp4a-latm", false, false, null, profiles.toSet())

    private fun supported(name: String, vararg decoders: Decoder) = audioFormatSupport(decoders.toList()).first { it.name == name }.isSupported

    @Test
    fun aacVariantsDependOnTheProfile() {
        assertTrue(supported("AAC", aac(2)))
        assertFalse(supported("xHE-AAC", aac(2, 5)))
        assertTrue(supported("HE-AAC v1", aac(2, 5)))
        assertTrue(supported("xHE-AAC", aac(2, 42)))
        assertFalse(supported("Opus", aac(2)))
    }

    @Test
    fun softwareCodecsAreRecognisedInBothNameSpaces() {
        assertTrue(isSoftwareCodec("OMX.google.h264.decoder"))
        assertTrue(isSoftwareCodec("c2.android.avc.decoder"))
        assertFalse(isSoftwareCodec("OMX.qcom.video.decoder.avc"))
        assertFalse(isSoftwareCodec("c2.exynos.h264.decoder"))
    }

    @Test
    fun focalLengthIsComparedToFilm() {
        assertEquals(50, equivalentFocalLength(50f, 36f, 24f))
        assertEquals(24, equivalentFocalLength(6.9f, 9.8f, 7.3f))
        assertNull(equivalentFocalLength(6.9f, 0f, 0f))
    }

    @Test
    fun exposureReadsLikeOnACamera() = withLocale(Locale.US) {
        assertEquals("1/8,000 s", exposureText(125_000))
        assertEquals("1/60 s", exposureText(16_666_667))
        assertEquals("30 s", exposureText(30_000_000_000))
    }
}
