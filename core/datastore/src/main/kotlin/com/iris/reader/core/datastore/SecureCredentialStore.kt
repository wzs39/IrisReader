package com.iris.reader.core.datastore

import android.content.Context
import android.util.Base64
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeyTemplates
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.aead.AeadConfig
import com.google.crypto.tink.integration.android.AndroidKeysetManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.charset.StandardCharsets
import javax.inject.Inject
import javax.inject.Singleton

interface SecureCredentialStore {
    suspend fun putSecret(key: String, value: String)
    suspend fun getSecret(key: String): String?
    suspend fun removeSecret(key: String)
    suspend fun clearAll()
}

@Singleton
class TinkCredentialStore @Inject constructor(
    @ApplicationContext private val context: Context,
) : SecureCredentialStore {

    private val encryptedPrefs by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        context.getSharedPreferences(VALUES_PREF_NAME, Context.MODE_PRIVATE)
    }

    private val aead: Aead by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        AeadConfig.register()
        val keysetHandle = AndroidKeysetManager.Builder()
            .withSharedPref(context, KEYSET_PREF_NAME, KEYSET_ALIAS)
            .withKeyTemplate(KeyTemplates.get("AES256_GCM"))
            .withMasterKeyUri(MASTER_KEY_URI)
            .build()
            .keysetHandle
        keysetHandle.getPrimitive(RegistryConfiguration.get(), Aead::class.java)
    }

    override suspend fun putSecret(key: String, value: String): Unit = withContext(Dispatchers.IO) {
        require(key.isNotBlank()) { "Credential key must not be blank" }
        val plaintext = value.toByteArray(StandardCharsets.UTF_8)
        val aad = key.toByteArray(StandardCharsets.UTF_8)
        val ciphertext = aead.encrypt(plaintext, aad)
        val encoded = Base64.encodeToString(ciphertext, Base64.NO_WRAP)
        encryptedPrefs.edit().putString(key, encoded).apply()
    }

    override suspend fun getSecret(key: String): String? = withContext(Dispatchers.IO) {
        if (key.isBlank()) return@withContext null
        val encoded = encryptedPrefs.getString(key, null) ?: return@withContext null
        val ciphertext = Base64.decode(encoded, Base64.NO_WRAP)
        val aad = key.toByteArray(StandardCharsets.UTF_8)
        val plaintext = aead.decrypt(ciphertext, aad)
        String(plaintext, StandardCharsets.UTF_8)
    }

    override suspend fun removeSecret(key: String): Unit = withContext(Dispatchers.IO) {
        encryptedPrefs.edit().remove(key).apply()
    }

    override suspend fun clearAll(): Unit = withContext(Dispatchers.IO) {
        encryptedPrefs.edit().clear().apply()
    }

    companion object {
        private const val KEYSET_PREF_NAME = "iris_reader_tink_keyset_prefs"
        private const val KEYSET_ALIAS = "iris_reader_tink_keyset"
        private const val VALUES_PREF_NAME = "iris_reader_secure_credentials"
        private const val MASTER_KEY_URI = "android-keystore://iris_reader_master_key"
    }
}
