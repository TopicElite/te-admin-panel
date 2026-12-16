package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.enums.TemplateType
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import jakarta.persistence.GenerationType
import org.hibernate.Length

@Entity
data class Template(
    var type: TemplateType = TemplateType.EVERYWHERE,
    var title: String = "",
    var description: String = "",
    @Column(length = Length.LONG32)
    var message: String = "",
    @Column(name = "sort_order")
    var order: Long = 0,
    var active: Boolean = true,
    var tempBanDuration: Long? = null,
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null
)
