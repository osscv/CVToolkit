package cv.toolkit.device

import android.app.KeyguardManager
import android.app.admin.DevicePolicyManager
import android.content.Context
import android.os.Build
import android.provider.Settings
import cv.toolkit.screens.CheckLevel
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

/** One thing that was looked at. [settings] are the pages that change it, best first. */
data class SecurityFinding(val name: String, val level: CheckLevel, val status: String, val detail: String, val settings: List<String> = emptyList())

data class SecurityAudit(val findings: List<SecurityFinding>) {
    val problems: Int get() = findings.count { it.level == CheckLevel.BAD }
    val warnings: Int get() = findings.count { it.level == CheckLevel.WARNING }
    val passed: Int get() = findings.count { it.level == CheckLevel.GOOD }

    /** Checks with an outcome. What the phone doesn't tell counts neither for nor against it. */
    val judged: Int get() = passed + warnings + problems
}

fun auditSecurity(context: Context): SecurityAudit {
    val resolver = context.contentResolver
    val developer = readOrNull { Settings.Global.getInt(resolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1 }
    val debugging = readOrNull { Settings.Global.getInt(resolver, Settings.Global.ADB_ENABLED, 0) == 1 }
    val isLocked = readOrNull { (context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager)?.isDeviceSecure }
    val encryption = readOrNull { (context.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager)?.storageEncryptionStatus }
    val verifier = readOrNull {
        Settings.Global.getInt(resolver, "package_verifier_enable", 1) == 1 && Settings.Global.getInt(resolver, "package_verifier_user_consent", 1) != -1
    }
    return SecurityAudit(
        listOf(
            rootFinding(suFile(), isMagiskInstalled(context), Build.TAGS.orEmpty()),
            screenLockFinding(isLocked),
            encryptionFinding(encryption),
            patchFinding(Build.VERSION.SECURITY_PATCH, System.currentTimeMillis()),
            verifierFinding(verifier),
            debuggingFinding(debugging),
            developerFinding(developer),
            mockLocationFinding(developer),
            unknownSourcesFinding(context),
        ),
    )
}

private val developerPages = listOf(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS, Settings.ACTION_DEVICE_INFO_SETTINGS)

private fun unknown(name: String, settings: List<String> = emptyList()) =
    SecurityFinding(name, CheckLevel.INFO, "Unknown", "The phone doesn't let apps see this.", settings)

private val suFolders = listOf("/system/bin", "/system/xbin", "/sbin", "/su/bin", "/vendor/bin", "/system/sd/xbin", "/system/bin/failsafe", "/data/local", "/data/local/bin", "/data/local/xbin")

private fun suFile(): String? = suFolders.map { "$it/su" }.firstOrNull { readOrNull { File(it).exists() } == true }

private fun isMagiskInstalled(context: Context): Boolean = readOrNull { context.packageManager.getPackageInfo("com.topjohnwu.magisk", 0) } != null

internal fun rootFinding(suFile: String?, hasMagisk: Boolean, buildTags: String): SecurityFinding = when {
    suFile != null -> SecurityFinding("Root access", CheckLevel.BAD, "Rooted", "Found $suFile. Any app that gets root access can read everything.")
    hasMagisk -> SecurityFinding("Root access", CheckLevel.BAD, "Rooted", "Magisk is installed. Any app that gets root access can read everything.")
    "test-keys" in buildTags -> SecurityFinding("Root access", CheckLevel.WARNING, "Unofficial system", "No root found, but the system is signed with public test keys.")
    else -> SecurityFinding("Root access", CheckLevel.GOOD, "Not rooted", "No sign of root access.")
}

private fun screenLockFinding(isLocked: Boolean?): SecurityFinding {
    val pages = listOf(Settings.ACTION_SECURITY_SETTINGS)
    return when (isLocked) {
        null -> unknown("Screen lock", pages)
        true -> SecurityFinding("Screen lock", CheckLevel.GOOD, "On", "A PIN, pattern or password protects the phone.", pages)
        false -> SecurityFinding("Screen lock", CheckLevel.BAD, "Off", "Anyone who picks up the phone can open it. Set a PIN, pattern or password.", pages)
    }
}

internal fun encryptionFinding(status: Int?): SecurityFinding {
    val pages = listOf(Settings.ACTION_SECURITY_SETTINGS)
    return when (status) {
        null -> unknown("Encryption", pages)
        DevicePolicyManager.ENCRYPTION_STATUS_ACTIVE, DevicePolicyManager.ENCRYPTION_STATUS_ACTIVE_PER_USER ->
            SecurityFinding("Encryption", CheckLevel.GOOD, "On", "Files can't be read without unlocking the phone.", pages)
        DevicePolicyManager.ENCRYPTION_STATUS_ACTIVE_DEFAULT_KEY ->
            SecurityFinding("Encryption", CheckLevel.WARNING, "Not tied to the lock", "Files are encrypted, but the screen lock isn't needed to read them.", pages)
        else -> SecurityFinding("Encryption", CheckLevel.BAD, "Off", "Files can be read straight from the storage chip.", pages)
    }
}

/** [patch] is a day like "2026-10-05". Phones with support get an update every month or quarter. */
internal fun patchFinding(patch: String?, now: Long): SecurityFinding {
    val pages = listOf("android.settings.SYSTEM_UPDATE_SETTINGS", Settings.ACTION_DEVICE_INFO_SETTINGS)
    val day = readOrNull { SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).apply { isLenient = false }.parse(patch.orEmpty()) } ?: return unknown("Security update", pages)
    val months = TimeUnit.MILLISECONDS.toDays(now - day.time) / 30
    val date = SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(Date(day.time))
    return when {
        months < 4 -> SecurityFinding("Security update", CheckLevel.GOOD, "Recent", "Updated to $date.", pages)
        months < 12 -> SecurityFinding("Security update", CheckLevel.WARNING, "$months months old", "The last one is from $date. Look for a system update.", pages)
        else -> SecurityFinding("Security update", CheckLevel.BAD, "Over a year old", "The last one is from $date. Known holes since then are still open.", pages)
    }
}

private fun verifierFinding(isOn: Boolean?): SecurityFinding = when (isOn) {
    null -> unknown("App scanning")
    true -> SecurityFinding("App scanning", CheckLevel.GOOD, "On", "Apps are checked for malware when you install them.")
    false -> SecurityFinding("App scanning", CheckLevel.BAD, "Off", "Turn on Play Protect in the Play Store, so new apps are checked for malware.")
}

private fun debuggingFinding(isOn: Boolean?): SecurityFinding = when (isOn) {
    null -> unknown("USB debugging", developerPages)
    true -> SecurityFinding("USB debugging", CheckLevel.WARNING, "On", "A trusted computer on the cable can control the phone. Turn it off when you don't need it.", developerPages)
    false -> SecurityFinding("USB debugging", CheckLevel.GOOD, "Off", "A computer on the cable can't control the phone.", developerPages)
}

private fun developerFinding(isOn: Boolean?): SecurityFinding = when (isOn) {
    null -> unknown("Developer options", developerPages)
    true -> SecurityFinding("Developer options", CheckLevel.WARNING, "On", "They hold settings that weaken the phone's protection.", developerPages)
    false -> SecurityFinding("Developer options", CheckLevel.GOOD, "Off", "The settings that weaken protection are out of reach.")
}

/** Android tells no app which one may fake the location, only that this needs the developer options. */
private fun mockLocationFinding(isDeveloper: Boolean?): SecurityFinding = when (isDeveloper) {
    false -> SecurityFinding("Mock location", CheckLevel.GOOD, "Off", "No app can fake the location without the developer options.")
    else -> SecurityFinding("Mock location", CheckLevel.INFO, "Check yourself", "See “Select mock location app” in the developer options.", developerPages)
}

@Suppress("DEPRECATION")
private fun unknownSourcesFinding(context: Context): SecurityFinding {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        // Allowed app by app since Android 8, and an app can only see its own permission.
        return SecurityFinding(
            "Unknown sources", CheckLevel.INFO, "Check yourself", "See which apps may install other apps from outside the store.",
            listOf(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES),
        )
    }
    val pages = listOf(Settings.ACTION_SECURITY_SETTINGS)
    return when (readOrNull { Settings.Secure.getInt(context.contentResolver, Settings.Secure.INSTALL_NON_MARKET_APPS, 0) == 1 }) {
        null -> unknown("Unknown sources", pages)
        true -> SecurityFinding("Unknown sources", CheckLevel.WARNING, "Allowed", "Apps from outside the store can be installed.", pages)
        false -> SecurityFinding("Unknown sources", CheckLevel.GOOD, "Blocked", "Only the store can install apps.", pages)
    }
}
