package com.shelterpro.admin

import android.content.Context
import android.util.Log
import java.io.File
import java.security.MessageDigest
import java.security.SecureRandom

object DsremoCliAuth {

    private const val TAG = "DsremoCliAuth"
    private const val TOKEN_FILE = "dsremo-cli.token"
    private const val TOKEN_BYTES = 32
    private const val EXTRA_TOKEN = "token"

    fun ensureTokenExists(context: Context) {
        val file = tokenFile(context)
        if (file.exists() && file.length() > 0) return
        val token = ByteArray(TOKEN_BYTES).also { SecureRandom().nextBytes(it) }
        val encoded = android.util.Base64.encodeToString(
            token,
            android.util.Base64.URL_SAFE or android.util.Base64.NO_PADDING or android.util.Base64.NO_WRAP
        )
        runCatching {
            file.writeText(encoded)
            file.setReadable(false, false)
            file.setReadable(true, true)
        }.onFailure { Log.e(TAG, "token write failed: $it") }
    }

    fun verify(context: Context, intent: android.content.Intent): Boolean {
        ensureTokenExists(context)
        val provided = intent.getStringExtra(EXTRA_TOKEN)?.toByteArray(Charsets.UTF_8) ?: return reject("missing token")
        val expected = runCatching { tokenFile(context).readText().trim().toByteArray(Charsets.UTF_8) }
            .getOrElse { return reject("token file unreadable: $it") }
        if (expected.isEmpty()) return reject("token file empty")
        if (!MessageDigest.isEqual(provided, expected)) return reject("token mismatch")
        return true
    }

    private fun reject(reason: String): Boolean {
        Log.w(TAG, "CLI broadcast rejected: $reason")
        return false
    }

    private fun tokenFile(context: Context): File = File(context.filesDir, TOKEN_FILE)
}
