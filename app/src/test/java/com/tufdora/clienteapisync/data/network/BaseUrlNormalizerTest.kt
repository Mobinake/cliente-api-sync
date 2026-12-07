package com.tufdora.clienteapisync.data.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BaseUrlNormalizerTest {

    @Test
    fun `normalizes valid http url without trailing slash`() {
        assertEquals(
            "http://10.0.2.2:8000/",
            BaseUrlNormalizer.normalize("  http://10.0.2.2:8000  "),
        )
    }

    @Test
    fun `keeps trailing slash on https url with path`() {
        assertEquals(
            "https://api.example.com/v1/",
            BaseUrlNormalizer.normalize("https://api.example.com/v1"),
        )
        assertEquals(
            "https://api.example.com/v1/",
            BaseUrlNormalizer.normalize("https://api.example.com/v1/"),
        )
    }

    @Test
    fun `rejects blank, non-http schemes, queries and fragments`() {
        assertNull(BaseUrlNormalizer.normalize("   "))
        assertNull(BaseUrlNormalizer.normalize("10.0.2.2:8000"))
        assertNull(BaseUrlNormalizer.normalize("ftp://10.0.2.2:8000"))
        assertNull(BaseUrlNormalizer.normalize("http://10.0.2.2:8000/?debug=1"))
        assertNull(BaseUrlNormalizer.normalize("http://10.0.2.2:8000/#sec"))
    }
}
