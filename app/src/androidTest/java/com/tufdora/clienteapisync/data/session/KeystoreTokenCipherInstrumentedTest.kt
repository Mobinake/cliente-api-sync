package com.tufdora.clienteapisync.data.session

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class KeystoreTokenCipherInstrumentedTest {

    @Test
    fun encryptAndDecryptRoundTrip() {
        val cipher = KeystoreTokenCipher()
        val rawToken = "tok_live_sample_9876543210"

        val encrypted = cipher.encrypt(rawToken)
        assertNotEquals(rawToken, encrypted)

        val decrypted = cipher.decrypt(encrypted)
        assertEquals(rawToken, decrypted)
    }

    @Test
    fun decryptInvalidPayloadReturnsNull() {
        val cipher = KeystoreTokenCipher()
        assertNull(cipher.decrypt("not-valid-base64-!!!"))
        assertNull(cipher.decrypt("AQID"))
    }
}
