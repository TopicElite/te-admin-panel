package de.topicelite.admin_panel.services.txadmin

import com.fasterxml.jackson.databind.ObjectMapper
import de.topicelite.admin_panel.gameschema.CharacterId
import de.topicelite.admin_panel.gameschema.GameCharacterRepository
import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.repositories.FiveMUserRepository
import de.topicelite.admin_panel.services.txadmin.TxAdminService.OnlinePlayer
import de.topicelite.admin_panel.services.txadmin.TxAdminService.OnlinePlayerRow
import de.topicelite.admin_panel.services.txadmin.TxAdminService.PlayerList
import org.slf4j.LoggerFactory
import org.springframework.http.client.JdkClientHttpRequestFactory
import org.springframework.web.client.RestClient
import java.net.http.HttpClient
import java.time.Duration

/**
 * Players on a server for the confirmation dialog and the list under "Control". For the own server from
 * the panel's online list, otherwise from the FXServer's `players.json`. Not a bean; [TxAdminService]
 * builds it.
 */
internal class TxAdminPlayers(
    private val fiveMUserRepository: FiveMUserRepository,
    private val characters: GameCharacterRepository,
    private val mapper: ObjectMapper,
) {
    private companion object {
        val CONNECT_TIMEOUT: Duration = Duration.ofSeconds(3)
        val READ_TIMEOUT: Duration = Duration.ofSeconds(5)
        const val ANONYMOUS_NAME = "Player"
        const val SOURCE_PANEL = "panel"
        const val SOURCE_FXSERVER = "fxserver"
    }

    private val logger = LoggerFactory.getLogger(TxAdminService::class.java)

    /** Only for `players.json`: short timeouts, the list is only a decision aid in the dialog. */
    private val restClient = RestClient.builder()
        .requestFactory(
            JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT).build())
                .apply { setReadTimeout(READ_TIMEOUT) }
        )
        .build()

    /**
     * `players.json` is **anonymised**: the count is right, but every entry reads
     * `{"id": 0, "name": "Player"}`. Then only the count is available.
     *
     * Errors are swallowed: the list is a decision aid in the confirmation dialog, no reason to fail it.
     */
    fun onlinePlayers(server: GameServer): PlayerList {
        if (server.primaryServer) {
            val players = fiveMUserRepository.findByActiveIdIsNotNull()
                .map { OnlinePlayer(id = it.activeId?.toIntOrNull() ?: 0, name = it.activeName ?: "?") }
                .sortedBy { it.id }
            return PlayerList(players, players.size, namesHidden = false, source = SOURCE_PANEL)
        }
        val raw = fxServerPlayers(server)
        val anonymized = raw.isNotEmpty() && raw.all { it.id == 0 && it.name == ANONYMOUS_NAME }
        return PlayerList(if (anonymized) emptyList() else raw, raw.size, anonymized, SOURCE_FXSERVER)
    }

    /**
     * Online players of the **own** server with their active character; only for it does the panel have the
     * data (`fivem_users.active_*`, kept by te_staff). Character names come from the game database in **one**
     * query (schema mapping); if it is unreachable, only the identifier remains.
     */
    fun onlinePlayerRows(): List<OnlinePlayerRow> {
        val online = fiveMUserRepository.findByActiveIdIsNotNull()
        val chars = online.mapNotNull { it.activeChar }.distinct()
        val names = characters.findAll(chars.mapNotNull(CharacterId::parse)).orEmpty()
            .associate { it.id.value to "${it.firstName} ${it.lastName}".trim() }
        return online.map {
            OnlinePlayerRow(
                id = it.activeId?.toIntOrNull() ?: 0,
                playerName = it.activeName ?: "",
                username = it.user.username,
                discordId = it.user.discordIdLong.toString(),
                charIdentifier = it.activeChar,
                charName = it.activeChar?.let { c -> names[c]?.ifBlank { null } },
            )
        }.sortedBy { it.id }
    }

    private fun fxServerPlayers(server: GameServer): List<OnlinePlayer> {
        val fxServerUrl = server.fxServerUrl ?: return emptyList()
        return try {
            val body = restClient.get()
                .uri("$fxServerUrl/players.json")
                .retrieve()
                .body(String::class.java) ?: return emptyList()
            mapper.readValue(body, Array<OnlinePlayer>::class.java).toList()
        } catch (e: Exception) {
            logger.warn("Player list of {} not available: {}", server.name, e.message)
            emptyList()
        }
    }
}
