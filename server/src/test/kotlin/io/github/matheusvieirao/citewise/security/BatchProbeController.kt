package io.github.matheusvieirao.citewise.security

import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RestController

/**
 * Test-only stand-in for the BATCH machine route that arrives in Stage 5. It
 * lets Stage 4 prove that scope-only tokens pass this prefix while user-role
 * tokens do not. It is never component-scanned in production.
 */
@RestController
class BatchProbeController {
    @PostMapping("/api/v1/batch/probe")
    fun probe(): ResponseEntity<Map<String, String>> =
        ResponseEntity.status(HttpStatus.ACCEPTED).body(mapOf("status" to "batch-probe"))
}
