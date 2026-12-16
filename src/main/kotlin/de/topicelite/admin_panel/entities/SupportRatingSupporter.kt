package de.topicelite.admin_panel.entities

import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import jakarta.persistence.ManyToOne
import jakarta.persistence.Table
import jakarta.persistence.GenerationType

/**
 * Ein Teamler, dem eine [SupportRating] angerechnet wird. Waren mehrere im Kanal, bekommt jeder
 * eine Zeile — alle teilen sich dieselbe Sternezahl.
 *
 * Bewusst die Discord-ID statt eines `WebUser`: so passt die Zuordnung zu
 * `voice_support_participant`, aus dem die Zeilen entstehen.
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
