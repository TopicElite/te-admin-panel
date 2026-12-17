package de.topicelite.admin_panel.twitch.services

import de.topicelite.admin_panel.time.SystemTime
import com.github.twitch4j.helix.domain.Stream
import java.time.LocalDateTime

/** Snapshot of a running stream. `null` means offline, which drives the state machine in [TwitchNotifyService]. */
data class TwitchStreamSnapshot(
    val title: String,
    val gameName: String,
    val viewerCount: Int,
    val thumbnailUrl: String,
    val startedAt: LocalDateTime?,
) {
    companion object {
        fun from(stream: Stream): TwitchStreamSnapshot = TwitchStreamSnapshot(
            title = stream.title.orEmpty(),
            gameName = stream.gameName.orEmpty(),
            viewerCount = stream.viewerCount,
            // Twitch returns the preview as a template with {width}/{height} placeholders.
            thumbnailUrl = stream.getThumbnailUrl(1280, 720).orEmpty(),
            startedAt = stream.startedAtInstant.let(SystemTime::fromInstant),
        )
    }
}
