package cv.toolkit.screens

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import cv.toolkit.R
import cv.toolkit.ui.components.ActionButton
import cv.toolkit.ui.components.ActionTone
import cv.toolkit.ui.components.AppTextField
import cv.toolkit.ui.components.ErrorCard
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.SwitchRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.math.BigInteger
import java.security.SecureRandom

/** What the file needs before it can be changed. */
private enum class PdfLock { OPEN, RESTRICTED, PASSWORD }

/** The password opens the file, but isn't the one that may lift its limits. */
private class NotOwnerException : IOException()

@Composable
fun PdfPasswordScreen(navController: NavController) {
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val picker = rememberPdfPicker(allowLocked = true)
    val doc = picker.doc
    val run = rememberPdfRun()
    val result = rememberOutput()

    // Passwords are kept out of the saved state on purpose.
    var password by remember(doc) { mutableStateOf("") }
    var repeated by remember(doc) { mutableStateOf("") }
    var passwordError by remember(doc) { mutableStateOf<String?>(null) }
    var repeatError by remember(doc) { mutableStateOf<String?>(null) }
    var allowPrinting by rememberSaveable { mutableStateOf(true) }
    var allowCopying by rememberSaveable { mutableStateOf(true) }
    var allowChanges by rememberSaveable { mutableStateOf(true) }

    val lock by produceState<PdfLock?>(null, doc) {
        result.set(null)
        run.error = null
        value = null
        if (doc != null) value = withContext(Dispatchers.IO) { lockOf(context, doc) }
    }

    fun edited() {
        passwordError = null
        repeatError = null
        run.error = null
        result.set(null)
    }

    fun protect() {
        val source = doc ?: return
        passwordError = if (password.isEmpty()) "Enter a password" else null
        repeatError = if (password != repeated) "The passwords don't match" else null
        if (passwordError != null || repeatError != null) return
        focus.clearFocus()
        val permission = AccessPermission().apply {
            setCanPrint(allowPrinting)
            setCanPrintFaithful(allowPrinting)
            setCanExtractContent(allowCopying)
            setCanModify(allowChanges)
            setCanModifyAnnotations(allowChanges)
            setCanFillInForm(allowChanges)
            setCanAssembleDocument(allowChanges)
        }
        val chosen = password
        run.start(1) {
            val file = buildFile(context, "pdf") { protectPdf(context, source, chosen, permission, it) }
            result.set(ToolOutput(file, "${fileStem(source.name)}_protected.pdf", PDF_MIME, "opens with your password"))
        }
    }

    fun unlock() {
        val source = doc ?: return
        if (password.isEmpty()) {
            passwordError = "Enter the password"
            return
        }
        focus.clearFocus()
        val typed = password
        val needsOwner = lock == PdfLock.RESTRICTED
        run.start(1) {
            try {
                val file = buildFile(context, "pdf") { unlockPdf(context, source, typed, needsOwner, it) }
                result.set(ToolOutput(file, "${fileStem(source.name)}_unlocked.pdf", PDF_MIME, "no password"))
            } catch (_: InvalidPasswordException) {
                passwordError = "This password doesn't open the file"
            } catch (_: NotOwnerException) {
                passwordError = "This isn't the owner password of the file"
            }
        }
    }

    ToolPage(stringResource(R.string.pdf_password_title), { navController.popBackStack() }) {
        PdfPickCard(picker, enabled = !run.running)
        when (lock) {
            null -> Unit
            PdfLock.OPEN -> SectionCard(title = "Add a password") {
                PasswordField("Password", password, { password = it; edited() }, passwordError, ImeAction.Next)
                PasswordField("Repeat password", repeated, { repeated = it; edited() }, repeatError, ImeAction.Done) { protect() }
                Column {
                    SwitchRow("Allow printing", allowPrinting, { allowPrinting = it; edited() })
                    SwitchRow("Allow copying text", allowCopying, { allowCopying = it; edited() })
                    SwitchRow("Allow changes", allowChanges, { allowChanges = it; edited() })
                }
                ActionButton(
                    "Protect",
                    { protect() },
                    Modifier.fillMaxWidth(),
                    tone = if (result.output == null) ActionTone.PRIMARY else ActionTone.SECONDARY,
                    loading = run.running,
                )
            }
            PdfLock.PASSWORD, PdfLock.RESTRICTED -> SectionCard(title = "Remove the password") {
                Text(
                    if (lock == PdfLock.PASSWORD) "This file asks for a password when it is opened."
                    else "Anyone can open this file, but printing, copying or changes are restricted. Removing that takes the owner password.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                PasswordField(
                    if (lock == PdfLock.PASSWORD) "Current password" else "Owner password",
                    password,
                    { password = it; edited() },
                    passwordError,
                    ImeAction.Done,
                ) { unlock() }
                ActionButton(
                    "Remove password",
                    { unlock() },
                    Modifier.fillMaxWidth(),
                    tone = if (result.output == null) ActionTone.PRIMARY else ActionTone.SECONDARY,
                    loading = run.running,
                )
            }
        }
        run.error?.let { ErrorCard(it) }
        result.output?.let { OutputFileCard(it) }
    }
}

@Composable
private fun PasswordField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    error: String?,
    action: ImeAction,
    onDone: () -> Unit = {},
) {
    var visible by remember { mutableStateOf(false) }
    AppTextField(
        value = value,
        onValueChange = onChange,
        modifier = Modifier.fillMaxWidth(),
        label = { Text(label) },
        trailingIcon = {
            IconButton(onClick = { visible = !visible }) {
                Icon(
                    if (visible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                    if (visible) "Hide password" else "Show password",
                    Modifier.size(20.dp),
                )
            }
        },
        supportingText = error?.let { { Text(it) } },
        isError = error != null,
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = action),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        singleLine = true,
    )
}

// ─── PDFBox ─────────────────────────────────────────────────────────────────

private fun lockOf(context: Context, doc: PdfDoc): PdfLock {
    if (doc.locked) return PdfLock.PASSWORD
    return try {
        loadWithPdfBox(context, doc.file).use { if (it.isEncrypted) PdfLock.RESTRICTED else PdfLock.OPEN }
    } catch (_: InvalidPasswordException) {
        PdfLock.PASSWORD
    } catch (_: Exception) {
        // The page renderer could read it; protecting reports the problem if PDFBox really can't.
        PdfLock.OPEN
    }
}

private fun protectPdf(context: Context, doc: PdfDoc, password: String, permission: AccessPermission, target: File) {
    // The owner password lifts all limits. With the same password for both, readers would ignore them.
    val owner = BigInteger(160, SecureRandom()).toString(36)
    loadWithPdfBox(context, doc.file).use { document ->
        val policy = StandardProtectionPolicy(owner, password, permission)
        policy.encryptionKeyLength = 256
        document.protect(policy)
        document.save(target)
    }
    // A protected file that can't be opened again would be a lost document.
    try {
        loadWithPdfBox(context, target, password).close()
    } catch (_: Exception) {
        throw ToolException("This password can't be used for a PDF. Try one with plain letters and digits.")
    }
}

private fun unlockPdf(context: Context, doc: PdfDoc, password: String, needsOwner: Boolean, target: File) {
    loadWithPdfBox(context, doc.file, password).use { document ->
        if (needsOwner && !document.currentAccessPermission.isOwnerPermission) throw NotOwnerException()
        document.isAllSecurityToBeRemoved = true
        document.save(target)
    }
}
