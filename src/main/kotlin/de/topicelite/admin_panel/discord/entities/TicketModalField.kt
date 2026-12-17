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
 * Field in the ticket form of a category. Which columns apply to which [style] is documented on [ModalFieldStyle];
 * Discord rendering and limits are in `TicketModalForm`.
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
    /** Description below the label (≤ 100 characters); for an info text its content (≤ 1000). */
    @Column(length = 1000, nullable = false)
    var description: String = "",
    /** Options, one per line: `Text` or `Text|Description`. */
    @Column(length = Length.LONG32, nullable = false)
    var options: String = "",
    /** Minimum count (selection, files); applies only to required fields, otherwise 0 is allowed. */
    @Column(nullable = false)
    var minValues: Int = 1,
    @Column(nullable = false)
    var maxValues: Int = 1,
    /**
     * Allowed file types for uploads, comma-separated (`image`, `video`, `audio` or extensions such as `pdf`);
     * empty = all.
     */
    @Column(nullable = false)
    var fileTypes: String = "",
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null
) {
    /** Number of options (for the table in the panel); not a column. */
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
