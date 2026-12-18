package io.github.matheusvieirao.citewise.web

import io.github.matheusvieirao.citewise.contract.DocumentReviewResponse
import io.github.matheusvieirao.citewise.contract.DocumentSubmissionRequest
import io.github.matheusvieirao.citewise.contract.ApplySuggestionRequest
import io.github.matheusvieirao.citewise.contract.FindingResponse
import io.github.matheusvieirao.citewise.contract.PageResponse
import io.github.matheusvieirao.citewise.openapi.OpenApiExamples
import io.github.matheusvieirao.citewise.review.DocumentFindingResolutionService
import io.github.matheusvieirao.citewise.review.DocumentReviewService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.media.Content
import io.swagger.v3.oas.annotations.media.ExampleObject
import io.swagger.v3.oas.annotations.media.Schema
import io.swagger.v3.oas.annotations.responses.ApiResponse
import io.swagger.v3.oas.annotations.responses.ApiResponses
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import org.springframework.validation.annotation.Validated
import java.util.UUID

@RestController
@RequestMapping("/api/v1/documents")
@Tag(
    name = "Documents",
    description = "Submit and read documents for deterministic review. Requires the ANALYST or ADMIN realm role.",
)
@Validated
class DocumentController(
    private val reviews: DocumentReviewService,
    private val resolutions: DocumentFindingResolutionService,
) {

    @PostMapping(consumes = [MediaType.APPLICATION_JSON_VALUE], produces = [MediaType.APPLICATION_JSON_VALUE])
    @Operation(
        summary = "Submit a document for review",
        description = "Validates the request envelope and runs the deterministic rules for the synchronous WEB channel. " +
            "Persists review metadata, the source SHA-256 digest, and findings; the source text is not stored at rest.",
    )
    @ApiResponses(
        ApiResponse(
            responseCode = "201",
            description = "Review completed.",
            content = [
                Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = Schema(implementation = DocumentReviewResponse::class),
                    examples = [
                        ExampleObject(
                            name = "completed-review",
                            summary = "Illustrative completed review with one finding",
                            value = """
                                {
                                  "id": "8fc72b56-57cf-4a5d-a8c2-1fa863f0f9a8",
                                  "documentType": "RESIDENT_NOTICE",
                                  "status": "COMPLETED",
                                  "submittedAt": "2026-03-14T10:15:30Z",
                                  "completedAt": "2026-03-14T10:15:30.087Z",
                                  "findings": [
                                    {
                                      "id": 42,
                                      "code": "CITATION_INCOMPLETE",
                                      "severity": "WARNING",
                                      "start": 277,
                                      "end": 288,
                                      "excerpt": "§3, item II",
                                      "message": "The citation §3, item II is missing its article.",
                                      "suggestions": [
                                        "NHR Art. 12, §3, item II",
                                        "NHR Art. 20, §3, item II",
                                        "NHR Art. 25, §3, item II"
                                      ],
                                      "resolution": "OPEN"
                                    }
                                  ],
                                  "severityCounts": {"error": 0, "warning": 1, "info": 0}
                                }
                            """,
                        ),
                    ],
                ),
            ],
        ),
        ApiResponse(
            responseCode = "400",
            description = "Validation failed or the request body is malformed.",
            content = [
                Content(
                    mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    examples = [
                        ExampleObject(
                            name = "validation-failed",
                            value = OpenApiExamples.VALIDATION_PROBLEM,
                        ),
                    ],
                ),
            ],
        ),
        ApiResponse(
            responseCode = "413",
            description = "The request body exceeds the configured size limit.",
            content = [
                Content(
                    mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    examples = [
                        ExampleObject(
                            name = "request-too-large",
                            value = OpenApiExamples.REQUEST_TOO_LARGE_PROBLEM,
                        ),
                    ],
                ),
            ],
        ),
        ApiResponse(
            responseCode = "415",
            description = "The request Content-Type is not application/json.",
            content = [Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE)],
        ),
    )
    fun submit(
        @Valid
        @RequestBody
        @io.swagger.v3.oas.annotations.parameters.RequestBody(
            description = "A fictional document plus optional request metadata.",
            required = true,
            content = [
                Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = Schema(implementation = DocumentSubmissionRequest::class),
                    examples = [
                        ExampleObject(
                            name = "resident-notice",
                            summary = "Fictional Northwind Residences notice",
                            value = """
                                {
                                  "documentType": "RESIDENT_NOTICE",
                                  "text": "HEADER\nProperty: Northwind Residences - Pine Terrace\nReporting Period: 2026-03-01 to 2026-03-31\nDocument Date: 2026-03-14\nRecipient: Jordan Example\nUnit: C-301\nNotice Type: Inspection Notice\n\nBODY\nThis fictional notice explains an inspection and refers to NHR Art. 30, §1. See §3, item II.\n\nSIGNATURES\nProperty: Northwind Residences - Pine Terrace\nReporting Period: 2026-03-01 to 2026-03-31",
                                  "metadata": {
                                    "propertyName": "Northwind Residences - Pine Terrace",
                                    "reportingPeriod": {
                                      "start": "2026-03-01",
                                      "end": "2026-03-31"
                                    }
                                  }
                                }
                            """,
                        ),
                    ],
                ),
            ],
        )
        request: DocumentSubmissionRequest,
    ): ResponseEntity<DocumentReviewResponse> =
        ResponseEntity.status(HttpStatus.CREATED).body(reviews.review(request))

    @GetMapping(produces = [MediaType.APPLICATION_JSON_VALUE])
    @Operation(
        summary = "List persisted reviews",
        description = "Returns newest submissions first. Page size is capped at 100.",
    )
    fun list(
        @RequestParam(defaultValue = "0")
        @Min(value = 0, message = "page must be greater than or equal to zero")
        page: Int,
        @RequestParam(defaultValue = "20")
        @Min(value = 1, message = "size must be at least 1")
        @Max(value = 100, message = "size must be at most 100")
        size: Int,
    ): PageResponse<DocumentReviewResponse> = reviews.list(page, size)

    @GetMapping("/{id}", produces = [MediaType.APPLICATION_JSON_VALUE])
    @Operation(summary = "Get one persisted review")
    @ApiResponses(
        ApiResponse(responseCode = "200", description = "Review found."),
        ApiResponse(responseCode = "404", description = "No review exists with this identifier."),
    )
    fun get(@PathVariable id: UUID): DocumentReviewResponse = reviews.findById(id)

    @PostMapping("/{documentId}/findings/{findingId}/ignore", produces = [MediaType.APPLICATION_JSON_VALUE])
    @Operation(
        summary = "Record a finding as ignored",
        description = "Stores the analyst subject and timestamp that ignored this finding. Repeated ignore is idempotent; " +
            "an already applied finding cannot be ignored.",
    )
    @ApiResponses(
        ApiResponse(responseCode = "200", description = "Finding is ignored, including an idempotent repeat."),
        ApiResponse(responseCode = "404", description = "The document or finding does not exist."),
        ApiResponse(responseCode = "409", description = "The finding was already applied."),
    )
    fun ignoreFinding(
        @PathVariable documentId: UUID,
        @PathVariable findingId: Long,
        @AuthenticationPrincipal jwt: Jwt,
    ): FindingResponse = resolutions.ignore(documentId, findingId, subjectOf(jwt))

    @PostMapping(
        "/{documentId}/findings/{findingId}/apply",
        consumes = [MediaType.APPLICATION_JSON_VALUE],
        produces = [MediaType.APPLICATION_JSON_VALUE],
    )
    @Operation(
        summary = "Record a finding as resolved by one of its suggestions",
        description = "Stores the selected suggestion text, analyst subject, and timestamp for the finding. " +
            "Applying the same suggestion again is idempotent; a conflicting decision is 409.",
    )
    @ApiResponses(
        ApiResponse(responseCode = "200", description = "Finding is marked applied with the chosen suggestion."),
        ApiResponse(responseCode = "400", description = "suggestionIndex is negative or outside this finding's suggestions."),
        ApiResponse(responseCode = "404", description = "The document or finding does not exist."),
        ApiResponse(responseCode = "409", description = "The finding is ignored or already applied with another suggestion."),
    )
    fun applySuggestion(
        @PathVariable documentId: UUID,
        @PathVariable findingId: Long,
        @Valid @RequestBody request: ApplySuggestionRequest,
        @AuthenticationPrincipal jwt: Jwt,
    ): FindingResponse = resolutions.applySuggestion(documentId, findingId, request.suggestionIndex, subjectOf(jwt))

    private fun subjectOf(jwt: Jwt): String =
        requireNotNull(jwt.subject) { "The authenticated JWT must have a subject." }
}
