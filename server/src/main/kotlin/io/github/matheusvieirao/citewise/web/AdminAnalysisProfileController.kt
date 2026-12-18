package io.github.matheusvieirao.citewise.web

import io.github.matheusvieirao.citewise.admin.AdminAnalysisProfileService
import io.github.matheusvieirao.citewise.contract.AnalysisProfileResponse
import io.github.matheusvieirao.citewise.contract.UpdateAnalysisProfileRequest
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.springframework.http.MediaType
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/v1/admin/analysis-profiles")
@Tag(name = "Admin — analysis profiles", description = "Inspect and update rule selection. Authorization arrives in Stage 4.")
class AdminAnalysisProfileController(
    private val profiles: AdminAnalysisProfileService,
) {
    @GetMapping(produces = [MediaType.APPLICATION_JSON_VALUE])
    @Operation(summary = "List analysis profiles")
    fun list(): List<AnalysisProfileResponse> = profiles.list()

    @GetMapping("/{id}", produces = [MediaType.APPLICATION_JSON_VALUE])
    @Operation(summary = "Get an analysis profile")
    fun get(@PathVariable id: Long): AnalysisProfileResponse = profiles.get(id)

    @PutMapping("/{id}", consumes = [MediaType.APPLICATION_JSON_VALUE], produces = [MediaType.APPLICATION_JSON_VALUE])
    @Operation(
        summary = "Replace the rules enabled for an analysis profile",
        description = "Replaces the complete enabled-rule set. Each entry may override the rule's default severity.",
    )
    fun update(
        @PathVariable id: Long,
        @Valid @RequestBody request: UpdateAnalysisProfileRequest,
    ): AnalysisProfileResponse = profiles.update(id, request)
}
