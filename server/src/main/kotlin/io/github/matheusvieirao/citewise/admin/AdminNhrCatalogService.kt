package io.github.matheusvieirao.citewise.admin

import io.github.matheusvieirao.citewise.catalog.ClauseRef
import io.github.matheusvieirao.citewise.catalog.ClauseStatus
import io.github.matheusvieirao.citewise.catalog.NhrClauseEntity
import io.github.matheusvieirao.citewise.catalog.NhrClauseRepository
import io.github.matheusvieirao.citewise.contract.CreateNhrClauseRequest
import io.github.matheusvieirao.citewise.contract.NhrClauseRefDto
import io.github.matheusvieirao.citewise.contract.NhrClauseResponse
import io.github.matheusvieirao.citewise.contract.RulebookStatus
import io.github.matheusvieirao.citewise.contract.UpdateNhrClauseRequest
import io.github.matheusvieirao.citewise.error.AdminValidationException
import io.github.matheusvieirao.citewise.error.FieldViolation
import io.github.matheusvieirao.citewise.error.ResourceConflictException
import io.github.matheusvieirao.citewise.error.ResourceNotFoundException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.Locale

@Service
class AdminNhrCatalogService(
    private val clauses: NhrClauseRepository,
) {

    @Transactional(readOnly = true)
    fun list(): List<NhrClauseResponse> = sortedResponses(clauses.findAll())

    @Transactional(readOnly = true)
    fun get(id: Long): NhrClauseResponse {
        val all = clauses.findAll()
        return sortedResponses(all).firstOrNull { it.id == id }
            ?: throw ResourceNotFoundException("NHR clause $id was not found.")
    }

    @Transactional
    fun create(request: CreateNhrClauseRequest): NhrClauseResponse {
        val normalizedItem = request.item?.uppercase(Locale.ROOT)
        val ref = ClauseRef(
            article = request.article,
            paragraph = request.paragraph,
            item = normalizedItem,
        )
        val all = clauses.findAll()
        if (all.any { it.toRef() == ref }) {
            throw ResourceConflictException("NHR clause ${ref.canonical()} already exists.")
        }
        val replacement = resolveReplacement(request.status, request.replacedBy, all, current = null)
        val saved = clauses.saveAndFlush(
            NhrClauseEntity(
                article = ref.article,
                paragraph = ref.paragraph,
                item = ref.item,
                status = request.status.toDomain(),
                replacedById = replacement?.id,
            ),
        )
        return get(requireNotNull(saved.id))
    }

    @Transactional
    fun update(id: Long, request: UpdateNhrClauseRequest): NhrClauseResponse {
        val all = clauses.findAll()
        val current = all.firstOrNull { it.id == id }
            ?: throw ResourceNotFoundException("NHR clause $id was not found.")
        val replacement = resolveReplacement(request.status, request.replacedBy, all, current)
        if (request.status == RulebookStatus.REPEALED && all.any { it.replacedById == id && it.id != id }) {
            throw ResourceConflictException(
                "Clause ${current.toRef().canonical()} is still the replacement for another clause.",
            )
        }
        current.status = request.status.toDomain()
        current.replacedById = replacement?.id
        clauses.saveAndFlush(current)
        return get(id)
    }

    private fun resolveReplacement(
        status: RulebookStatus,
        replacementRef: NhrClauseRefDto?,
        all: List<NhrClauseEntity>,
        current: NhrClauseEntity?,
    ): NhrClauseEntity? {
        if (status == RulebookStatus.ACTIVE) {
            if (replacementRef != null) {
                throw AdminValidationException(
                    listOf(FieldViolation("replacedBy", "replacedBy must be omitted for an ACTIVE clause.")),
                )
            }
            return null
        }
        if (replacementRef == null) {
            throw AdminValidationException(
                listOf(FieldViolation("replacedBy", "replacedBy is required for a REPEALED clause.")),
            )
        }
        val targetRef = replacementRef.toClauseRef()
        if (current != null && current.id == all.firstOrNull { it.toRef() == targetRef }?.id) {
            throw AdminValidationException(
                listOf(FieldViolation("replacedBy", "A clause cannot replace itself.")),
            )
        }
        val target = all.firstOrNull { it.toRef() == targetRef }
            ?: throw AdminValidationException(
                listOf(FieldViolation("replacedBy", "The replacement clause does not exist.")),
            )
        if (target.status != ClauseStatus.ACTIVE) {
            throw AdminValidationException(
                listOf(FieldViolation("replacedBy", "The replacement clause must be ACTIVE.")),
            )
        }
        return target
    }

    private fun sortedResponses(rows: List<NhrClauseEntity>): List<NhrClauseResponse> {
        val refsById = rows.associate { row -> requireNotNull(row.id) to row.toRef() }
        return rows.sortedWith(
            compareBy<NhrClauseEntity>(
                { it.article },
                { it.paragraph ?: Int.MAX_VALUE },
                { it.item ?: "" },
            ),
        ).map { row ->
            NhrClauseResponse(
                id = requireNotNull(row.id),
                article = row.article,
                paragraph = row.paragraph,
                item = row.item,
                status = row.status.toDto(),
                replacedBy = row.replacedById?.let { refsById.getValue(it).toDto() },
            )
        }
    }

    private fun NhrClauseRefDto.toClauseRef(): ClauseRef =
        ClauseRef(article = article, paragraph = paragraph, item = item?.uppercase(Locale.ROOT))

    private fun ClauseRef.toDto(): NhrClauseRefDto =
        NhrClauseRefDto(article = article, paragraph = paragraph, item = item)

    private fun RulebookStatus.toDomain(): ClauseStatus = ClauseStatus.valueOf(name)

    private fun ClauseStatus.toDto(): RulebookStatus = RulebookStatus.valueOf(name)
}
