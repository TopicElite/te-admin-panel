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
 * Spieler auf einem Server für den Bestätigungs-Dialog und die Liste unter „Steuerung“. Für den
 * eigenen Server aus der Online-Liste des Panels, sonst aus `players.json` des FXServers. Kein Bean,
 * der [TxAdminService] baut ihn.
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

    /** Nur für `players.json` — kurze Timeouts, die Liste ist eine Entscheidungshilfe im Dialog. */
    private val restClient = RestClient.builder()
        .requestFactory(
            JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT).build())
                .apply { setReadTimeout(READ_TIMEOUT) }
        )
        .build()

    /**
     * ⚠️ `players.json` ist **anonymisiert**: Die Anzahl stimmt, aber jeder Eintrag heißt
     * `{"id": 0, "name": "Player"}`. Dann gibt es nur die Anzahl.
     *
     * Fehler werden geschluckt: Die Liste ist eine Entscheidungshilfe im Bestätigungs-Dialog,
     * kein Grund, den ganzen Dialog scheitern zu lassen.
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
     * Online-Spieler des **eigenen** Servers mit gespieltem Charakter — nur für ihn hat das Panel die
     * Daten (`fivem_users.active_*`, gepflegt von te_staff). Die Charakternamen kommen in **einer**
     * Abfrage aus der Game-DB (Schema-Zuordnung); ist die nicht erreichbar, bleibt nur der Identifier.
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
