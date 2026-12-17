package de.topicelite.admin_panel.services.update

import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.gameserver.GameServerService
import de.topicelite.admin_panel.gameserver.ResourceUpdates
import de.topicelite.admin_panel.gameserver.RunningResources
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.modules.BelongsToModule
import de.topicelite.admin_panel.settings.SettingCategory
import de.topicelite.admin_panel.settings.SettingKey
import de.topicelite.admin_panel.settings.SettingType
import de.topicelite.admin_panel.settings.SettingsService
import org.springframework.stereotype.Service
import java.security.MessageDigest

/**
 * One line of the dashboard's update card: a newer release of a resource running on a game server, as te_bridge
 * reported it. [needsBridge] = the te_bridge version the new release needs, only when the running one is older.
 */
data class ResourceUpdateLine(
    val serverKey: String,
    val serverName: String,
    val name: String,
    val running: String,
    val latest: String,
    val url: String?,
    val needsBridge: String?,
)

/** The resource lines of the update card with the fingerprint the "hide" button sends back. */
data class ResourceUpdateCard(val lines: List<ResourceUpdateLine>, val fingerprint: String)

/**
 * Newer releases of the resources on the game servers (te_bridge asks GitHub itself and reports them in its health
 * answer, `ResourceUpdates`); the panel makes no request of its own for them. Shown to owners and admins on the
 * dashboard, independent of the panel's own update check: the bridge has its own switch. Hiding works per set of
 * lines: a new version or another server brings the card back.
 */
@Service
@BelongsToModule("panel")
class ResourceUpdateNotices(
    private val servers: GameServerService,
    private val settings: SettingsService,
) {
    fun card(webUser: WebUser): ResourceUpdateCard? {
        if (!webUser.administrator) return null
        val lines = lines(servers.all())
        if (lines.isEmpty()) return null
        val fingerprint = fingerprint(lines)
        if (settings.find(DISMISSED) == fingerprint) return null
        return ResourceUpdateCard(lines, fingerprint)
    }

    /** Hides the lines until they change. Only the fingerprint of the lines currently shown counts. */
    fun dismiss(fingerprint: String, actor: String): Boolean {
        val lines = lines(servers.all())
        if (lines.isEmpty() || fingerprint != fingerprint(lines)) return false
        settings.update(DISMISSED, fingerprint, actor)
        return true
    }

    companion object {
        private const val FINGERPRINT_LENGTH = 16
        private val HEX = Regex("^[0-9a-f]{$FINGERPRINT_LENGTH}$")

        /** Fingerprint of the hidden lines. Stored like [UpdateCheckService.DISMISSED], not in the register. */
        val DISMISSED = SettingKey(
            key = "update-check.dismissed-resources",
            type = SettingType.Text,
            default = null,
            category = SettingCategory.OPERATIONS,
            validate = { if (HEX.matches(it)) null else UiMessage("setting.rule.fingerprint") },
        )

        /** Lines of all servers, in server order; a stored update that is not newer than the running version is left out. */
        fun lines(all: List<GameServer>): List<ResourceUpdateLine> = all.flatMap { server ->
            // a pre-release of te_bridge (1.1.0-SNAPSHOT, 1.1.0-rc.1) counts as its release number against te_bridge_min,
            // as te_bridge itself judges it (TE.bridgeMeets)
            val bridge = RunningResources.read(server.resources)?.firstOrNull { it.name == BRIDGE }?.version
                ?.let(SemanticVersion::parse)?.copy(preRelease = emptyList())
            ResourceUpdates.read(server.resourceUpdates).orEmpty().mapNotNull { update ->
                val running = SemanticVersion.parse(update.running)
                val latest = SemanticVersion.parse(update.latest) ?: return@mapNotNull null
                if (running != null && latest <= running) return@mapNotNull null
                val needs = SemanticVersion.parse(update.bridgeMin)?.takeIf { bridge != null && it > bridge }
                ResourceUpdateLine(server.key, server.name, update.name, update.running, latest.toString(), update.url, needs?.toString())
            }
        }

        fun fingerprint(lines: List<ResourceUpdateLine>): String {
            val text = lines.map { "${it.serverKey}/${it.name}@${it.latest}" }.sorted().joinToString("\n")
            val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
            return digest.joinToString("") { "%02x".format(it) }.take(FINGERPRINT_LENGTH)
        }

        private const val BRIDGE = "te_bridge"
    }
}
