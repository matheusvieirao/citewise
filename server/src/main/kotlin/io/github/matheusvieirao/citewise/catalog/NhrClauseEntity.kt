package io.github.matheusvieirao.citewise.catalog

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table

@Entity
@Table(name = "nhr_clauses")
class NhrClauseEntity(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
    @Column(name = "article", nullable = false)
    var article: Int = 0,
    @Column(name = "paragraph")
    var paragraph: Int? = null,
    @Column(name = "item", length = 8)
    var item: String? = null,
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 16)
    var status: ClauseStatus = ClauseStatus.ACTIVE,
    @Column(name = "replaced_by_id")
    var replacedById: Long? = null,
) {
    fun toRef(): ClauseRef = ClauseRef(article = article)
        .copy(paragraph = paragraph, item = item)
}
