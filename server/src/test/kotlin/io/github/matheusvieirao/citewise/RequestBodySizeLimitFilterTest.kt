package io.github.matheusvieirao.citewise

import io.github.matheusvieirao.citewise.config.HttpProperties
import io.github.matheusvieirao.citewise.error.RequestBodyTooLargeException
import io.github.matheusvieirao.citewise.http.RequestBodySizeLimitFilter
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import jakarta.servlet.http.HttpServletRequestWrapper
import jakarta.servlet.http.HttpServletRequest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.mock.web.MockFilterChain
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.web.servlet.HandlerExceptionResolver

class RequestBodySizeLimitFilterTest {

    @Test
    fun `filter rejects a body over the limit when Content-Length is absent`() {
        val resolver = mockk<HandlerExceptionResolver>()
        val exception = slot<Exception>()
        every { resolver.resolveException(any(), any(), null, capture(exception)) } returns null
        val filter = RequestBodySizeLimitFilter(HttpProperties(maxRequestBytes = 4), resolver)
        val base = MockHttpServletRequest("POST", "/api/v1/documents").apply {
            contentType = "application/json"
            setContent("12345".toByteArray())
        }
        val requestWithoutLength = object : HttpServletRequestWrapper(base) {
            override fun getContentLength(): Int = -1
            override fun getContentLengthLong(): Long = -1
        }
        val chain = MockFilterChain()

        filter.doFilter(requestWithoutLength, MockHttpServletResponse(), chain)

        assertNotNull(exception.captured)
        assertTrue(exception.captured is RequestBodyTooLargeException)
        assertNull(chain.request)
    }

    @Test
    fun `filter passes a body at the limit downstream and exposes it again`() {
        val resolver = mockk<HandlerExceptionResolver>()
        val filter = RequestBodySizeLimitFilter(HttpProperties(maxRequestBytes = 4), resolver)
        val request = MockHttpServletRequest("POST", "/api/v1/documents").apply {
            contentType = "application/json"
            setContent("1234".toByteArray())
        }
        val chain = MockFilterChain()
        val response = MockHttpServletResponse()

        filter.doFilter(request, response, chain)

        val forwarded = chain.request as HttpServletRequest
        assertEquals("1234", forwarded.inputStream.readAllBytes().decodeToString())
        assertEquals(4, forwarded.contentLength)
        assertFalse(response.isCommitted)
        verify(exactly = 0) { resolver.resolveException(any(), any(), null, any()) }
    }
}
