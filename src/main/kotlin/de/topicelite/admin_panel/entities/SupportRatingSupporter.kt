package de.topicelite.admin_panel.entities

import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import jakarta.persistence.ManyToOne
import jakarta.persistence.Table
import jakarta.persistence.GenerationType

/**
 * A staff member credited with a [SupportRating]. If several were in the channel, each gets a row and all
 * share the same stars.
 *
 * Deliberately the Discord ID instead of a `WebUser`, so the mapping matches `voice_support_participant`,
 * from which the rows are created.
 */
@Entity
@Table(name = "support_rating_supporter")
data class SupportRatingSupporter(
    @ManyToOne
    var rating: SupportRating? = null,
    var supporterDiscordIdLong: Long = 0,
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is SupportRatingSupporter) return false
        if (id == null) return false
        return id == other.id
    }

    override fun hashCode(): Int = id?.hashCode() ?: 0

    override fun toString(): String = "SupportRatingSupporter(id=$id, supporter=$supporterDiscordIdLong)"
}
