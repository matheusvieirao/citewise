package io.github.matheusvieirao.citewise.web

import io.github.matheusvieirao.citewise.batch.BatchSubmissionService
import io.github.matheusvieirao.citewise.contract.DocumentReviewResponse
import io.github.matheusvieirao.citewise.contract.DocumentSubmissionRequest
import io.github.matheusvieirao.citewise.security.batchClientId
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.responses.ApiResponse
import io.swagger.v3.oas.annotations.responses.ApiResponses
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.net.URI
import java.util.UUID

@RestController
@RequestMapping("/api/v1/batch/documents")
@Tag(
    name = "Batch documents",
    description = "Asynchronous machine-channel submission. Requires OAuth2 scope documents:submit.",
)
class BatchDocumentController(
    private val submissions: BatchSubmissionService,
) {
    @PostMapping(consumes = [MediaType.APPLICATION_JSON_VALUE], produces = [MediaType.APPLICATION_JSON_VALUE])
    @Operation(
        summary = "Accept a document for asynchronous analysis",
        description = "Writes the document, its encrypted short-lived source, and a pending job in one transaction. " +
            "Repeating the same Idempotency-Key and request returns the original document's current state without new work.",
    )
    @ApiResponses(
        ApiResponse(responseCode = "202", description = "Accepted or replayed; poll the Location URI."),
        ApiResponse(responseCode = "400", description = "Invalid request or missing Idempotency-Key."),
        ApiResponse(responseCode = "409", description = "The Idempotency-Key was used with a different request."),
    )
    fun submit(
        @Parameter(description = "Client-scoped idempotency key, 1 to 128 characters.", required = true)
        @RequestHeader(name = "Idempotency-Key") idempotencyKey: String,
        @AuthenticationPrincipal jwt: Jwt,
        @Valid @RequestBody request: DocumentSubmissionRequest,
    ): ResponseEntity<DocumentReviewResponse> {
        val result = submissions.submit(jwt.batchClientId(), idempotencyKey, request)
        return ResponseEntity.status(HttpStatus.ACCEPTED)
            .location(URI.create("/api/v1/batch/documents/${result.response.id}"))
            .body(result.response)
    }

    @GetMapping("/{id}", produces = [MediaType.APPLICATION_JSON_VALUE])
    @Operation(summary = "Read a BATCH document status and result")
    @ApiResponses(
        ApiResponse(responseCode = "200", description = "Current status; findings are present once COMPLETED."),
        ApiResponse(responseCode = "404", description = "No BATCH document with this id is visible to this client."),
    )
    fun get(
        @AuthenticationPrincipal jwt: Jwt,
        @PathVariable id: UUID,
    ): DocumentReviewResponse = submissions.findForClient(jwt.batchClientId(), id)
}
