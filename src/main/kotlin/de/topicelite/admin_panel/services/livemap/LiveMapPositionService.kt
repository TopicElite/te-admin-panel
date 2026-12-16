package de.topicelite.admin_panel.services.livemap

import de.topicelite.admin_panel.models.PlayerPosition
import org.springframework.stereotype.Component
import java.util.concurrent.ConcurrentHashMap

/** FiveM sends `discord:123…`; `null` when there is no usable ID. */
internal fun PlayerPosition.discordIdLong(): Long? = discordId?.removePrefix("discord:")?.toLongOrNull()

@Component
class LiveMapPositionService {

    private val positions = ConcurrentHashMap<Long, PlayerPosition>()

    /** Replaces the snapshot: whoever is missing from [batch] leaves the map at once, there is no timeout. */
    fun updateAll(batch: List<PlayerPosition>) {
        val current = batch.mapNotNull { position -> position.discordIdLong()?.let { discordId -> discordId to position } }.toMap()
        positions.keys.retainAll(current.keys)
        positions.putAll(current)
    }

    fun getAll(): Collection<PlayerPosition> = positions.values
}
