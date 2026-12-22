package sk.vasek.http

import org.junit.Assert.*
import org.junit.Test

class HttpTransportTest {
    @Test fun forbiddenHeadersStripped() {
        assertTrue(HttpClient.isForbiddenHeader("authority"))
        assertTrue(HttpClient.isForbiddenHeader("Host"))
        assertTrue(HttpClient.isForbiddenHeader("Content-Length"))
        assertTrue(HttpClient.isForbiddenHeader("Accept-Encoding"))
        assertFalse(HttpClient.isForbiddenHeader("User-Agent"))
        assertFalse(HttpClient.isForbiddenHeader("x-api-key"))
        assertFalse(HttpClient.isForbiddenHeader("Cookie"))
    }
}
