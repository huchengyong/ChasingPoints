package cn.dianzaozao.zhuifen.core.session

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import cn.dianzaozao.zhuifen.core.config.AppConfiguration
import cn.dianzaozao.zhuifen.core.network.ApiClient
import cn.dianzaozao.zhuifen.core.network.ApiError
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json

interface CredentialStore {
    fun load(): Credentials?
    fun save(credentials: Credentials)
    fun delete()
}

class InMemoryCredentialStore(
    initial: Credentials? = null,
) : CredentialStore {
    private val lock = Any()
    private var stored: Credentials? = initial

    var saveCount: Int = 0
        private set

    var deleteCount: Int = 0
        private set

    var saveError: Throwable? = null

    val credentials: Credentials?
        get() = synchronized(lock) { stored }

    override fun load(): Credentials? = synchronized(lock) { stored }

    override fun save(credentials: Credentials) {
        synchronized(lock) {
            saveCount += 1
            saveError?.let { throw it }
            stored = credentials
        }
    }

    override fun delete() {
        synchronized(lock) {
            deleteCount += 1
            stored = null
        }
    }
}

private val Context.credentialDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "chasing_points_credentials",
)

internal object AesGcmEnvelope {
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val TAG_LENGTH_BITS = 128

    fun encrypt(plaintext: ByteArray, secretKey: SecretKey): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey)
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plaintext)
        val encoder = Base64.getEncoder()
        return "${encoder.encodeToString(iv)}:${encoder.encodeToString(ciphertext)}"
    }

    fun decrypt(payload: String, secretKey: SecretKey): ByteArray? {
        val parts = payload.split(':')
        if (parts.size != 2) return null
        return runCatching {
            val decoder = Base64.getDecoder()
            val iv = decoder.decode(parts[0])
            val ciphertext = decoder.decode(parts[1])
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(TAG_LENGTH_BITS, iv))
            cipher.doFinal(ciphertext)
        }.getOrNull()
    }
}

class KeystoreDataStoreCredentialStore(
    context: Context,
    private val slot: String = AppConfiguration.credentialSlot,
    private val json: Json = ApiClient.defaultJson(),
) : CredentialStore {
    private val appContext: Context = context.applicationContext ?: context
    private val prefKey = stringPreferencesKey(slot)
    private val keyAlias = "chasing_points.credential.$slot"

    override fun load(): Credentials? = runCatching {
        val encoded = runBlocking {
            appContext.credentialDataStore.data.first()[prefKey]
        } ?: return null
        val secretKey = loadExistingKey() ?: return null
        val plaintext = AesGcmEnvelope.decrypt(encoded, secretKey) ?: return null
        json.decodeFromString(Credentials.serializer(), plaintext.decodeToString())
    }.getOrNull()

    override fun save(credentials: Credentials) {
        try {
            val secretKey = getOrCreateKey()
            val plaintext = json.encodeToString(Credentials.serializer(), credentials).encodeToByteArray()
            val encoded = AesGcmEnvelope.encrypt(plaintext, secretKey)
            runBlocking {
                appContext.credentialDataStore.edit { prefs ->
                    prefs[prefKey] = encoded
                }
            }
        } catch (_: Throwable) {
            throw ApiError(message = "无法安全保存登录状态", kind = ApiError.Kind.INVALID_RESPONSE)
        }
    }

    override fun delete() {
        runCatching {
            runBlocking {
                appContext.credentialDataStore.edit { prefs ->
                    prefs.remove(prefKey)
                }
            }
        }
    }

    private fun loadExistingKey(): SecretKey? {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val entry = keyStore.getEntry(keyAlias, null) as? KeyStore.SecretKeyEntry
        return entry?.secretKey
    }

    private fun getOrCreateKey(): SecretKey {
        loadExistingKey()?.let { return it }
        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            keyAlias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    }
}
