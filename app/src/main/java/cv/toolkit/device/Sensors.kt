package cv.toolkit.device

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateMapOf
import cv.toolkit.data.compassPoint
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.sqrt

enum class SensorKind(val label: String, val type: Int, val unit: String, val hasAxes: Boolean) {
    ACCELEROMETER("Accelerometer", Sensor.TYPE_ACCELEROMETER, "m/s²", true),
    GYROSCOPE("Gyroscope", Sensor.TYPE_GYROSCOPE, "rad/s", true),
    MAGNETOMETER("Magnetometer", Sensor.TYPE_MAGNETIC_FIELD, "µT", true),
    LIGHT("Light", Sensor.TYPE_LIGHT, "lux", false),
    PROXIMITY("Proximity", Sensor.TYPE_PROXIMITY, "cm", false),
    PRESSURE("Pressure", Sensor.TYPE_PRESSURE, "hPa", false),
    GRAVITY("Gravity", Sensor.TYPE_GRAVITY, "m/s²", true),
    ROTATION("Rotation vector", Sensor.TYPE_ROTATION_VECTOR, "", true),
}

/** [history] holds one figure per update: the value itself, or the strength over all three axes. */
class SensorReading(val values: List<Float>, val history: List<Float>)

private const val UPDATE_MS = 200L
private const val HISTORY = 60

/** The phone's sensors, read together. The page gets a few updates a second however fast they report. */
@Stable
class SensorBoard(context: Context) {
    private val manager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val sensors: Map<SensorKind, Sensor> = SensorKind.entries.mapNotNull { kind -> readOrNull { manager?.getDefaultSensor(kind.type) }?.let { kind to it } }.toMap()

    val readings = mutableStateMapOf<SensorKind, SensorReading>()

    val available: List<SensorKind> get() = SensorKind.entries.filter { it in sensors }
    val missing: List<SensorKind> get() = SensorKind.entries.filter { it !in sensors }

    fun model(kind: SensorKind): String? = sensors[kind]?.let { listOfNotNull(it.name, it.vendor).filter(String::isNotBlank).distinct().joinToString(", ") }

    fun maximumRange(kind: SensorKind): Float = sensors[kind]?.maximumRange ?: 0f

    /** Reads until the caller is cancelled, then lets the sensors sleep again. */
    suspend fun read() {
        val latest = HashMap<Int, List<Float>>()
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                latest[event.sensor.type] = event.values.toList()
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        try {
            for (sensor in sensors.values) manager?.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
            while (true) {
                delay(UPDATE_MS)
                for (kind in sensors.keys) {
                    val values = latest[kind.type]?.takeIf { it.isNotEmpty() } ?: continue
                    val figure = if (kind.hasAxes) strength(values) else values[0]
                    readings[kind] = SensorReading(values, (readings[kind]?.history.orEmpty() + figure).takeLast(HISTORY))
                }
            }
        } finally {
            manager?.unregisterListener(listener)
        }
    }
}

internal fun strength(values: List<Float>): Float = sqrt(values.take(3).sumOf { it.toDouble() * it }).toFloat()

/** The reading in a word or two, or null where numbers say it all. */
fun sensorWord(kind: SensorKind, values: List<Float>, maximumRange: Float): String? = when (kind) {
    SensorKind.ACCELEROMETER -> if (abs(strength(values) - SensorManager.GRAVITY_EARTH) < 0.4f) "Still" else "Moving"
    SensorKind.GYROSCOPE -> if (strength(values) < 0.05f) "Still" else "Turning"
    // The Earth's field is 25 to 65 µT.
    SensorKind.MAGNETOMETER -> if (strength(values) in 20f..70f) "Normal" else "Metal or magnet nearby"
    SensorKind.LIGHT -> lightWord(values[0])
    SensorKind.PROXIMITY -> if (isNear(values[0], maximumRange)) "Near" else "Far"
    SensorKind.PRESSURE -> null
    SensorKind.GRAVITY -> positionWord(values)
    SensorKind.ROTATION -> null
}

internal fun lightWord(lux: Float): String = when {
    lux < 10 -> "Dark"
    lux < 50 -> "Dim"
    lux < 500 -> "Indoor light"
    lux < 10_000 -> "Outdoor light"
    else -> "Direct sunlight"
}

/** Many of these sensors only know two values: 0 and their maximum. */
internal fun isNear(distance: Float, maximumRange: Float): Boolean = distance < minOf(maximumRange.takeIf { it > 0 } ?: 5f, 5f)

internal fun positionWord(gravity: List<Float>): String? {
    if (gravity.size < 3) return null
    val (x, y, z) = gravity
    return when (maxOf(abs(x), abs(y), abs(z))) {
        abs(z) -> if (z >= 0) "Lying face up" else "Lying face down"
        abs(y) -> if (y >= 0) "Upright" else "Upside down"
        else -> "On its side"
    }
}

/** What follows from the reading, as a sentence. */
fun sensorNote(kind: SensorKind, values: List<Float>): String? = when (kind) {
    SensorKind.PRESSURE -> "About ${fixedText(SensorManager.getAltitude(SensorManager.PRESSURE_STANDARD_ATMOSPHERE, values[0]).toDouble(), 0)} m above sea level in average weather."
    SensorKind.ROTATION -> readOrNull {
        val matrix = FloatArray(9)
        // Some phones send more than the four values this accepts.
        SensorManager.getRotationMatrixFromVector(matrix, values.take(4).toFloatArray())
        val degrees = Math.toDegrees(SensorManager.getOrientation(matrix, FloatArray(3))[0].toDouble()).let { (it + 360) % 360 }
        "The top of the phone points ${compassPoint(degrees)} (${fixedText(degrees, 0)}°)."
    }
    else -> null
}
