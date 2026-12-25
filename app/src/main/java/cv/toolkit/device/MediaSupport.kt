package cv.toolkit.device

import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaDrm
import android.os.Build
import java.util.Locale
import java.util.UUID

/** A copy protection system that streaming apps can use on this phone. */
data class DrmSystem(
    val name: String,
    val vendor: String?,
    val version: String?,
    val securityLevel: String?,
    val properties: List<Pair<String, String?>>,
)

data class Decoder(
    val name: String,
    val type: String,
    val isHardware: Boolean,
    /** Only plays into a protected surface, for films with copy protection. */
    val isSecure: Boolean,
    val maxSize: String?,
    val profiles: Set<Int>,
) {
    val isVideo: Boolean get() = type.startsWith("video/")
    val isAudio: Boolean get() = type.startsWith("audio/")
}

data class FormatSupport(val name: String, val type: String, val isSupported: Boolean)

data class MediaSupport(val drmSystems: List<DrmSystem>, val decoders: List<Decoder>, val audioFormats: List<FormatSupport>) {
    val widevineLevel: String? get() = drmSystems.firstOrNull { it.name == WIDEVINE }?.securityLevel
}

private const val WIDEVINE = "Widevine"
private val widevineId = UUID(-0x121074568629b532L, -0x5c37d8232ae2de13L)
private val playReadyId = UUID(-0x65fb0f8667bfbd7aL, -0x546d19a41f77a06bL)
private val clearKeyId = UUID(-0x1d8e62a7567a4c37L, 0x781AB030AF78D30EL)

fun readMediaSupport(): MediaSupport {
    val decoders = readDecoders()
    return MediaSupport(
        listOfNotNull(readDrm(WIDEVINE, widevineId), readDrm("PlayReady", playReadyId), readDrm("ClearKey", clearKeyId)),
        decoders,
        audioFormatSupport(decoders),
    )
}

private fun readDrm(name: String, id: UUID): DrmSystem? = readOrNull {
    if (!MediaDrm.isCryptoSchemeSupported(id)) return@readOrNull null
    val drm = MediaDrm(id)
    try {
        fun property(key: String): String? = readOrNull { drm.getPropertyString(key) }?.takeIf { it.isNotBlank() }
        DrmSystem(
            name = name,
            vendor = property(MediaDrm.PROPERTY_VENDOR),
            version = property(MediaDrm.PROPERTY_VERSION),
            securityLevel = property("securityLevel") ?: "Software".takeIf { id == clearKeyId },
            properties = if (id != widevineId) {
                emptyList()
            } else {
                listOf(
                    "System ID" to property("systemId"),
                    "Algorithms" to property(MediaDrm.PROPERTY_ALGORITHMS),
                    "HDCP now" to property("hdcpLevel"),
                    "Highest HDCP" to property("maxHdcpLevel"),
                    "Most sessions" to property("maxNumberOfSessions"),
                    "Open sessions" to property("numberOfOpenSessions"),
                )
            },
        )
    } finally {
        @Suppress("DEPRECATION")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) drm.close() else drm.release()
    }
}

private fun readDecoders(): List<Decoder> {
    val codecs = readOrNull { MediaCodecList(MediaCodecList.ALL_CODECS).codecInfos }.orEmpty()
    return codecs
        .filter { !it.isEncoder && !(Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && it.isAlias) }
        .flatMap { info -> info.supportedTypes.map { type -> decoder(info, type) } }
        .sortedWith(compareBy({ !it.isHardware }, { it.type }, { it.name }))
}

private fun decoder(info: MediaCodecInfo, type: String): Decoder {
    val capabilities = readOrNull { info.getCapabilitiesForType(type) }
    return Decoder(
        name = info.name,
        type = type.lowercase(Locale.ROOT),
        isHardware = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) info.isHardwareAccelerated else !isSoftwareCodec(info.name),
        isSecure = info.name.endsWith(".secure"),
        maxSize = readOrNull {
            capabilities?.videoCapabilities?.let { video ->
                val width = video.supportedWidths.upper
                "$width × ${video.getSupportedHeightsFor(width).upper}"
            }
        },
        profiles = readOrNull { capabilities?.profileLevels?.map { it.profile }?.toSet() }.orEmpty(),
    )
}

/** Google's own decoders run on the processor; so does everything outside the two vendor name spaces. */
internal fun isSoftwareCodec(name: String): Boolean {
    val lower = name.lowercase(Locale.ROOT)
    return lower.startsWith("omx.google.") || lower.startsWith("omx.ffmpeg.") || lower.startsWith("c2.android.") || lower.startsWith("c2.google.") ||
        (!lower.startsWith("omx.") && !lower.startsWith("c2."))
}

/** "H.264" for "video/avc". */
fun videoFormatName(type: String): String = when (type) {
    "video/avc" -> "H.264"
    "video/hevc" -> "H.265 (HEVC)"
    "video/vvc" -> "H.266 (VVC)"
    "video/av01" -> "AV1"
    "video/x-vnd.on2.vp8" -> "VP8"
    "video/x-vnd.on2.vp9" -> "VP9"
    "video/dolby-vision" -> "Dolby Vision"
    "video/mp4v-es" -> "MPEG-4"
    "video/mpeg2" -> "MPEG-2"
    "video/3gpp" -> "H.263"
    else -> type.substringAfter('/')
}

private class AudioFormat(val name: String, val type: String, val profile: Int? = null)

private val audioFormats = listOf(
    AudioFormat("AAC", "audio/mp4a-latm"),
    AudioFormat("HE-AAC v1", "audio/mp4a-latm", MediaCodecInfo.CodecProfileLevel.AACObjectHE),
    AudioFormat("HE-AAC v2", "audio/mp4a-latm", MediaCodecInfo.CodecProfileLevel.AACObjectHE_PS),
    AudioFormat("xHE-AAC", "audio/mp4a-latm", MediaCodecInfo.CodecProfileLevel.AACObjectXHE),
    AudioFormat("MP3", "audio/mpeg"),
    AudioFormat("Opus", "audio/opus"),
    AudioFormat("Vorbis", "audio/vorbis"),
    AudioFormat("FLAC", "audio/flac"),
    AudioFormat("ALAC", "audio/alac"),
    AudioFormat("AC3 (Dolby Digital)", "audio/ac3"),
    AudioFormat("E-AC3 (Dolby Digital Plus)", "audio/eac3"),
    AudioFormat("Dolby AC-4", "audio/ac4"),
    AudioFormat("Dolby Atmos (E-AC3 JOC)", "audio/eac3-joc"),
    AudioFormat("Dolby TrueHD", "audio/true-hd"),
    AudioFormat("DTS", "audio/vnd.dts"),
    AudioFormat("DTS-HD", "audio/vnd.dts.hd"),
    AudioFormat("DTS:X", "audio/vnd.dts.uhd"),
    AudioFormat("Audio Vivid", "audio/av3a"),
    AudioFormat("MPEG-H 3D Audio", "audio/mhm1"),
    AudioFormat("AMR-NB", "audio/3gpp"),
    AudioFormat("AMR-WB", "audio/amr-wb"),
    AudioFormat("PCM", "audio/raw"),
    AudioFormat("GSM", "audio/gsm"),
    AudioFormat("MIDI", "audio/midi"),
)

internal fun audioFormatSupport(decoders: List<Decoder>): List<FormatSupport> = audioFormats.map { format ->
    FormatSupport(format.name, format.type, decoders.any { it.type == format.type && (format.profile == null || format.profile in it.profiles) })
}

/** What Android's own player shows. It is part of the system, so it is the same on every phone. */
val subtitleFormats = listOf(
    FormatSupport("WebVTT", "text/vtt", true),
    FormatSupport("SRT", "application/x-subrip", true),
    FormatSupport("TTML", "application/ttml+xml", true),
    FormatSupport("CEA-608", "text/cea-608", true),
    FormatSupport("CEA-708", "text/cea-708", true),
    FormatSupport("TX3G", "application/x-quicktime-tx3g", true),
    FormatSupport("SSA/ASS", "text/x-ssa", false),
    FormatSupport("DVB", "application/dvbsubs", false),
    FormatSupport("PGS", "application/pgs", false),
)
