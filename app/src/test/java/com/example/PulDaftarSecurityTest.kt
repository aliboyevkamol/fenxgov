package com.example

import com.example.core.common.SecurityUtils
import com.example.core.common.TokenCrypto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PulDaftarSecurityTest {

    @Test
    fun passwordHashing_supportsSha256AndApi24Sha1Fallback() {
        val salt = SecurityUtils.generateSalt()
        val sha256Hash = SecurityUtils.hashPasswordWithAlgorithm("Str0ngP@ss!", salt, sha1Fallback = false)
        assertFalse(sha256Hash.startsWith("v1sha1:"))
        assertTrue(SecurityUtils.verifyPassword("Str0ngP@ss!", salt, sha256Hash))
        assertFalse(SecurityUtils.verifyPassword("WrongPass!", salt, sha256Hash))

        val sha1Hash = SecurityUtils.hashPasswordWithAlgorithm("Str0ngP@ss!", salt, sha1Fallback = true)
        assertTrue(sha1Hash.startsWith("v1sha1:"))
        assertTrue(SecurityUtils.verifyPassword("Str0ngP@ss!", salt, sha1Hash))
        assertFalse(SecurityUtils.verifyPassword("WrongPass!", salt, sha1Hash))
    }

    @Test
    fun tokenCrypto_rejectsUnprefixedPlaintextAndCorruptCiphertext() {
        // Legacy/unprefixed plaintext must never be accepted as valid encrypted token material.
        assertEquals("", TokenCrypto.decrypt("raw_plaintext_token"))
        // Malformed enc:v1 payload must fail closed to empty string.
        assertEquals("", TokenCrypto.decrypt("enc:v1:!!!not-base64!!!"))
        // Empty input stays empty.
        assertEquals("", TokenCrypto.encrypt(""))
        assertEquals("", TokenCrypto.decrypt(""))
    }

    @Test
    fun tokenCrypto_roundTripsInRobolectricTestHarnessWithExplicitTestPrefix() {
        val stored = TokenCrypto.encrypt("jwt.header.payload.sig")
        assertTrue(stored.startsWith("test-plain:") || stored.startsWith("enc:v1:"))
        assertEquals("jwt.header.payload.sig", TokenCrypto.decrypt(stored))
    }
}
