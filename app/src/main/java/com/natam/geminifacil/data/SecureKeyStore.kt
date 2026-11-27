package com.natam.geminifacil.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.security.KeyStore

/**
 * Guarda a chave da API com criptografia (AES-256-GCM, chave mestra no Android Keystore).
 * Tem auto-recuperação: se o Keystore não bater mais com o que foi salvo
 * (AEADBadTagException etc.), limpa tudo e recria do zero.
 */
class SecureKeyStore(private val context: Context) {

    private val fileName = "gemini_secure_prefs"
    private val keyName = "api_key"

    private var prefs: SharedPreferences = openOrRecover()

    private fun create(): SharedPreferences {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        return EncryptedSharedPreferences.create(
            context,
            fileName,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }

    private fun wipe() {
        try {
            context.deleteSharedPreferences(fileName)
        } catch (_: Exception) {
        }
        try {
            val ks = KeyStore.getInstance("AndroidKeyStore")
            ks.load(null)
            ks.deleteEntry(MasterKey.DEFAULT_MASTER_KEY_ALIAS)
        } catch (_: Exception) {
        }
    }

    private fun openOrRecover(): SharedPreferences {
        return try {
            val p = create()
            p.getString(keyName, null) // força a leitura para detectar corrupção já aqui
            p
        } catch (e: Exception) {
            wipe()
            create()
        }
    }

    fun getKey(): String? {
        return try {
            prefs.getString(keyName, null)
        } catch (e: Exception) {
            wipe()
            prefs = create()
            null
        }
    }

    fun saveKey(key: String) {
        try {
            prefs.edit().putString(keyName, key).commit()
        } catch (e: Exception) {
            wipe()
            prefs = create()
            prefs.edit().putString(keyName, key).commit()
        }
    }

    fun clear() {
        try {
            prefs.edit().remove(keyName).commit()
        } catch (e: Exception) {
            wipe()
            prefs = create()
        }
    }
}
