package de.topicelite.admin_panel.services.settings

import de.topicelite.admin_panel.gameserver.GameServerConnections
import de.topicelite.admin_panel.gameserver.PrimaryServer
import org.springframework.stereotype.Service

/** Connection to te_bridge of the main server: where the panel sends to, and the key it signs with. */
data class FiveMApiSettings(val apiKey: String, val bridgeUrl: String) {
    override fun toString(): String = "FiveMApiSettings($bridgeUrl)"
}

/**
 * Bridge of the main server (`GameServer.bridgeUrl`, `bridgeKeyCipher`). Incoming requests are checked
 * against the key of the sending server in `FiveMApiKeyFilterService`.
 */
@Service
class FiveMApiSettingsService(
    private val primary: PrimaryServer,
    private val connections: GameServerConnections,
) {
    fun getEffectiveConfig(): FiveMApiSettings {
        val bridge = primary.get()?.let(connections::bridge)
        return FiveMApiSettings(bridge?.key.orEmpty(), bridge?.url.orEmpty())
    }
}
