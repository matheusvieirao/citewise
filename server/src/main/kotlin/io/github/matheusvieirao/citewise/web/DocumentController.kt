package io.github.matheusvieirao.citewise.web

import io.github.matheusvieirao.citewise.contract.DocumentReviewResponse
import io.github.matheusvieirao.citewise.contract.DocumentSubmissionRequest
import io.github.matheusvieirao.citewise.error.DocumentAnalysisNotAvailableException
import io.github.matheusvieirao.citewise.openapi.OpenApiExamples
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.media.Content
import io.swagger.v3.oas.annotations.media.ExampleObject
import io.swagger.v3.oas.annotations.media.Schema
import io.swagger.v3.oas.annotations.responses.ApiResponse
import io.swagger.v3.oas.annotations.responses.ApiResponses
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.springframework.http.MediaType
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/v1/documents")
@Tag(name = "Documents", description = "Submit documents for deterministic review.")
class DocumentController {

    @PostMapping(consumes = [MediaType.APPLICATION_JSON_VALUE], produces = [MediaType.APPLICATION_JSON_VALUE])
    @Operation(
        summary = "Submit a document for review",
        description = "Validates the request envelope for the synchronous WEB channel. " +
            "The Stage 1 skeleton does not analyse documents yet; it returns 501 until the rules and parser are added.",
    )
    @ApiResponses(
        ApiResponse(
            responseCode = "201",
            description = "Review completed. This response body is the planned contract; analysis arrives in Stage 2.",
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
                                      "start": 239,
                                      "end": 253,
                                      "excerpt": "... paragraph 3, item II",
                                      "message": "The citation is missing its article.",
                                      "suggestions": ["NHR Art. 12, paragraph 3, item II"]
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
        ApiResponse(
            responseCode = "501",
            description = "Document analysis is not available yet in the Stage 1 skeleton.",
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
                                  "text": "HEADER\nProperty: Northwind Residences - Maple Court\nResident: [RESIDENT NAME]\nNotice date: 2026-03-14\nReporting period: 2026-03-01 to 2026-03-31\n\nBODY\nThis notice concerns the fictional apartment at Maple Court. The resident should contact the management office about the fictional inspection.\n\nSIGNATURES\nNorthwind Residences - Maple Court\n2026-03-14",
                                  "metadata": {
                                    "propertyName": "Northwind Residences - Maple Court",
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
    ): DocumentReviewResponse {
        throw DocumentAnalysisNotAvailableException()
    }
}
