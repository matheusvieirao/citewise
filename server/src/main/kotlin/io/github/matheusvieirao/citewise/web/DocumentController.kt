package io.github.matheusvieirao.citewise.web

import io.github.matheusvieirao.citewise.contract.DocumentReviewResponse
import io.github.matheusvieirao.citewise.contract.DocumentSubmissionRequest
import io.github.matheusvieirao.citewise.openapi.OpenApiExamples
import io.github.matheusvieirao.citewise.review.DocumentReviewService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.media.Content
import io.swagger.v3.oas.annotations.media.ExampleObject
import io.swagger.v3.oas.annotations.media.Schema
import io.swagger.v3.oas.annotations.responses.ApiResponse
import io.swagger.v3.oas.annotations.responses.ApiResponses
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/v1/documents")
@Tag(name = "Documents", description = "Submit documents for deterministic review.")
class DocumentController(
    private val reviews: DocumentReviewService,
) {

    @PostMapping(consumes = [MediaType.APPLICATION_JSON_VALUE], produces = [MediaType.APPLICATION_JSON_VALUE])
    @Operation(
        summary = "Submit a document for review",
        description = "Validates the request envelope and runs the deterministic rules for the synchronous WEB channel. " +
            "The response contains the findings and severity counts. Nothing is persisted in Stage 2.",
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
                                      ]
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
}
