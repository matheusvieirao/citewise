package io.github.matheusvieirao.citewise.web

import io.github.matheusvieirao.citewise.batch.DeadLetterService
import io.github.matheusvieirao.citewise.contract.DeadLetterResponse
import io.github.matheusvieirao.citewise.contract.DiscardDeadLetterRequest
import io.github.matheusvieirao.citewise.contract.PageResponse
import io.github.matheusvieirao.citewise.contract.ReprocessDeadLettersRequest
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import org.springframework.http.MediaType
import org.springframework.validation.annotation.Validated
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/v1/admin/dead-letters")
@Tag(name = "Admin — dead letters", description = "Inspect and resolve failed BATCH jobs. Requires the ADMIN realm role.")
@Validated
class AdminDeadLetterController(
    private val deadLetters: DeadLetterService,
) {
    @GetMapping(produces = [MediaType.APPLICATION_JSON_VALUE])
    @Operation(summary = "List dead letters, newest first")
    fun list(
        @RequestParam(defaultValue = "0")
        @Min(value = 0, message = "page must be greater than or equal to zero")
        page: Int,
        @RequestParam(defaultValue = "20")
        @Min(value = 1, message = "size must be at least 1")
        @Max(value = 100, message = "size must be at most 100")
        size: Int,
    ): PageResponse<DeadLetterResponse> = deadLetters.list(page, size)

    @PostMapping("/{id}/reprocess", produces = [MediaType.APPLICATION_JSON_VALUE])
    @Operation(summary = "Reset one open dead letter's job and source for reprocessing")
    fun reprocess(@PathVariable id: Long): DeadLetterResponse = deadLetters.reprocess(id)

    @PostMapping("/reprocess", consumes = [MediaType.APPLICATION_JSON_VALUE], produces = [MediaType.APPLICATION_JSON_VALUE])
    @Operation(summary = "Reset one or more open dead letters atomically for reprocessing")
    fun reprocessMany(@Valid @RequestBody request: ReprocessDeadLettersRequest): List<DeadLetterResponse> =
        deadLetters.reprocessMany(request.ids)

    @PostMapping("/{id}/discard", consumes = [MediaType.APPLICATION_JSON_VALUE], produces = [MediaType.APPLICATION_JSON_VALUE])
    @Operation(summary = "Discard an open dead letter with a reason and wipe its encrypted source")
    fun discard(
        @PathVariable id: Long,
        @Valid @RequestBody request: DiscardDeadLetterRequest,
    ): DeadLetterResponse = deadLetters.discard(id, request.reason)
}
