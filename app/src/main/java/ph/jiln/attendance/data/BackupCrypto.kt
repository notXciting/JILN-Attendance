package ph.jiln.attendance.data

import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Optional password encryption for backup files. Pure JVM (javax.crypto) so
 * it is unit-testable without Android.
 *
 * Format (UTF-8 text; encrypted files still end in .json so folder listing
 * and retention treat them like any other backup):
 *
 *     JILNENC1
 *     <base64 salt (16 bytes)>:<base64 iv (12 bytes)>:<base64 ciphertext>
 *
 * Key = PBKDF2WithHmacSHA256(password, salt, 65 536 iterations, 256 bits);
 * cipher = AES-256/GCM/NoPadding (128-bit auth tag). A wrong password or a
 * tampered file fails the GCM check and is reported as a wrong password.
 * Old plain-JSON backups are not marked with JILNENC1 and parse as before.
 */
object BackupCrypto {

    const val MARKER = "JILNENC1"
    private const val ITERATIONS = 65_536
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val KEY_BITS = 256
    private const val TAG_BITS = 128

    private val random = SecureRandom()

    /** True when the text is an encrypted backup wrapped by [encrypt]. */
    fun isEncrypted(text: String): Boolean {
        val trimmed = text.trimStart('\uFEFF', ' ', '\r', '\n', '\t')
        return trimmed.startsWith(MARKER)
    }

    /** Encrypts a plain JSON backup with [password]. Empty passwords are refused. */
    fun encrypt(plainJson: String, password: String): String {
        require(password.isNotEmpty()) { "Backup password cannot be empty." }
        val salt = ByteArray(SALT_BYTES).also { random.nextBytes(it) }
        val iv = ByteArray(IV_BYTES).also { random.nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, deriveKey(password, salt), GCMParameterSpec(TAG_BITS, iv))
        val ciphertext = cipher.doFinal(plainJson.toByteArray(Charsets.UTF_8))
        val b64 = Base64.getEncoder()
        return buildString {
            append(MARKER)
            append('\n')
            append(b64.encodeToString(salt))
            append(':')
            append(b64.encodeToString(iv))
            append(':')
            append(b64.encodeToString(ciphertext))
        }
    }

    /**
     * Decrypts an encrypted backup. Throws [BackupException] with a clear
     * message when the password is wrong or the file is damaged.
     */
    fun decrypt(text: String, password: String): String {
        if (!isEncrypted(text)) return text
        val body = text.trimStart('\uFEFF', ' ', '\r', '\n', '\t')
            .removePrefix(MARKER)
            .trim()
        val parts = body.split(':')
        if (parts.size != 3) {
            throw BackupException("This encrypted backup is damaged and cannot be read.")
        }
        return try {
            val b64 = Base64.getDecoder()
            val salt = b64.decode(parts[0])
            val iv = b64.decode(parts[1])
            val ciphertext = b64.decode(parts[2])
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, deriveKey(password, salt), GCMParameterSpec(TAG_BITS, iv))
            String(cipher.doFinal(ciphertext), Charsets.UTF_8)
        } catch (e: BackupException) {
            throw e
        } catch (e: Exception) {
            throw BackupException("That password is not correct for this backup.")
        }
    }

    private fun deriveKey(password: String, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(password.toCharArray(), salt, ITERATIONS, KEY_BITS)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        return SecretKeySpec(factory.generateSecret(spec).encoded, "AES")
    }
}
