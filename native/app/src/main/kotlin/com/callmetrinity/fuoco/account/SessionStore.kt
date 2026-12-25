package com.callmetrinity.fuoco.account

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class Session(val email: String, val accessToken: String, val refreshToken: String)

interface SessionStore {
    fun load(): Session?

    /** `null` efface la session. */
    fun save(session: Session?)
}

/**
 * Session chiffrée par une clé qui ne quitte pas le téléphone, et tenue hors des sauvegardes
 * d'Android : ailleurs, elle serait illisible.
 */
class EncryptedSessionStore(context: Context) : SessionStore {
    private val file = File(context.noBackupFilesDir, "session")

    override fun load(): Session? = try {
        val bytes = file.readBytes()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, IV_SIZE))
        Json.decodeFromString<Session>(cipher.doFinal(bytes, IV_SIZE, bytes.size - IV_SIZE).decodeToString())
    } catch (_: IOException) {
        null
    } catch (_: GeneralSecurityException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    override fun save(session: Session?) {
        if (session == null) {
            file.delete()
            return
        }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val encrypted = cipher.iv + cipher.doFinal(Json.encodeToString(session).encodeToByteArray())
        // Écrit à côté puis renommé : une coupure ne laisse pas une session à moitié écrite.
        val draft = File(file.path + ".tmp")
        draft.writeBytes(encrypted)
        if (!draft.renameTo(file)) throw IOException("Session non enregistrée")
    }

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build(),
        )
        return generator.generateKey()
    }

    private companion object {
        const val KEY_ALIAS = "fuoco.session"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_SIZE = 12
    }
}
