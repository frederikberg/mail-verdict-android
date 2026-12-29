package com.frederikberg.mailverdict.security

import android.app.Activity
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.PersistableBundle
import android.print.PrintAttributes
import android.print.PrintJob
import android.print.PrintManager
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.credentials.CreatePasswordRequest
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.credentials.GetPasswordOption
import androidx.credentials.PasswordCredential
import androidx.credentials.exceptions.CreateCredentialCancellationException
import androidx.credentials.exceptions.CreateCredentialException
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.kit.format.MailFormat
import com.frederikberg.mailverdict.kit.unlock.MailKey
import com.frederikberg.mailverdict.kit.unlock.MailKeyKept
import com.frederikberg.mailverdict.push.FcmAvailability
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.time.Instant
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** What a screen showing a Mail Key offers to keep it, and how the last attempt went. */
class MailKeyKeeping(
    /** Which button was last seen through; a copy is not among them, it is easily lost. */
    val saved: Saved? = null,
    val copied: Boolean = false,
    val problem: String? = null,
    val onSavePassword: () -> Unit = {},
    val onSavePdf: () -> Unit = {},
    val onPrint: () -> Unit = {},
    val onCopy: () -> Unit = {},
) {
    enum class Saved { Password, Pdf }
}

/** The ways to keep [mailKey] on this phone; [onKept] hears of each that went through. */
@Composable
fun rememberMailKeyKeeping(
    mailKey: MailKey?,
    account: String,
    serverUrl: String,
    onKept: (MailKeyKept) -> Unit,
): MailKeyKeeping {
    val context = LocalContext.current
    val resources = LocalResources.current
    val activity = LocalActivity.current
    val scope = rememberCoroutineScope()
    val kept by rememberUpdatedState(onKept)
    var saved by remember(mailKey) { mutableStateOf<MailKeyKeeping.Saved?>(null) }
    var copied by remember(mailKey) { mutableStateOf(false) }
    var problem by remember(mailKey) { mutableStateOf<String?>(null) }

    fun pdf(key: MailKey) =
        MailKeyPdf.render(
            key,
            resources.getString(R.string.mail_key_title),
            resources.getString(R.string.mail_key_pdf_text, serverUrl, account, MailFormat.moment(Instant.now())),
        )
    val createFile =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { place ->
            if (place == null || mailKey == null) return@rememberLauncherForActivityResult
            scope.launch {
                if (write(context, place, pdf(mailKey))) {
                    saved = MailKeyKeeping.Saved.Pdf
                    kept(MailKeyKept.OnPaper)
                } else {
                    problem = resources.getString(R.string.mail_key_pdf_failed)
                }
            }
        }
    if (mailKey == null) return MailKeyKeeping()
    return MailKeyKeeping(
        saved = saved,
        copied = copied,
        problem = problem,
        onSavePassword = {
            problem = null
            scope.launch {
                when (activity?.let { savePassword(it, account, mailKey) }) {
                    true -> {
                        saved = MailKeyKeeping.Saved.Password
                        kept(MailKeyKept.InPasswordManager)
                    }
                    false -> problem = resources.getString(R.string.mail_key_password_refused)
                    null -> Unit
                }
            }
        },
        onSavePdf = {
            problem = null
            createFile.launch(fileName(resources.getString(R.string.mail_key_pdf_name)))
        },
        onPrint = {
            problem = null
            activity?.let { print(it, pdf(mailKey)) { kept(MailKeyKept.OnPaper) } }
        },
        onCopy = {
            copy(context, resources.getString(R.string.mail_key_label), mailKey)
            copied = true
        },
    )
}

/** Two of them in one folder are told apart by when each was made: only the newest key opens anything. */
private fun fileName(name: String): String =
    "$name ${LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH.mm", Locale.ROOT))}.pdf"

/** True when the password manager has it, false when none took it, null when the person closed its sheet. */
private suspend fun savePassword(
    activity: Activity,
    account: String,
    mailKey: MailKey,
): Boolean? =
    try {
        CredentialManager.create(activity).createCredential(activity, CreatePasswordRequest(account, mailKey.text))
        true
    } catch (_: CreateCredentialCancellationException) {
        null
    } catch (_: CreateCredentialException) {
        false
    }

private suspend fun write(
    context: Context,
    place: Uri,
    pdf: ByteArray,
): Boolean =
    withContext(Dispatchers.IO) {
        try {
            context.contentResolver.openOutputStream(place, "wt")?.use { it.write(pdf) } != null
        } catch (_: IOException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }

private fun print(
    activity: Activity,
    pdf: ByteArray,
    onPrinted: () -> Unit,
) {
    val name = activity.getString(R.string.mail_key_pdf_name)
    var job: PrintJob? = null
    val adapter =
        MailKeyPrintAdapter(name, pdf) {
            if (job?.let { it.isQueued || it.isStarted || it.isCompleted } == true) onPrinted()
        }
    job = activity.getSystemService(PrintManager::class.java).print(name, adapter, PrintAttributes.Builder().build())
}

/** Marked as a secret, so the keyboard and the clipboard's preview do not show it. */
private fun copy(
    context: Context,
    label: String,
    mailKey: MailKey,
) {
    val clip = ClipData.newPlainText(label, mailKey.text)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        clip.description.extras =
            PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
    }
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
}

/** How a saved Mail Key comes back: from the password manager, or with the camera from the PDF. */
class MailKeyFilling(
    val problem: String? = null,
    val onFill: () -> Unit = {},
    /** Null on a phone without Google's code scanner. */
    val onScan: (() -> Unit)? = null,
)

@Composable
fun rememberMailKeyFilling(onFound: (String) -> Unit): MailKeyFilling {
    val context = LocalContext.current
    val resources = LocalResources.current
    val activity = LocalActivity.current
    val scope: CoroutineScope = rememberCoroutineScope()
    val found by rememberUpdatedState(onFound)
    var problem by remember { mutableStateOf<String?>(null) }
    val canScan = remember { FcmAvailability.playServices(context) }

    fun take(text: String?) {
        val key = MailKey.orNull(text)
        if (key == null) problem = resources.getString(R.string.mail_key_scan_other) else found(key.text)
    }
    return MailKeyFilling(
        problem = problem,
        onFill = {
            problem = null
            if (activity != null) {
                scope.launch {
                    try {
                        savedPassword(activity)?.let(found)
                    } catch (_: GetCredentialCancellationException) {
                        // Closed without choosing one.
                    } catch (_: GetCredentialException) {
                        problem = resources.getString(R.string.mail_key_fill_none)
                    }
                }
            }
        },
        onScan =
            {
                problem = null
                val options = GmsBarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build()
                GmsBarcodeScanning
                    .getClient(activity ?: context, options)
                    .startScan()
                    .addOnSuccessListener { take(it.rawValue) }
                    .addOnFailureListener { problem = resources.getString(R.string.mail_key_scan_unavailable) }
                Unit
            }.takeIf { canScan },
    )
}

private suspend fun savedPassword(activity: Activity): String? {
    val request = GetCredentialRequest(listOf(GetPasswordOption()))
    val credential = CredentialManager.create(activity).getCredential(activity, request).credential
    return (credential as? PasswordCredential)?.password
}
