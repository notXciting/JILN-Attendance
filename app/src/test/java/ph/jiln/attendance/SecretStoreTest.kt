package ph.jiln.attendance

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ph.jiln.attendance.data.SecretStore

/**
 * Envelope format used to keep the phone's backup password out of storage as
 * plain text. The Android Keystore calls themselves run only on a device; the
 * pure packing rules are checked here.
 */
class SecretStoreTest {

    @Test
    fun `packed envelope carries the prefix and round-trips both parts`() {
        val iv = ByteArray(12) { it.toByte() }
        val ciphertext = "not-the-password".toByteArray()
        val envelope = SecretStore.pack(iv, ciphertext)
        assertTrue(envelope.startsWith("v1:"))
        assertFalse("the envelope must not contain the plain text", envelope.contains("not-the-password"))
        assertTrue(SecretStore.isProtected(envelope))
        val (outIv, outCt) = SecretStore.unpack(envelope)!!
        assertArrayEquals(iv, outIv)
        assertArrayEquals(ciphertext, outCt)
    }

    @Test
    fun `plain values and malformed envelopes are not treated as protected secrets`() {
        assertFalse(SecretStore.isProtected(null))
        assertFalse(SecretStore.isProtected(""))
        assertFalse(SecretStore.isProtected("my-password"))
        assertNull(SecretStore.unpack("my-password"))
        assertNull(SecretStore.unpack("v1:only-one-part"))
        assertNull(SecretStore.unpack("v1:a:b:c"))
        assertNull(SecretStore.unpack("v1:%%%:@@@"))
        assertNull(SecretStore.open("my-password"))
    }

    @Test
    fun `backup settings written to a backup file never contain a password`() {
        // The stored password is local-only: BackupJson.build writes a fixed
        // list of settings fields and none of them is the backup password.
        val settings = ph.jiln.attendance.data.AppSettings(backupPassword = "super-secret-pw")
        val json = ph.jiln.attendance.data.BackupJson.build(
            ph.jiln.attendance.data.BackupPayload(
                version = 2,
                locations = emptyList(),
                gatheringTypes = emptyList(),
                people = emptyList(),
                qrTokens = emptyList(),
                gatherings = emptyList(),
                attendance = emptyList()
            ),
            settings = settings
        )
        assertFalse(json.contains("super-secret-pw"))
        assertFalse(json.contains("backupPassword"))
        assertFalse(json.contains("backup_password"))
        assertEquals(0, ph.jiln.attendance.data.BackupJson.summarize(json).memberCount)
    }
}
