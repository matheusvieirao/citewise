package io.github.matheusvieirao.citewise.contract

import jakarta.validation.constraints.Email
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Positive
import jakarta.validation.constraints.Size

data class RecipientGroupRequest(
    @field:NotBlank(message = "name must not be blank")
    @field:Size(max = 120, message = "name must contain at most 120 characters")
    val name: String,
    @field:NotBlank(message = "emailAddress must not be blank")
    @field:Email(message = "emailAddress must be a valid e-mail address")
    @field:Size(max = 254, message = "emailAddress must contain at most 254 characters")
    val emailAddress: String,
)

data class RecipientGroupResponse(
    val id: Long,
    val name: String,
    val emailAddress: String,
)

data class CreateSubscriptionRequest(
    @field:Positive(message = "recipientGroupId must be positive")
    val recipientGroupId: Long,
    @field:NotBlank(message = "ruleCode must not be blank")
    val ruleCode: String,
    val trigger: Boolean,
    val visible: Boolean,
)

data class UpdateSubscriptionRequest(
    val trigger: Boolean,
    val visible: Boolean,
)

data class SubscriptionResponse(
    val id: Long,
    val recipientGroupId: Long,
    val recipientGroupName: String,
    val ruleCode: String,
    val trigger: Boolean,
    val visible: Boolean,
)
