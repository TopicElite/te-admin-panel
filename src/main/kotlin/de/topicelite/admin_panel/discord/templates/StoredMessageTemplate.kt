package de.topicelite.admin_panel.discord.templates

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.Id
import jakarta.persistence.IdClass
import jakarta.persistence.Table
import org.hibernate.Length
import org.springframework.data.jpa.repository.JpaRepository
import java.io.Serializable
import java.time.LocalDateTime

/**
 * Changed template of one [TemplateKind] in one language; a kind without row in a language uses the default
 * of that language. Key = [kind] + [language] (changeset 141).
 */
@Entity
@Table(name = "discord_message_template")
@IdClass(StoredMessageTemplate.Key::class)
class StoredMessageTemplate(
    /** [TemplateKind.name]; a name no longer in the register is ignored. */
    @Id
    @Column(length = 64)
    var kind: String = "",
    /** [de.topicelite.admin_panel.i18n.PanelLanguage.tag]; a tag no longer known is ignored. */
    @Id
    @Column(length = 10)
    var language: String = "",
    @Column(length = 256)
    var authorName: String? = null,
    @Column(length = 256)
    var title: String? = null,
    @Column(length = Length.LONG32)
    var description: String? = null,
    @Column(nullable = false, length = 7)
    var color: String = MessageTemplate.DEFAULT_COLOR,
    @Column(length = 512)
    var thumbnailUrl: String? = null,
    @Column(length = 512)
    var imageUrl: String? = null,
    @Column(length = 512)
    var footerText: String? = null,
    @Column(nullable = false)
    var footerTimestamp: Boolean = true,
    var updatedAt: LocalDateTime? = null,
    @Column(length = 255)
    var updatedBy: String? = null,
) {
    /** Primary key of [StoredMessageTemplate]. */
    data class Key(var kind: String = "", var language: String = "") : Serializable

    fun toTemplate(): MessageTemplate = MessageTemplate(
        authorName = authorName.orEmpty(),
        title = title.orEmpty(),
        description = description.orEmpty(),
        color = color,
        thumbnailUrl = thumbnailUrl.orEmpty(),
        imageUrl = imageUrl.orEmpty(),
        footerText = footerText.orEmpty(),
        footerTimestamp = footerTimestamp,
    )

    fun apply(template: MessageTemplate) {
        authorName = template.authorName
        title = template.title
        description = template.description
        color = template.color.lowercase()
        thumbnailUrl = template.thumbnailUrl.trim()
        imageUrl = template.imageUrl.trim()
        footerText = template.footerText
        footerTimestamp = template.footerTimestamp
    }

    override fun equals(other: Any?): Boolean = other is StoredMessageTemplate && other.kind == kind && other.language == language
    override fun hashCode(): Int = 31 * kind.hashCode() + language.hashCode()
}

interface StoredMessageTemplateRepository : JpaRepository<StoredMessageTemplate, StoredMessageTemplate.Key>
