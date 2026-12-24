package ph.jiln.attendance.data

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Encrypts locally saved secrets — today the phone's backup password — with
 * an AES-256-GCM key that lives in the Android Keystore and never leaves it.
 *
 * Only the `v1:<iv>:<ciphertext>` envelope returned by [protect] is written
 * to storage. The plain secret is never persisted, never logged, and is not
 * part of any backup file. [pack] / [unpack] are pure JVM so the envelope
 * format is unit-tested without Android.
 */
object SecretStore {

    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val KEY_ALIAS = "jiln_local_secret_aes_gcm_v1"
    private const val PREFIX = "v1:"
    private const val TAG_BITS = 128

    // The envelope only changes when the secret changes, so caching the last
    // decrypted value avoids a Keystore round trip on every settings emission.
    @Volatile private var cachedEnvelope: String? = null
    @Volatile private var cachedPlain: String? = null

    /** True when [stored] is an envelope produced by [protect]. */
    fun isProtected(stored: String?): Boolean = stored != null && stored.startsWith(PREFIX)

    /** Packs the cipher IV and ciphertext into the storable envelope (pure JVM). */
    fun pack(iv: ByteArray, ciphertext: ByteArray): String {
        val b64 = Base64.getEncoder()
        return PREFIX + b64.encodeToString(iv) + ":" + b64.encodeToString(ciphertext)
    }

    /** Unpacks an envelope into (iv, ciphertext); null when malformed. */
    fun unpack(stored: String): Pair<ByteArray, ByteArray>? {
        if (!isProtected(stored)) return null
        val parts = stored.removePrefix(PREFIX).split(':')
        if (parts.size != 2) return null
        return try {
            val b64 = Base64.getDecoder()
            b64.decode(parts[0]) to b64.decode(parts[1])
        } catch (e: IllegalArgumentException) {
            null
        }
    }

    @Synchronized
    private fun key(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return generator.generateKey()
    }

    /**
     * Encrypts [plain] and returns its envelope. Throws when the Keystore key
     * cannot be used; callers must then not store the secret at all.
     */
    fun protect(plain: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val ciphertext = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        val envelope = pack(cipher.iv, ciphertext)
        cachedEnvelope = envelope
        cachedPlain = plain
        return envelope
    }

    /**
     * Decrypts an envelope produced by [protect]. Returns null when it cannot
     * be opened (for example after the Keystore key was lost), so callers
     * treat the secret as absent rather than crashing.
     */
    @Synchronized
    fun open(stored: String): String? {
        if (!isProtected(stored)) return null
        if (stored == cachedEnvelope) return cachedPlain
        val (iv, ciphertext) = unpack(stored) ?: return null
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(TAG_BITS, iv))
            String(cipher.doFinal(ciphertext), Charsets.UTF_8).also { plain ->
                cachedEnvelope = stored
                cachedPlain = plain
            }
        } catch (e: Exception) {
            null
        }
    }
}
