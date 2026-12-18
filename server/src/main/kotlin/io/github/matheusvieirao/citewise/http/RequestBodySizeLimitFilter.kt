package io.github.matheusvieirao.citewise.http

import io.github.matheusvieirao.citewise.config.HttpProperties
import io.github.matheusvieirao.citewise.error.RequestBodyTooLargeException
import jakarta.servlet.FilterChain
import jakarta.servlet.ReadListener
import jakarta.servlet.ServletInputStream
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletRequestWrapper
import jakarta.servlet.http.HttpServletResponse
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.core.Ordered
import org.springframework.core.annotation.Order
import org.springframework.stereotype.Component
import org.springframework.web.servlet.HandlerExceptionResolver
import org.springframework.web.filter.OncePerRequestFilter
import java.io.BufferedReader
import java.io.ByteArrayInputStream
import java.io.InputStreamReader
import java.nio.charset.Charset

/**
 * Reads request bodies up to the configured limit before MVC sees them.
 *
 * Buffering up to the configured maximum lets the application return the same
 * RFC 9457 problem document for both Content-Length requests and chunked
 * requests. The limit is a hard upper bound, not a hint for the controller.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 1)
class RequestBodySizeLimitFilter(
    private val properties: HttpProperties,
    @Qualifier("handlerExceptionResolver")
    private val handlerExceptionResolver: HandlerExceptionResolver,
) : OncePerRequestFilter() {

    override fun doFilterInternal(
        request: HttpServletRequest,
        response: HttpServletResponse,
        filterChain: FilterChain,
    ) {
        val maxBytes = properties.maxRequestBytes
        if (request.contentLengthLong > maxBytes.toLong()) {
            reject(request, response)
            return
        }

        val body = request.inputStream.readNBytes(maxBytes + 1)
        if (body.size > maxBytes) {
            reject(request, response)
            return
        }

        filterChain.doFilter(CachedBodyRequest(request, body), response)
    }

    private fun reject(request: HttpServletRequest, response: HttpServletResponse) {
        handlerExceptionResolver.resolveException(request, response, null, RequestBodyTooLargeException())
    }
}

private class CachedBodyRequest(
    request: HttpServletRequest,
    private val body: ByteArray,
) : HttpServletRequestWrapper(request) {

    override fun getInputStream(): ServletInputStream = ByteArrayServletInputStream(body)

    override fun getReader(): BufferedReader {
        val charset: Charset = characterEncoding?.let { Charset.forName(it) } ?: Charsets.UTF_8
        return BufferedReader(InputStreamReader(ByteArrayInputStream(body), charset))
    }

    override fun getContentLength(): Int = body.size

    override fun getContentLengthLong(): Long = body.size.toLong()
}

private class ByteArrayServletInputStream(bytes: ByteArray) : ServletInputStream() {
    private val input = ByteArrayInputStream(bytes)

    override fun read(): Int = input.read()

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
        input.read(buffer, offset, length)

    override fun isFinished(): Boolean = input.available() == 0

    override fun isReady(): Boolean = true

    override fun setReadListener(readListener: ReadListener?) {
        throw UnsupportedOperationException("Asynchronous request bodies are not supported by this API.")
    }
}
