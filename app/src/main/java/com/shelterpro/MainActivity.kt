package com.shelterpro

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.lifecycleScope
import com.shelterpro.model.ShelterPrefs
import com.shelterpro.service.NetworkVpnService
import com.shelterpro.ui.screens.MainNavigation
import com.shelterpro.ui.theme.ShelterProTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * FragmentActivity so BiometricPrompt can attach. App-lock gate wraps the
 * main Compose tree; when the pref `appLockEnabled` is off, the gate is a
 * no-op and content renders immediately.
 */
class MainActivity : FragmentActivity() {

    private val notificationPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* result is best-effort — nothing to do with it */ }

    private val vpnConsentLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            NetworkVpnService.start(this)
        } else {
            lifecycleScope.launch {
                ShelterPrefs(this@MainActivity).setBlockInternet(false)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        maybeRequestNotificationPermission()
        handleVpnConsentRequest(intent)
        setContent {
            ShelterProTheme {
                var unlocked by remember { mutableStateOf(false) }
                var lockRequired by remember { mutableStateOf<Boolean?>(null) }

                // Re-lock when the app goes to the background. ON_STOP fires
                // when the user leaves the app (not on rotation, not on tab
                // switches within the app). On next ON_RESUME we prompt again.
                DisposableEffect(Unit) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_STOP && lockRequired == true) {
                            unlocked = false
                        }
                    }
                    lifecycle.addObserver(observer)
                    onDispose { lifecycle.removeObserver(observer) }
                }

                // Initial pref load. Prompt immediately if lock is required.
                LaunchedEffect(Unit) {
                    val pref = ShelterPrefs(this@MainActivity).appLockEnabled.first()
                    lockRequired = pref
                    if (!pref) unlocked = true
                    else promptBiometric(onSuccess = { unlocked = true })
                }

                // Every time the app returns to foreground while locked, prompt.
                DisposableEffect(lockRequired) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_RESUME &&
                            lockRequired == true && !unlocked
                        ) {
                            promptBiometric(onSuccess = { unlocked = true })
                        }
                    }
                    lifecycle.addObserver(observer)
                    onDispose { lifecycle.removeObserver(observer) }
                }

                when {
                    lockRequired == null -> SplashSurface()
                    lockRequired == true && !unlocked -> LockScreen(
                        onUnlock = { promptBiometric(onSuccess = { unlocked = true }) }
                    )
                    else -> Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = MaterialTheme.colorScheme.background,
                    ) { MainNavigation() }
                }
            }
        }
    }

    override fun onNewIntent(newIntent: Intent) {
        super.onNewIntent(newIntent)
        setIntent(newIntent)
        handleVpnConsentRequest(newIntent)
    }

    private fun handleVpnConsentRequest(triggerIntent: Intent?) {
        if (triggerIntent?.getBooleanExtra(EXTRA_REQUEST_VPN_CONSENT, false) != true) return
        triggerIntent.removeExtra(EXTRA_REQUEST_VPN_CONSENT)
        val consentIntent = VpnService.prepare(this) ?: run {
            NetworkVpnService.start(this)
            return
        }
        runCatching { vpnConsentLauncher.launch(consentIntent) }
    }

    fun requestVpnConsentInteractively() {
        val consentIntent = VpnService.prepare(this) ?: run {
            NetworkVpnService.start(this)
            return
        }
        runCatching { vpnConsentLauncher.launch(consentIntent) }
    }

    private fun maybeRequestNotificationPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val granted = ContextCompat.checkSelfPermission(
            this, Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    private fun promptBiometric(onSuccess: () -> Unit) {
        val bm = BiometricManager.from(this)
        val authenticators = BiometricManager.Authenticators.BIOMETRIC_STRONG or
            BiometricManager.Authenticators.BIOMETRIC_WEAK or
            BiometricManager.Authenticators.DEVICE_CREDENTIAL
        val canAuth = bm.canAuthenticate(authenticators)
        if (canAuth != BiometricManager.BIOMETRIC_SUCCESS) {
            // No biometric / device-credential available — don't trap the user.
            // Disable the pref automatically so they can regain access.
            lifecycleScope.launch {
                ShelterPrefs(this@MainActivity).setAppLockEnabled(false)
            }
            onSuccess()
            return
        }
        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Unlock ShelterPro")
            .setSubtitle("Use your fingerprint, face, or device PIN")
            .setAllowedAuthenticators(authenticators)
            .build()
        val prompt = BiometricPrompt(
            this,
            ContextCompat.getMainExecutor(this),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    onSuccess()
                }
                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    // User cancelled or error — stay on lock screen.
                }
            }
        )
        prompt.authenticate(promptInfo)
    }

    companion object {
        const val EXTRA_REQUEST_VPN_CONSENT = "com.shelterpro.extra.REQUEST_VPN_CONSENT"
    }
}

@Composable
private fun SplashSurface() {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) { /* blank while pref loads */ }
}

@Composable
private fun LockScreen(onUnlock: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(
                Icons.Filled.Lock,
                null,
                modifier = Modifier.size(64.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.height(16.dp))
            Text(
                "ShelterPro is locked",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "Unlock to manage frozen apps.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(24.dp))
            Button(onClick = onUnlock) { Text("Unlock") }
        }
    }
}
