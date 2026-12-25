package cv.toolkit.device

import android.content.Context
import android.graphics.ImageFormat
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraMetadata
import android.os.Build
import android.util.Size
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.roundToLong

data class CameraReading(
    val id: String,
    val facing: String,
    val megapixels: Double?,
    val aperture: String?,
    val zoom: String?,
    val hasFlash: Boolean,
    val hasOpticalStabilization: Boolean,
    val equivalentMm: Int?,
    val groups: List<FactGroup>,
)

/** [isRefused] when the camera service gave no answer, which is not the same as a phone without cameras. */
data class CameraScan(val cameras: List<CameraReading>, val isRefused: Boolean)

fun readCameras(context: Context): CameraScan {
    val manager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return CameraScan(emptyList(), isRefused = false)
    val ids = readOrNull { manager.cameraIdList } ?: return CameraScan(emptyList(), isRefused = true)
    val cameras = ids.mapNotNull { id -> readOrNull { readCamera(id, manager.getCameraCharacteristics(id)) } }
    return CameraScan(cameras, isRefused = cameras.isEmpty() && ids.isNotEmpty())
}

private fun readCamera(id: String, camera: CameraCharacteristics): CameraReading {
    val facing = when (camera[CameraCharacteristics.LENS_FACING]) {
        CameraCharacteristics.LENS_FACING_FRONT -> "Front"
        CameraCharacteristics.LENS_FACING_BACK -> "Back"
        CameraCharacteristics.LENS_FACING_EXTERNAL -> "External"
        else -> "Other"
    }
    val streams = camera[CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP]
    val photo = largest(streams?.getOutputSizes(ImageFormat.JPEG), readOrNull { streams?.getHighResolutionOutputSizes(ImageFormat.JPEG) })
    val fullPhoto = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        largest(readOrNull { camera[CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP_MAXIMUM_RESOLUTION]?.getOutputSizes(ImageFormat.JPEG) })
    } else {
        null
    }
    val sensor = camera[CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE]
    val pixels = camera[CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE]
    val focalLengths = camera[CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS]?.toList().orEmpty()
    val aperture = camera[CameraCharacteristics.LENS_INFO_AVAILABLE_APERTURES]?.toList().orEmpty().joinToString(", ") { "f/${decimalText(it.toDouble(), 2)}" }.ifEmpty { null }
    val hasOptical = CameraMetadata.LENS_OPTICAL_STABILIZATION_MODE_ON in camera[CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION].orNone()
    val hasVideo = camera[CameraCharacteristics.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES].orNone().any { it != CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_OFF }
    val hasFlash = camera[CameraCharacteristics.FLASH_INFO_AVAILABLE] == true
    val equivalent = if (sensor == null) emptyList() else focalLengths.mapNotNull { equivalentFocalLength(it, sensor.width, sensor.height) }
    val zoom = zoomText(camera)
    return CameraReading(
        id = id,
        facing = facing,
        megapixels = (fullPhoto ?: photo)?.megapixels,
        aperture = aperture,
        zoom = zoom,
        hasFlash = hasFlash,
        hasOpticalStabilization = hasOptical,
        equivalentMm = equivalent.firstOrNull(),
        groups = listOf(
            FactGroup(
                "Camera",
                listOf(
                    "Camera ID" to id,
                    "Facing" to facing,
                    "Photo size" to photo?.let(::photoSize),
                    "Full resolution" to fullPhoto?.let(::photoSize),
                    "Support level" to hardwareLevel(camera[CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL]),
                    "Lenses combined" to if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) camera.physicalCameraIds.size.takeIf { it > 1 }?.toString() else null,
                ),
            ),
            FactGroup(
                "Lens",
                listOf(
                    "Aperture" to aperture,
                    "Focal length" to focalLengths.joinToString(", ") { "${decimalText(it.toDouble(), 2)} mm" },
                    "35 mm equivalent" to equivalent.joinToString(", ") { "$it mm" },
                    "Zoom" to zoom,
                    "Optical stabilization" to yesNo(hasOptical),
                    "Video stabilization" to yesNo(hasVideo),
                    "Flash" to yesNo(hasFlash),
                    "Autofocus" to focusModes(camera[CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES].orNone()),
                ),
            ),
            FactGroup(
                "Sensor",
                listOf(
                    "Physical size" to sensor?.let { "${decimalText(it.width.toDouble(), 2)} × ${decimalText(it.height.toDouble(), 2)} mm" },
                    "Pixels" to pixels?.let { "${it.width} × ${it.height}" },
                    "ISO range" to camera[CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE]?.let { "${it.lower} to ${it.upper}" },
                    "Exposure time" to camera[CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE]?.let { "${exposureText(it.lower)} to ${exposureText(it.upper)}" },
                ),
            ),
            FactGroup(
                "Supported by the camera",
                listOf(
                    "Features" to camera[CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES].orNone().toList().mapNotNull(::capabilityName).joinToString(", "),
                    "Output formats" to readOrNull { streams?.outputFormats }.orNone().toList().mapNotNull(::formatName).joinToString(", "),
                ),
            ),
        ),
    )
}

private fun IntArray?.orNone(): IntArray = this ?: IntArray(0)

private val Size.megapixels: Double get() = width.toLong() * height / 1_000_000.0

private fun photoSize(size: Size) = "${size.width} × ${size.height} (${decimalText(size.megapixels)} MP)"

private fun largest(vararg sizes: Array<Size>?): Size? = sizes.flatMap { it?.toList().orEmpty() }.maxByOrNull { it.width.toLong() * it.height }

private fun zoomText(camera: CameraCharacteristics): String? {
    val range = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) camera[CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE] else null
    if (range != null) return if (range.lower < 1f) "${times(range.lower)} to ${times(range.upper)}" else "Up to ${times(range.upper)}"
    return camera[CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM]?.let { "Up to ${times(it)}" }
}

private fun times(zoom: Float) = "${decimalText(zoom.toDouble())}×"

/** The focal length that gives the same view on 35 mm film, whose picture is 43.27 mm from corner to corner. */
internal fun equivalentFocalLength(focalMm: Float, sensorWidth: Float, sensorHeight: Float): Int? {
    val diagonal = hypot(sensorWidth.toDouble(), sensorHeight.toDouble())
    return if (diagonal <= 0 || focalMm <= 0) null else (focalMm * 43.27 / diagonal).roundToInt()
}

/** "1/8,000 s" for short times and "0.5 s" for long ones. */
internal fun exposureText(nanos: Long): String {
    val seconds = nanos / 1e9
    return if (seconds >= 0.3 || seconds <= 0) "${decimalText(seconds)} s" else "1/${decimalText((1 / seconds).roundToLong().toDouble(), 0)} s"
}

private fun hardwareLevel(level: Int?): String? = when (level) {
    CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LEGACY -> "Legacy"
    CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LIMITED -> "Limited"
    CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_FULL -> "Full"
    CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_3 -> "Level 3"
    CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_EXTERNAL -> "External"
    else -> null
}

private fun focusModes(modes: IntArray): String {
    val names = modes.toList().mapNotNull {
        when (it) {
            CameraMetadata.CONTROL_AF_MODE_AUTO -> "Auto"
            CameraMetadata.CONTROL_AF_MODE_MACRO -> "Macro"
            CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_VIDEO -> "Continuous for video"
            CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_PICTURE -> "Continuous for photos"
            CameraMetadata.CONTROL_AF_MODE_EDOF -> "Extended depth of field"
            else -> null
        }
    }
    return if (names.isEmpty()) "None, fixed focus" else names.joinToString(", ")
}

private fun capabilityName(capability: Int): String? = when (capability) {
    CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_BACKWARD_COMPATIBLE -> "Standard photos"
    CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR -> "Manual sensor"
    CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_POST_PROCESSING -> "Manual processing"
    CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_RAW -> "RAW"
    CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_READ_SENSOR_SETTINGS -> "Reading sensor settings"
    CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_BURST_CAPTURE -> "Burst"
    CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_DEPTH_OUTPUT -> "Depth"
    CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_PRIVATE_REPROCESSING -> "Private reprocessing"
    CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_YUV_REPROCESSING -> "YUV reprocessing"
    CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_CONSTRAINED_HIGH_SPEED_VIDEO -> "High-speed video"
    CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_MOTION_TRACKING -> "Motion tracking"
    CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_LOGICAL_MULTI_CAMERA -> "Several lenses as one"
    CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_MONOCHROME -> "Black and white"
    CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_SECURE_IMAGE_DATA -> "Secure images"
    else -> null
}

private fun formatName(format: Int): String? = when (format) {
    ImageFormat.JPEG -> "JPEG"
    ImageFormat.JPEG_R -> "Ultra HDR JPEG"
    ImageFormat.HEIC -> "HEIC"
    ImageFormat.RAW_SENSOR -> "RAW"
    ImageFormat.RAW10 -> "RAW10"
    ImageFormat.RAW12 -> "RAW12"
    ImageFormat.YUV_420_888 -> "YUV 4:2:0"
    ImageFormat.YCBCR_P010 -> "10-bit YUV"
    ImageFormat.NV21 -> "NV21"
    ImageFormat.DEPTH16 -> "Depth map"
    ImageFormat.DEPTH_POINT_CLOUD -> "Depth point cloud"
    else -> null
}
