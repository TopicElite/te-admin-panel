package de.topicelite.admin_panel.discord.entities

import de.topicelite.admin_panel.discord.enums.ModalFieldStyle
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.FetchType
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import jakarta.persistence.JoinColumn
import jakarta.persistence.ManyToOne
import jakarta.persistence.Transient
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import jakarta.persistence.GenerationType
import org.hibernate.Length

/**
 * Feld im Ticket-Formular einer Kategorie. Welche Spalten für welchen [style] gelten, steht an
 * [ModalFieldStyle]; Discord-Umsetzung und Grenzen in `TicketModalForm`.
 */
@Entity
data class TicketModalField(
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "category_id")
    var category: TicketCategory,
    var label: String,
    var placeholder: String = "",
    var required: Boolean = true,
    @JdbcTypeCode(SqlTypes.VARCHAR)
    var style: ModalFieldStyle = ModalFieldStyle.SHORT,
    var sortOrder: Int = 0,
    /** Beschreibung unter dem Label (≤ 100 Zeichen) — beim Infotext dessen Inhalt (≤ 1000). */
    @Column(length = 1000, nullable = false)
    var description: String = "",
    /** Antwortmöglichkeiten, eine je Zeile: `Text` oder `Text|Beschreibung`. */
    @Column(length = Length.LONG32, nullable = false)
    var options: String = "",
    /** Mindestanzahl (Auswahl/Dateien) — gilt nur bei Pflichtfeldern, sonst ist 0 erlaubt. */
    @Column(nullable = false)
    var minValues: Int = 1,
    @Column(nullable = false)
    var maxValues: Int = 1,
    /** Erlaubte Dateitypen beim Upload, kommagetrennt (`image`, `video`, `audio` oder Endungen wie `pdf`); leer = alle. */
    @Column(nullable = false)
    var fileTypes: String = "",
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null
) {
    /** Zahl der Antwortmöglichkeiten (für die Tabelle im Panel); keine Spalte. */
    @get:Transient
    val optionCount: Int
        get() = options.lines().count { it.isNotBlank() }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is TicketModalField) return false
        if (id == null) return false
        return id == other.id
    }

    override fun hashCode(): Int {
        return id?.hashCode() ?: 0
    }
}
