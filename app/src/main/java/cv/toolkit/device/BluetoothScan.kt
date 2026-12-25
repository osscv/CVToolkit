package cv.toolkit.device

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import kotlinx.coroutines.delay

enum class BluetoothKind(val label: String) { CLASSIC("Classic"), LOW_ENERGY("Low Energy"), DUAL("Classic and Low Energy") }

data class NearbyDevice(
    val address: String,
    val name: String?,
    /** Newest signal strength in dBm. Null for a paired device that hasn't been heard. */
    val rssi: Int?,
    val kind: BluetoothKind?,
    /** What it is, such as "Phone", when it says so. */
    val type: String?,
    val isPaired: Boolean,
) {
    /** A newer sighting: it wins, except where it says nothing. */
    fun updatedBy(newer: NearbyDevice) = NearbyDevice(
        address = address,
        name = newer.name ?: name,
        rssi = newer.rssi ?: rssi,
        kind = newer.kind ?: kind,
        type = newer.type ?: type,
        isPaired = newer.isPaired || isPaired,
    )
}

enum class Signal(val label: String) { EXCELLENT("Excellent"), GOOD("Good"), FAIR("Fair"), WEAK("Weak") }

fun signalOf(rssi: Int): Signal = when {
    rssi >= -50 -> Signal.EXCELLENT
    rssi >= -70 -> Signal.GOOD
    rssi >= -85 -> Signal.FAIR
    else -> Signal.WEAK
}

/** The permissions to ask for before a scan, and whether the ones it can't do without are there. */
class BluetoothAccess(private val context: Context) {
    private val needsLocation = needsLocation(context)
    private val isNew = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    private val required = buildList {
        if (isNew) {
            add(Manifest.permission.BLUETOOTH_SCAN)
            add(Manifest.permission.BLUETOOTH_CONNECT)
        }
        if (needsLocation) add(Manifest.permission.ACCESS_FINE_LOCATION)
    }

    /** Android ignores a request for the exact location that leaves out the approximate one. */
    val toRequest: Array<String> = (required + listOfNotNull(Manifest.permission.ACCESS_COARSE_LOCATION.takeIf { needsLocation })).toTypedArray()

    val isGranted: Boolean get() = required.all { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }

    val asksForLocation: Boolean get() = needsLocation
}

/** Scan results can reveal where the phone is, so Android wants the location permission unless the app declares it never looks. */
private fun needsLocation(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
    val info = readOrNull { context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS) } ?: return true
    val index = info.requestedPermissions?.indexOf(Manifest.permission.BLUETOOTH_SCAN) ?: -1
    val flags = info.requestedPermissionsFlags?.getOrNull(index) ?: 0
    return flags and PackageInfo.REQUESTED_PERMISSION_NEVER_FOR_LOCATION == 0
}

/** Looks for classic and Low Energy devices at the same time. Use it on the main thread, with [BluetoothAccess] granted. */
@Stable
@SuppressLint("MissingPermission")
class BluetoothScan(private val context: Context, private val adapter: BluetoothAdapter) {
    val devices = mutableStateMapOf<String, NearbyDevice>()
    var secondsLeft by mutableIntStateOf(0)
        private set
    var problem by mutableStateOf<String?>(null)
        private set

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent == null) return
            val device = IntentCompat.getParcelableExtra(intent, BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java) ?: return
            val rssi = intent.getShortExtra(BluetoothDevice.EXTRA_RSSI, Short.MIN_VALUE)
            add(device, rssi.takeIf { it != Short.MIN_VALUE }?.toInt(), intent.getStringExtra(BluetoothDevice.EXTRA_NAME))
        }
    }

    private val callback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) = add(result.device, result.rssi, result.scanRecord?.deviceName)

        override fun onScanFailed(errorCode: Int) {
            if (errorCode != SCAN_FAILED_ALREADY_STARTED) problem = "Low Energy devices can't be scanned right now. Turn Bluetooth off and on, then try again."
        }
    }

    /** Scans until the time is up or the caller is cancelled. Either way the radio is released. */
    suspend fun run(seconds: Int = 15) {
        devices.clear()
        problem = null
        try {
            readOrNull { adapter.bondedDevices }.orEmpty().forEach { add(it, null, null) }
            val filter = IntentFilter(BluetoothDevice.ACTION_FOUND).apply { addAction(BluetoothDevice.ACTION_NAME_CHANGED) }
            // The sender is Android's Bluetooth app, which counts as another app.
            ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
            val foundClassic = readOrNull { adapter.startDiscovery() } == true
            val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
            val foundLowEnergy = readOrNull { adapter.bluetoothLeScanner?.startScan(null, settings, callback) } != null
            if (!foundClassic && !foundLowEnergy) {
                problem = "The scan didn't start. Turn Bluetooth off and on, then try again."
                return
            }
            for (left in seconds downTo 1) {
                secondsLeft = left
                delay(1_000)
            }
        } finally {
            secondsLeft = 0
            readOrNull { adapter.bluetoothLeScanner?.stopScan(callback) }
            readOrNull { adapter.cancelDiscovery() }
            readOrNull { context.unregisterReceiver(receiver) }
        }
    }

    private fun add(device: BluetoothDevice, rssi: Int?, announcedName: String?) {
        val seen = NearbyDevice(
            address = device.address ?: return,
            name = (announcedName ?: readOrNull { device.name })?.trim()?.ifEmpty { null },
            rssi = rssi,
            kind = when (readOrNull { device.type }) {
                BluetoothDevice.DEVICE_TYPE_CLASSIC -> BluetoothKind.CLASSIC
                BluetoothDevice.DEVICE_TYPE_LE -> BluetoothKind.LOW_ENERGY
                BluetoothDevice.DEVICE_TYPE_DUAL -> BluetoothKind.DUAL
                else -> null
            },
            type = readOrNull { device.bluetoothClass?.majorDeviceClass }?.let(::deviceTypeName),
            isPaired = readOrNull { device.bondState } == BluetoothDevice.BOND_BONDED,
        )
        devices[seen.address] = devices[seen.address]?.updatedBy(seen) ?: seen
    }
}

private fun deviceTypeName(major: Int): String? = when (major) {
    BluetoothClass.Device.Major.AUDIO_VIDEO -> "Audio or video"
    BluetoothClass.Device.Major.COMPUTER -> "Computer"
    BluetoothClass.Device.Major.HEALTH -> "Health"
    BluetoothClass.Device.Major.IMAGING -> "Printer or camera"
    BluetoothClass.Device.Major.NETWORKING -> "Network"
    BluetoothClass.Device.Major.PERIPHERAL -> "Keyboard or mouse"
    BluetoothClass.Device.Major.PHONE -> "Phone"
    BluetoothClass.Device.Major.TOY -> "Toy"
    BluetoothClass.Device.Major.WEARABLE -> "Wearable"
    else -> null
}
