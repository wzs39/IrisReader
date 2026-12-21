package com.iris.reader.engine.pdf.security

import com.iris.reader.core.datastore.SecureCredentialStore
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Encrypts remembered PDF passwords via the M0 Tink + Android Keystore [SecureCredentialStore].
 * Passwords are never persisted in plaintext inside Room or Preferences DataStore.
 */
@Singleton
class PdfPasswordVault @Inject constructor(
    private val credentialStore: SecureCredentialStore,
) {
    suspend fun getSavedPassword(fileFingerprint: String): String? {
        if (fileFingerprint.isBlank()) return null
        return credentialStore.getSecret(keyFor(fileFingerprint))
    }

    suspend fun savePassword(fileFingerprint: String, password: String) {
        if (fileFingerprint.isBlank() || password.isEmpty()) return
        credentialStore.putSecret(keyFor(fileFingerprint), password)
    }

    suspend fun clearPassword(fileFingerprint: String) {
        if (fileFingerprint.isBlank()) return
        credentialStore.removeSecret(keyFor(fileFingerprint))
    }

    internal fun keyFor(fileFingerprint: String): String {
        val safe = fileFingerprint.replace(SAFE_KEY_REGEX, "_").trim('_').ifEmpty { "default" }
        return "$KEY_PREFIX$safe"
    }

    companion object {
        const val KEY_PREFIX: String = "pdf_pwd_"
        private val SAFE_KEY_REGEX = Regex("[^A-Za-z0-9_-]")
    }
}
