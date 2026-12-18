package io.github.matheusvieirao.citewise.web

import io.github.matheusvieirao.citewise.admin.AdminNhrCatalogService
import io.github.matheusvieirao.citewise.contract.CreateNhrClauseRequest
import io.github.matheusvieirao.citewise.contract.NhrClauseResponse
import io.github.matheusvieirao.citewise.contract.UpdateNhrClauseRequest
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/v1/admin/nhr-clauses")
@Tag(name = "Admin — NHR catalog", description = "Manage the fictional rulebook catalog. Authorization arrives in Stage 4.")
class AdminNhrCatalogController(
    private val catalog: AdminNhrCatalogService,
) {
    @GetMapping(produces = [MediaType.APPLICATION_JSON_VALUE])
    @Operation(summary = "List NHR clauses")
    fun list(): List<NhrClauseResponse> = catalog.list()

    @GetMapping("/{id}", produces = [MediaType.APPLICATION_JSON_VALUE])
    @Operation(summary = "Get an NHR clause")
    fun get(@PathVariable id: Long): NhrClauseResponse = catalog.get(id)

    @PostMapping(consumes = [MediaType.APPLICATION_JSON_VALUE], produces = [MediaType.APPLICATION_JSON_VALUE])
    @Operation(summary = "Create an NHR clause")
    fun create(@Valid @RequestBody request: CreateNhrClauseRequest): ResponseEntity<NhrClauseResponse> =
        ResponseEntity.status(HttpStatus.CREATED).body(catalog.create(request))

    @PutMapping("/{id}", consumes = [MediaType.APPLICATION_JSON_VALUE], produces = [MediaType.APPLICATION_JSON_VALUE])
    @Operation(summary = "Update an NHR clause status and replacement")
    fun update(
        @PathVariable id: Long,
        @Valid @RequestBody request: UpdateNhrClauseRequest,
    ): NhrClauseResponse = catalog.update(id, request)
}
