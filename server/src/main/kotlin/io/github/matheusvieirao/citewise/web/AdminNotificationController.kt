package io.github.matheusvieirao.citewise.web

import io.github.matheusvieirao.citewise.contract.CreateSubscriptionRequest
import io.github.matheusvieirao.citewise.contract.RecipientGroupRequest
import io.github.matheusvieirao.citewise.contract.RecipientGroupResponse
import io.github.matheusvieirao.citewise.contract.SubscriptionResponse
import io.github.matheusvieirao.citewise.contract.UpdateSubscriptionRequest
import io.github.matheusvieirao.citewise.notifications.NotificationSubscriptionAdminService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/v1/admin")
@Tag(
    name = "Admin — notifications",
    description = "Manage recipient groups and rule subscriptions. Requires the ADMIN realm role.",
)
class AdminNotificationController(
    private val notifications: NotificationSubscriptionAdminService,
) {
    @GetMapping("/recipient-groups", produces = [MediaType.APPLICATION_JSON_VALUE])
    @Operation(summary = "List recipient groups")
    fun listGroups(): List<RecipientGroupResponse> = notifications.listGroups()

    @PostMapping(
        "/recipient-groups",
        consumes = [MediaType.APPLICATION_JSON_VALUE],
        produces = [MediaType.APPLICATION_JSON_VALUE],
    )
    @Operation(summary = "Create a recipient group")
    fun createGroup(@Valid @RequestBody request: RecipientGroupRequest): ResponseEntity<RecipientGroupResponse> =
        ResponseEntity.status(HttpStatus.CREATED).body(notifications.createGroup(request))

    @PutMapping(
        "/recipient-groups/{id}",
        consumes = [MediaType.APPLICATION_JSON_VALUE],
        produces = [MediaType.APPLICATION_JSON_VALUE],
    )
    @Operation(summary = "Update a recipient group name or e-mail address")
    fun updateGroup(
        @PathVariable id: Long,
        @Valid @RequestBody request: RecipientGroupRequest,
    ): RecipientGroupResponse = notifications.updateGroup(id, request)

    @GetMapping("/subscriptions", produces = [MediaType.APPLICATION_JSON_VALUE])
    @Operation(summary = "List subscriptions with their trigger/visible flags")
    fun listSubscriptions(): List<SubscriptionResponse> = notifications.listSubscriptions()

    @PostMapping(
        "/subscriptions",
        consumes = [MediaType.APPLICATION_JSON_VALUE],
        produces = [MediaType.APPLICATION_JSON_VALUE],
    )
    @Operation(summary = "Subscribe a recipient group to one rule code")
    fun createSubscription(
        @Valid @RequestBody request: CreateSubscriptionRequest,
    ): ResponseEntity<SubscriptionResponse> =
        ResponseEntity.status(HttpStatus.CREATED).body(notifications.createSubscription(request))

    @PutMapping(
        "/subscriptions/{id}",
        consumes = [MediaType.APPLICATION_JSON_VALUE],
        produces = [MediaType.APPLICATION_JSON_VALUE],
    )
    @Operation(summary = "Change the trigger and visible flags of a subscription")
    fun updateSubscription(
        @PathVariable id: Long,
        @Valid @RequestBody request: UpdateSubscriptionRequest,
    ): SubscriptionResponse = notifications.updateSubscription(id, request)

    @DeleteMapping("/subscriptions/{id}")
    @Operation(summary = "Remove a subscription")
    fun deleteSubscription(@PathVariable id: Long): ResponseEntity<Void> {
        notifications.deleteSubscription(id)
        return ResponseEntity.noContent().build()
    }
}
