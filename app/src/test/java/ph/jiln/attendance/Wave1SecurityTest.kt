package ph.jiln.attendance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ph.jiln.attendance.data.AppLockRules
import ph.jiln.attendance.data.AppPermissions
import ph.jiln.attendance.data.LockTimeout
import ph.jiln.attendance.data.PassphraseGenerator
import ph.jiln.attendance.data.PasswordStrength
import ph.jiln.attendance.data.PasswordStrengthRules
import ph.jiln.attendance.data.PinVerifier
import ph.jiln.attendance.data.PrivacyMask
import ph.jiln.attendance.data.RecoveryCode
import java.io.File
import java.util.Random

/**
 * Wave 1.7 — app lock, recovery code, lock timeout, privacy masking, backup
 * password strength and the shipped permission set.
 */
class Wave1SecurityTest {

    // ---------- PIN verifier ----------

    @Test fun pin_lengthRules() {
        assertFalse(PinVerifier.isAcceptable("123"))
        assertTrue(PinVerifier.isAcceptable("1234"))
        assertTrue(PinVerifier.isAcceptable("12345678"))
        assertFalse(PinVerifier.isAcceptable("123456789"))
        assertFalse(PinVerifier.isAcceptable("12a4"))
        assertFalse(PinVerifier.isAcceptable(""))
    }

    @Test fun pin_wrapAndVerifyRoundTrip() {
        val stored = PinVerifier.wrap("4821")
        assertTrue(PinVerifier.verify("4821", stored))
        assertFalse(PinVerifier.verify("4822", stored))
        assertFalse(PinVerifier.verify("", stored))
    }

    @Test fun pin_verifierHidesPlainPinAndFormatsAsThreeParts() {
        val stored = PinVerifier.wrap("4821")
        val parts = stored.split(':')
        assertEquals(3, parts.size)
        assertFalse(stored.contains("4821"))
        // The stored hash is not the PIN in disguise.
        assertNotEquals("4821", parts[2])
    }

    @Test fun pin_samePinDifferentSaltGivesDifferentVerifier() {
        val a = PinVerifier.wrap("4821")
        val b = PinVerifier.wrap("4821")
        assertNotEquals(a, b)
        assertTrue(PinVerifier.verify("4821", a))
        assertTrue(PinVerifier.verify("4821", b))
    }

    @Test fun pin_malformedVerifierNeverVerifies() {
        assertFalse(PinVerifier.verify("4821", "garbage"))
        assertFalse(PinVerifier.verify("4821", "salt:abc:hash"))
        assertFalse(PinVerifier.verify("4821", "salt:0:hash"))
        assertFalse(PinVerifier.verify("4821", "salt:60000"))
    }

    @Test fun pin_iterationsAreReadFromTheVerifier() {
        // A verifier stored with fewer iterations still verifies, so raising
        // the work factor later never locks anyone out.
        val stored = PinVerifier.wrap("4821", iterations = 1_000)
        assertTrue(PinVerifier.verify("4821", stored))
    }

    // ---------- Recovery code ----------

    @Test fun recoveryCode_has12CharactersWithoutLookAlikes() {
        val code = RecoveryCode.generate(Random(42))
        assertEquals(RecoveryCode.LENGTH, code.length)
        assertTrue(code.all { it in "ABCDEFGHJKLMNPQRSTUVWXYZ23456789" })
        assertFalse(code.any { it in "IO01" })
    }

    @Test fun recoveryCode_generationIsRepeatableWithASeed() {
        assertEquals(RecoveryCode.generate(Random(7)), RecoveryCode.generate(Random(7)))
    }

    @Test fun recoveryCode_normalizesCaseSpacesAndHyphens() {
        assertEquals("ABCD2345EFGH", RecoveryCode.normalize(" abcd-2345 efgh "))
    }

    @Test fun recoveryCode_formatGroupsInFours() {
        assertEquals("ABCD-2345-EFGH", RecoveryCode.format("abcd2345efgh"))
    }

    @Test fun recoveryCode_roundTripAndWrongCodeFails() {
        val code = RecoveryCode.generate(Random(99))
        val stored = RecoveryCode.wrap(code)
        assertTrue(RecoveryCode.verify(RecoveryCode.format(code).lowercase(), stored))
        assertFalse(RecoveryCode.verify("AAAA-BBBB-CCCC", stored))
        assertFalse(RecoveryCode.verify(code.dropLast(1), stored))
    }

    // ---------- Lock timeout rules ----------

    @Test fun lock_coldStartOnlyWhenEnabledWithPin() {
        assertTrue(AppLockRules.lockedOnLaunch(enabled = true, hasPin = true))
        assertFalse(AppLockRules.lockedOnLaunch(enabled = true, hasPin = false))
        assertFalse(AppLockRules.lockedOnLaunch(enabled = false, hasPin = true))
        assertFalse(AppLockRules.lockedOnLaunch(enabled = false, hasPin = false))
    }

    @Test fun lock_disabledNeverLocksOnResume() {
        assertFalse(
            AppLockRules.shouldLockOnResume(false, LockTimeout.IMMEDIATE, 0L, 10_000_000L)
        )
    }

    @Test fun lock_resumeWithoutBackgroundingDoesNotLock() {
        for (timeout in LockTimeout.entries) {
            assertFalse(
                AppLockRules.shouldLockOnResume(true, timeout, leftAtMillis = null, nowMillis = 1L)
            )
        }
    }

    @Test fun lock_immediateLocksOnAnyReturn() {
        assertTrue(AppLockRules.shouldLockOnResume(true, LockTimeout.IMMEDIATE, 1_000L, 1_001L))
    }

    @Test fun lock_oneMinuteWaitsSixtySeconds() {
        assertFalse(
            AppLockRules.shouldLockOnResume(true, LockTimeout.ONE_MINUTE, 1_000L, 60_999L)
        )
        assertTrue(
            AppLockRules.shouldLockOnResume(true, LockTimeout.ONE_MINUTE, 1_000L, 61_000L)
        )
    }

    @Test fun lock_fiveMinutesWaitsFiveMinutes() {
        assertFalse(
            AppLockRules.shouldLockOnResume(true, LockTimeout.FIVE_MINUTES, 0L, 299_999L)
        )
        assertTrue(
            AppLockRules.shouldLockOnResume(true, LockTimeout.FIVE_MINUTES, 0L, 300_000L)
        )
    }

    @Test fun lock_neverOptionOnlyLocksOnColdStart() {
        assertFalse(
            AppLockRules.shouldLockOnResume(true, LockTimeout.NEVER, 0L, 99_999_999L)
        )
    }

    @Test fun lock_timeoutParsingFallsBackToImmediate() {
        assertEquals(LockTimeout.IMMEDIATE, LockTimeout.fromName(null))
        assertEquals(LockTimeout.IMMEDIATE, LockTimeout.fromName("nonsense"))
        assertEquals(LockTimeout.FIVE_MINUTES, LockTimeout.fromName("five_minutes"))
        assertEquals(LockTimeout.NEVER, LockTimeout.fromName(" Never "))
    }

    @Test fun lock_timedColdStartHonoursShortAbsence() {
        // "After 1 minute": closing the app and reopening it 20 s later stays
        // unlocked; reopening after the minute has passed asks for the PIN.
        assertFalse(AppLockRules.lockedOnLaunch(true, true, LockTimeout.ONE_MINUTE, 1_000L, 21_000L))
        assertTrue(AppLockRules.lockedOnLaunch(true, true, LockTimeout.ONE_MINUTE, 1_000L, 61_000L))
        assertFalse(AppLockRules.lockedOnLaunch(true, true, LockTimeout.FIVE_MINUTES, 1_000L, 200_000L))
        assertTrue(AppLockRules.lockedOnLaunch(true, true, LockTimeout.FIVE_MINUTES, 1_000L, 301_000L))
    }

    @Test fun lock_timedColdStartLocksWhenThereIsNoLastActiveTime() {
        assertTrue(AppLockRules.lockedOnLaunch(true, true, LockTimeout.ONE_MINUTE, null, 5_000L))
        assertTrue(AppLockRules.lockedOnLaunch(true, true, LockTimeout.FIVE_MINUTES, null, 5_000L))
    }

    @Test fun lock_immediateAndColdStartOnlyAlwaysLockOnLaunch() {
        assertTrue(AppLockRules.lockedOnLaunch(true, true, LockTimeout.IMMEDIATE, 1_000L, 2_000L))
        assertTrue(AppLockRules.lockedOnLaunch(true, true, LockTimeout.NEVER, 1_000L, 2_000L))
        assertFalse(AppLockRules.lockedOnLaunch(false, true, LockTimeout.IMMEDIATE, 1_000L, 2_000L))
        assertFalse(AppLockRules.lockedOnLaunch(true, false, LockTimeout.IMMEDIATE, 1_000L, 2_000L))
    }

    @Test fun lock_hostActivityCanShowBiometricPrompt() {
        // BiometricPrompt needs a FragmentActivity; with plain ComponentActivity
        // "Use fingerprint or phone screen lock" only said "Use your PIN to unlock."
        val source = listOf(
            "src/main/java/ph/jiln/attendance/MainActivity.kt",
            "app/src/main/java/ph/jiln/attendance/MainActivity.kt"
        ).map { File(it) }.firstOrNull { it.exists() }?.readText() ?: return
        assertTrue(
            "MainActivity must extend FragmentActivity for BiometricPrompt",
            source.contains("class MainActivity : FragmentActivity()")
        )
    }

    // ---------- Privacy mode ----------

    @Test fun privacy_masksAllButLastFourDigits() {
        assertEquals("•••• 4567", PrivacyMask.phone("+63 917 123 4567"))
        assertEquals("•••• 1234", PrivacyMask.phone("0912-1234"))
    }

    @Test fun privacy_hidesShortOrEmptyNumbersEntirely() {
        assertEquals("", PrivacyMask.phone("   "))
        assertEquals("••••", PrivacyMask.phone("12345"))
    }

    @Test fun privacy_hidesNotes() {
        assertEquals("", PrivacyMask.note("  "))
        assertEquals("••••••", PrivacyMask.note("Praying for the family"))
    }

    // ---------- Backup password UX ----------

    @Test fun password_shortIsTooShort() {
        assertEquals(PasswordStrength.TOO_SHORT, PasswordStrengthRules.of("ab12"))
        assertFalse(PasswordStrength.TOO_SHORT.isStrong)
    }

    @Test fun password_digitsOnlyIsWeak() {
        assertEquals(PasswordStrength.WEAK, PasswordStrengthRules.of("48192037516"))
    }

    @Test fun password_commonWordsLosePoints() {
        val common = PasswordStrengthRules.of("password123")
        assertFalse(common.isStrong)
    }

    @Test fun password_longPassphraseIsStrong() {
        val phrase = PassphraseGenerator.generate(words = 5, random = Random(3))
        assertTrue(
            "five-word passphrase should rate GOOD or STRONG, got ${PasswordStrengthRules.of(phrase)}",
            PasswordStrengthRules.of(phrase).isStrong
        )
    }

    @Test fun password_fourWordPassphraseIsAtLeastGood() {
        // 4 words is the shortest passphrase the generator offers.
        val phrase = PassphraseGenerator.generate(words = 4, random = Random(5))
        assertTrue(PasswordStrengthRules.of(phrase).isStrong)
    }

    @Test fun password_plainWordWithOneDigitStaysWeak() {
        assertFalse(PasswordStrengthRules.of("gardenlight9").isStrong)
    }

    @Test fun password_mixedWithLengthIsStrong() {
        assertEquals(PasswordStrength.STRONG, PasswordStrengthRules.of("Harbor-Sheep-Silver-Quiet"))
    }

    // ---------- Passphrase generator ----------

    @Test fun passphrase_fourWordsDashSeparated() {
        val phrase = PassphraseGenerator.generate(words = 4, random = Random(1))
        val words = phrase.split('-')
        assertEquals(4, words.size)
        assertTrue(words.all { it in PassphraseGenerator.WORDS })
    }

    @Test fun passphrase_minimumOneWordAndCustomSeparator() {
        val phrase = PassphraseGenerator.generate(words = 0, separator = " ", random = Random(2))
        assertEquals(1, phrase.split(' ').size)
    }

    @Test fun passphrase_wordListIsLowercaseAndDistinct() {
        val words = PassphraseGenerator.WORDS
        assertTrue(words.size >= 100)
        assertTrue(words.all { it.isNotBlank() && it == it.lowercase() })
        assertEquals(words.size, words.distinct().size)
    }

    // ---------- Shipped permission set ----------

    @Test fun permissions_onlyCameraIsRequired() {
        assertTrue(AppPermissions.isAllowed(AppPermissions.CAMERA))
        assertTrue(AppPermissions.isAllowed(AppPermissions.USE_BIOMETRIC))
        assertTrue(AppPermissions.isAllowed(AppPermissions.POST_NOTIFICATIONS))
        assertFalse(AppPermissions.isAllowed(AppPermissions.INTERNET))
        assertFalse(AppPermissions.isAllowed(AppPermissions.ACCESS_NETWORK_STATE))
        assertFalse(AppPermissions.isAllowed("android.permission.READ_CONTACTS"))
    }

    @Test fun permissions_networkIsForbidden() {
        assertTrue(AppPermissions.FORBIDDEN.contains(AppPermissions.INTERNET))
        assertTrue(AppPermissions.FORBIDDEN.contains(AppPermissions.ACCESS_NETWORK_STATE))
        assertFalse(AppPermissions.FORBIDDEN.any { it == AppPermissions.CAMERA })
    }

    @Test fun manifest_neverAddsNetworkAndDeclaresCamera() {
        val manifest = listOf(
            "src/main/AndroidManifest.xml",
            "app/src/main/AndroidManifest.xml"
        ).map { File(it) }.firstOrNull { it.exists() }?.readText() ?: return
        assertTrue(manifest.contains(AppPermissions.CAMERA))
        // INTERNET / ACCESS_NETWORK_STATE may only appear as tools:node="remove".
        for (permission in AppPermissions.FORBIDDEN) {
            val declarations = Regex(
                "<uses-permission[^>]*android:name=\"${Regex.escape(permission)}\"[^>]*>",
                RegexOption.DOT_MATCHES_ALL
            ).findAll(manifest).toList()
            assertTrue(
                "$permission must not be declared as a permission the app keeps",
                declarations.all { it.value.contains("tools:node=\"remove\"") }
            )
        }
    }
}
