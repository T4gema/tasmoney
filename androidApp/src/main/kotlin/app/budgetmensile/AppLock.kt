package app.budgetmensile

import android.app.Activity
import android.app.KeyguardManager
import android.content.Intent
import android.hardware.biometrics.BiometricManager.Authenticators
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import android.view.WindowManager

/**
 * Impronta, volto o codice, con la finestra del telefono: l'app sa solo se è andata bene.
 * Prima di Android 10 la finestra è un'altra schermata, aperta da [older].
 */
fun Activity.authenticate(title: String, older: (Intent) -> Unit, onSuccess: () -> Unit) {
    if (Build.VERSION.SDK_INT < 29) {
        @Suppress("DEPRECATION")
        val intent = getSystemService(KeyguardManager::class.java).createConfirmDeviceCredentialIntent(title, null)
        // Null se nel frattempo il blocco schermo è stato tolto.
        return if (intent != null) older(intent) else Unit
    }
    val prompt = BiometricPrompt.Builder(this).setTitle(title).setConfirmationRequired(false)
    if (Build.VERSION.SDK_INT >= 30) {
        prompt.setAllowedAuthenticators(Authenticators.BIOMETRIC_WEAK or Authenticators.DEVICE_CREDENTIAL)
    } else {
        @Suppress("DEPRECATION")
        prompt.setDeviceCredentialAllowed(true)
    }
    prompt.build().authenticate(
        CancellationSignal(), mainExecutor,
        object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) = onSuccess()
        },
    )
}

/** Con il blocco attivo gli importi non si vedono nemmeno tra le app recenti. */
fun Activity.hideFromRecents(hide: Boolean) {
    if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(!hide)
    // Prima di Android 13 si può solo vietare anche gli screenshot.
    else if (hide) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
    else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
}
