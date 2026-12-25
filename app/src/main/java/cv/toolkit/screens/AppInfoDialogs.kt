package cv.toolkit.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import cv.toolkit.R
import cv.toolkit.ui.components.TintedIcon

private const val PRIVACY_POLICY =
    """CV Toolkit respects your privacy and is committed to protecting your personal data.

Data Collection:
- We DO NOT upload your network information to our servers or anywhere else.
- All network scans, device information, and lookup results stay on your phone only.
- All data processing is performed locally on your device.
- We do not collect, store, transmit, or share your personal data.

Permissions:
- Internet: Required for IP lookups, DNS queries, and network connectivity tests.
- Network State: Used to detect your current network configuration.
- Foreground Service: Used for background speed tests.

Advertising:
- This app displays advertisements provided by Google AdMob.
- Google may collect and use data for personalized advertising. Please refer to Google's Privacy Policy for more information.

Local Storage:
- All data including IP lookup history is stored locally on your device only.
- No data is uploaded to our servers or any external servers.
- You can clear this data by clearing the app's data in your device settings."""

private const val TERMS_OF_USE =
    """By using CV Toolkit, you agree to the following terms:

1. Intended Use: This app is designed for legitimate network diagnostics, troubleshooting, and educational purposes only.

2. Responsible Use: You agree to use this app only on networks and devices you own or have explicit permission to test. Unauthorized network scanning may be illegal in your jurisdiction.

3. No Warranty: This app is provided "as is" without warranty of any kind. The developer is not responsible for any damages or legal issues arising from the use of this app.

4. Accuracy: While we strive for accuracy, network information and test results may vary and should not be relied upon for critical decisions.

5. Third-Party Services: Some features rely on third-party APIs (IP lookup, DNS resolution). Their availability and accuracy are not guaranteed.

6. Updates: We may update these terms at any time. Continued use of the app constitutes acceptance of any changes.

Last updated: December 2024"""

@Composable
fun PrivacyDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.privacy_terms)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp)) {
                Text("Privacy Policy", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                Text(PRIVACY_POLICY, style = MaterialTheme.typography.bodyMedium)
                Text("Terms of Use", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                Text(TERMS_OF_USE, style = MaterialTheme.typography.bodyMedium)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } },
    )
}

@Composable
fun AboutDialog(onDismiss: () -> Unit) {
    val uriHandler = LocalUriHandler.current
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { TintedIcon(Icons.Filled.Person, MaterialTheme.colorScheme.primary) },
        title = { Text("Khoo Lay Yang") },
        text = {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                TextButton(onClick = { runCatching { uriHandler.openUri("https://www.dkly.net") } }) { Text("www.dkly.net") }
                Text(
                    "Copyright All Rights Reserved",
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center,
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } },
    )
}
