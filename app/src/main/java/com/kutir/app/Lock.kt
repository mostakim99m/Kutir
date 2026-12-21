package com.kutir.app

import android.content.Context
import android.os.SystemClock
import android.view.View
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

object Lock {
    private const val AUTH =
        BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL

    fun available(c: Context) =
        BiometricManager.from(c).canAuthenticate(AUTH) == BiometricManager.BIOMETRIC_SUCCESS

    fun prompt(a: FragmentActivity, title: String, onOk: () -> Unit, onFail: () -> Unit) {
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setAllowedAuthenticators(AUTH)
            .build()
        val bp = BiometricPrompt(a, ContextCompat.getMainExecutor(a), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) { onOk() }
            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) { onFail() }
        })
        bp.authenticate(info)
    }

    /**
     * Runs [action] only after the fingerprint / screen lock when [needed].
     * Without any phone lock there is nothing to check, so it just runs.
     */
    fun require(a: FragmentActivity, title: String, needed: Boolean, action: () -> Unit) {
        if (!needed || !available(a)) { action(); return }
        prompt(a, title, action, {})
    }
}

/** Hides the screen and asks for fingerprint / screen lock when the activity starts, or after 30 s away. */
class LockGuard(private val act: FragmentActivity, private val title: String) {
    var enabled = false
    var content: View? = null
    private var lastStop = 0L
    private var authing = false

    fun onStart() {
        if (!enabled || authing) { if (!enabled) content?.visibility = View.VISIBLE; return }
        val now = SystemClock.elapsedRealtime()
        if (lastStop != 0L && now - lastStop < 30_000) { content?.visibility = View.VISIBLE; return }
        content?.visibility = View.INVISIBLE
        authing = true
        Lock.prompt(act, title,
            { authing = false; content?.visibility = View.VISIBLE },
            { authing = false; act.finish() })
    }

    fun onStop() { if (enabled && !authing) lastStop = SystemClock.elapsedRealtime() }
}
