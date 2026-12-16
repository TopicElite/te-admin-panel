package de.topicelite.admin_panel.discord.entities

import jakarta.persistence.CascadeType
import jakarta.persistence.Column
import jakarta.persistence.ElementCollection
import jakarta.persistence.Entity
import jakarta.persistence.FetchType
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import jakarta.persistence.OneToMany
import de.topicelite.admin_panel.enums.TicketRatingMode
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import jakarta.persistence.GenerationType
import org.hibernate.Length

@Entity
data class TicketCategory(
    var label: String,
    var emoji: String = "",
    var name: String,
    var discordCategoryId: Long,
    @Column(length = Length.LONG32)
    var openingMessage: String = "",
    var sortOrder: Int = 0,
    var pingRoleId: Long = 0L,
    var hidden: Boolean = false,
    @Column(length = 1024)
    var thumbnailUrl: String = "",
    @Column(length = 1024)
    var imageUrl: String = "",
    /** Support-Bewertung nach dem Schließen. */
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 16)
    var ratingMode: TicketRatingMode = TicketRatingMode.OFF,
    /**
     * Plane-Projekt (Kürzel eines Projekts mit „Aufgaben“ in den Plane-Zuordnungen) für „An Plane übergeben“. Leer = kein
     * Knopf an der Eröffnungsnachricht, nur `/ticket plane` mit Pflichtwahl.
     */
    @Column(length = 40)
    var planeProjectKey: String = "",
    @ElementCollection(fetch = FetchType.EAGER)
    var permittedRoleIds: MutableSet<Long> = mutableSetOf(),
    @OneToMany(mappedBy = "category", cascade = [CascadeType.ALL], orphanRemoval = true, fetch = FetchType.EAGER)
    var modalFields: MutableList<TicketModalField> = mutableListOf(),
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is TicketCategory) return false
        if (id == null) return false
        return id == other.id
    }

    override fun hashCode(): Int {
        return id?.hashCode() ?: 0
    }
}
