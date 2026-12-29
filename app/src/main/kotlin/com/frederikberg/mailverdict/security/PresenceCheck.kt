package com.frederikberg.mailverdict.security

import android.app.Activity
import android.app.KeyguardManager
import android.content.Intent
import android.hardware.biometrics.BiometricManager.Authenticators
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.frederikberg.mailverdict.kit.unlock.PresenceConfirmation
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

/**
 * Asks for the fingerprint, the face or the phone's own unlock before the phone's secret is read for a step that could let
 * somebody in. The question belongs to the activity on screen ([attach]); with none there is nobody to ask.
 */
class PresenceCheck : PresenceConfirmation {
    private var activity: ComponentActivity? = null

    /** The system's own unlock screen, which Android 10 and older show instead of the prompt. */
    private var unlockScreen: ActivityResultLauncher<Intent>? = null
    private var answer: CompletableDeferred<Boolean>? = null

    /** Called from the activity's `onCreate`. */
    fun attach(activity: ComponentActivity) {
        val launcher =
            activity.registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
                answer?.complete(it.resultCode == Activity.RESULT_OK)
            }
        this.activity = activity
        unlockScreen = launcher
        activity.lifecycle.addObserver(
            object : DefaultLifecycleObserver {
                override fun onDestroy(owner: LifecycleOwner) {
                    if (this@PresenceCheck.activity !== activity) return
                    this@PresenceCheck.activity = null
                    unlockScreen = null
                }
            },
        )
    }

    override suspend fun invoke(reason: String): Boolean =
        withContext(Dispatchers.Main) {
            val activity = activity ?: return@withContext false
            val keyguard = activity.getSystemService(KeyguardManager::class.java)
            when {
                // A phone without a screen lock has nothing to ask with, and whoever holds it holds everything.
                !keyguard.isDeviceSecure -> true
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> prompt(activity, reason)
                else -> showUnlockScreen(keyguard, reason)
            }
        }

    @RequiresApi(Build.VERSION_CODES.R)
    private suspend fun prompt(
        activity: ComponentActivity,
        reason: String,
    ): Boolean =
        suspendCancellableCoroutine { continuation ->
            val cancel = CancellationSignal()
            continuation.invokeOnCancellation { cancel.cancel() }
            BiometricPrompt
                .Builder(activity)
                .setTitle(reason)
                .setAllowedAuthenticators(Authenticators.BIOMETRIC_WEAK or Authenticators.DEVICE_CREDENTIAL)
                .build()
                .authenticate(
                    cancel,
                    activity.mainExecutor,
                    object : BiometricPrompt.AuthenticationCallback() {
                        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                            if (continuation.isActive) continuation.resume(true)
                        }

                        /** The person closed it, or too many tries: a single finger that did not match is not told here. */
                        override fun onAuthenticationError(
                            errorCode: Int,
                            errString: CharSequence,
                        ) {
                            if (continuation.isActive) continuation.resume(false)
                        }
                    },
                )
        }

    @Suppress("DEPRECATION")
    private suspend fun showUnlockScreen(
        keyguard: KeyguardManager,
        reason: String,
    ): Boolean {
        val intent = keyguard.createConfirmDeviceCredentialIntent(reason, null) ?: return true
        val launcher = unlockScreen ?: return false
        val waiting = CompletableDeferred<Boolean>().also { answer = it }
        launcher.launch(intent)
        return waiting.await()
    }
}
