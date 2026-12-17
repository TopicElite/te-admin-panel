package de.topicelite.admin_panel.discord.entities

import de.topicelite.admin_panel.time.utcNow
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.Id
import jakarta.persistence.Index
import jakarta.persistence.PostLoad
import jakarta.persistence.PostPersist
import jakarta.persistence.Table
import jakarta.persistence.Transient
import org.springframework.data.domain.Persistable
import java.time.LocalDateTime
import org.hibernate.Length

/**
 * Cache of Discord messages so that edit and delete logs can show the content: on update JDA delivers only the new
 * version, on delete only the id.
 *
 * **Natural id:** `messageId` is the Discord snowflake, not generated. Writes are buffered by
 * [de.topicelite.admin_panel.discord.services.DiscordMessageCacheService], whose nightly job enforces the retention
 * (1–30 days). Content shows only in the log channels, never in the panel.
 *
 * **[Persistable]:** with an assigned id Spring Data would treat every row as existing and SELECT before each
 * insert (`merge`). New objects therefore report as new, loaded or saved ones no longer, so edits run as UPDATE.
 */
@Entity
@Table(
    name = "discord_message_cache",
    indexes = [Index(name = "idx_dmc_created_at", columnList = "created_at")],
)
class DiscordCachedMessage(
    @Id
    @Column(name = "message_id")
    var messageId: Long = 0,

    @Column(name = "channel_id")
    var channelId: Long = 0,

    @Column(name = "author_id")
    var authorId: Long = 0,

    @Column(name = "author_name", length = 100)
    var authorName: String = "",

    /** Up to 4000 characters (Nitro limit). */
    @Column(length = Length.LONG32)
    var content: String = "",

    /** One line `filename|url` per attachment; CDN links expire, only the name is logged. */
    @Column(length = Length.LONG32)
    var attachments: String = "",

    /** UTC; basis of the retention period. */
    @Column(name = "created_at")
    var createdAt: LocalDateTime = utcNow(),

    @Column(name = "edited_at")
    var editedAt: LocalDateTime? = null,
) : Persistable<Long> {
    @Transient
    private var isNewEntry: Boolean = true

    override fun getId(): Long = messageId

    override fun isNew(): Boolean = isNewEntry

    @PostLoad
    @PostPersist
    fun markNotNew() {
        isNewEntry = false
    }

    /** Detached copy: lookups never hand out the object from the write buffer. */
    fun copy(): DiscordCachedMessage =
        DiscordCachedMessage(messageId, channelId, authorId, authorName, content, attachments, createdAt, editedAt)

    /** Attachment file names only (the URLs are signed and expire). */
    fun attachmentNames(): List<String> =
        attachments.lines().filter { it.isNotBlank() }.map { it.substringBefore('|') }
}
