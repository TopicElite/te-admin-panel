package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.discord.gateway.RoleBindingPurpose
import de.topicelite.admin_panel.discord.gateway.RoleBindingsChangedEvent
import jakarta.annotation.PreDestroy
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import org.springframework.transaction.event.TransactionalEventListener
import java.util.concurrent.Executors

/** Re-reads the roles stored per user after a binding changed on the settings page, off the request thread. */
@Component
class RoleBindingResync(
    private val discordGateway: DiscordGateway,
    private val roleService: RoleService,
) {
    private val log = LoggerFactory.getLogger(RoleBindingResync::class.java)
    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "role-binding-resync").apply { isDaemon = true }
    }

    @TransactionalEventListener(fallbackExecution = true)
    fun onRoleBindingsChanged(event: RoleBindingsChangedEvent) {
        val mirrored = event.purposes intersect RoleBindingPurpose.MIRRORED
        if (mirrored.isEmpty() || !discordGateway.isReady()) return
        executor.execute {
            runCatching { roleService.resyncAfterBindingChange(mirrored) }
                .onFailure { log.error("Role sync after changed binding failed", it) }
        }
    }

    @PreDestroy
    fun shutdown() {
        executor.shutdownNow()
    }
}
