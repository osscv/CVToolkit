package cv.toolkit.data

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat

/**
 * Android 17 blocks traffic to devices on the local network until the user allows it. Without
 * the permission sockets just time out, so tools that touch the LAN have to ask first.
 */
object LocalNetworkAccess {
    const val PERMISSION = "android.permission.ACCESS_LOCAL_NETWORK"
    private const val ANDROID_17 = 37

    fun isGranted(context: Context): Boolean =
        Build.VERSION.SDK_INT < ANDROID_17 ||
            ContextCompat.checkSelfPermission(context, PERMISSION) == PackageManager.PERMISSION_GRANTED

    /** True for private, link-local and `.local` targets. Other names are assumed to be public. */
    fun isLocalTarget(target: String): Boolean {
        val host = target.trim().substringAfter("://").substringBefore('/').removePrefix("[").substringBefore(']').lowercase()
        if (host.endsWith(".local") || host.endsWith(".lan") || host.endsWith(".home.arpa")) return true
        if (host.count { it == ':' } > 1) return host.startsWith("fe80") || host.startsWith("fc") || host.startsWith("fd")
        val name = host.substringBefore(':')
        val octets = name.split('.').map { it.toIntOrNull() ?: return name.isNotEmpty() && '.' !in name && name != "localhost" }
        if (octets.size != 4) return false
        return octets[0] == 10 ||
            (octets[0] == 172 && octets[1] in 16..31) ||
            (octets[0] == 192 && octets[1] == 168) ||
            (octets[0] == 169 && octets[1] == 254) ||
            (octets[0] == 100 && octets[1] in 64..127)
    }
}

/**
 * Returns a function that runs `action(granted)`, asking for local network access first if the
 * target needs it. Pass a null target for tools that always scan the LAN.
 */
@Composable
fun rememberLocalNetworkGate(): (target: String?, action: (granted: Boolean) -> Unit) -> Unit {
    val context = LocalContext.current
    var pending by remember { mutableStateOf<((Boolean) -> Unit)?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        pending?.invoke(granted)
        pending = null
    }
    return { target, action ->
        val local = target == null || LocalNetworkAccess.isLocalTarget(target)
        if (!local || LocalNetworkAccess.isGranted(context)) {
            action(true)
        } else {
            pending = action
            launcher.launch(LocalNetworkAccess.PERMISSION)
        }
    }
}
