package de.topicelite.admin_panel.modules

import de.topicelite.admin_panel.i18n.StoredText
import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.enums.ApiTokenScope
import de.topicelite.admin_panel.settings.AuditKind
import de.topicelite.admin_panel.settings.PanelAuditEntry
import de.topicelite.admin_panel.settings.PanelAuditEntryRepository
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.Id
import jakarta.persistence.Table
import org.springframework.context.ApplicationEventPublisher
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.springframework.util.AntPathMatcher
import java.time.LocalDateTime
import java.util.concurrent.ConcurrentHashMap

/** Stored switch of one module. A missing row means [PanelModule.enabledByDefault]. */
@Entity
@Table(name = "module_state")
class ModuleState(
    @Id
    @Column(name = "module_key", length = 64)
    var key: String = "",
    @Column(nullable = false)
    var enabled: Boolean = true,
    var updatedAt: LocalDateTime = utcNow(),
    var updatedBy: String? = null,
) {
    override fun equals(other: Any?): Boolean = other is ModuleState && other.key == key
    override fun hashCode(): Int = key.hashCode()
}

interface ModuleStateRepository : JpaRepository<ModuleState, String>

/**
 * Published after a module was switched on or off. Listeners resync what cannot ask [ModuleService.isEnabled]
 * on every use: slash commands, the Twitch client, the Grafana log filter, JDA ready callbacks, txAdmin sessions.
 */
data class ModuleToggledEvent(val key: String, val enabled: Boolean)

/**
 * Switch state of the [PanelModules]. Answers "is this module on?" for routes ([isRouteBlocked]),
 * navigation, rights pages ([visiblePermissions]) and API-token scopes ([isScopeAvailable]).
 * Background functions name their module with [BelongsToModule] and are switched through [isEnabledFor].
 */
@Service
class ModuleService(
    private val repository: ModuleStateRepository,
    private val auditRepository: PanelAuditEntryRepository,
    private val events: ApplicationEventPublisher,
) {
    private val matcher = AntPathMatcher()
    @Volatile private var states: Map<String, Boolean>? = null
    private val routeCache = ConcurrentHashMap<String, List<PanelModule>>()

    fun isEnabled(key: String): Boolean {
        val module = ModuleRegistry.find(key) ?: return false
        if (module.core) return true
        return loadStates()[key] ?: module.enabledByDefault
    }

    fun isEnabled(module: PanelModule): Boolean = isEnabled(module.key)

    /** Whether the module of [bean] ([BelongsToModule]) is on; `true` for a bean without one. */
    fun isEnabledFor(bean: Any): Boolean = ModuleOwnership.keyOf(bean)?.let { isEnabled(it) } ?: true

    fun enabledModules(): List<PanelModule> = ModuleRegistry.modules.filter { isEnabled(it) }

    /** Why [module] cannot be switched to the other state right now, or `null` when it can. */
    fun blockReason(module: PanelModule): UiMessage? {
        if (isEnabled(module)) {
            if (module.core) return UiMessage("module.block.core")
            val dependents = ModuleRegistry.dependentsOf(module.key).filter { isEnabled(it) }
            if (dependents.isNotEmpty()) return UiMessage("module.block.needed-by", dependents.map { it.labelMessage })
        } else {
            val missing = module.requires.mapNotNull { ModuleRegistry.find(it) }.filter { !isEnabled(it) }
            if (missing.isNotEmpty()) return UiMessage("module.block.needs-first", missing.map { it.labelMessage })
        }
        return null
    }

    /** Switches [key]; returns the problem for the user or `null` on success. */
    @Transactional
    fun setEnabled(key: String, enabled: Boolean, actor: String): UiMessage? {
        val module = ModuleRegistry.find(key) ?: return UiMessage("module.unknown", key)
        if (isEnabled(module) == enabled) return null
        blockReason(module)?.let { return it }

        val state = repository.findById(key).orElse(null) ?: ModuleState(key = key)
        state.enabled = enabled
        state.updatedAt = utcNow()
        state.updatedBy = actor
        repository.save(state)
        auditRepository.save(
            PanelAuditEntry(
                kind = AuditKind.MODULE, subject = key,
                oldValue = StoredText.onOff(!enabled), newValue = StoredText.onOff(enabled),
                changedBy = actor,
            )
        )
        states = null
        events.publishEvent(ModuleToggledEvent(key, enabled))
        return null
    }

    fun state(key: String): ModuleState? = repository.findById(key).orElse(null)

    /** Has anyone ever switched a module? Without that every module runs with its default. */
    fun anySwitched(): Boolean = repository.count() > 0

    /** true when [path] belongs to at least one switched-off module. */
    fun isRouteBlocked(path: String): Boolean = modulesForPath(path).any { !isEnabled(it) }

    /** Rights with at least one active module — the only ones the rights pages show. */
    fun visiblePermissions(): List<PanelPermission> = ModuleRegistry.permissions.filter { isPermissionVisible(it) }

    fun isPermissionVisible(permission: PanelPermission): Boolean = permission.modules.any { isEnabled(it) }

    /**
     * For templates (`@moduleService.isRightShown('canManageIcRights')`): tabs and buttons that only exist for a
     * right are hidden while none of its modules is on, for owners too. Unknown keys stay shown.
     */
    fun isRightShown(key: String): Boolean = ModuleRegistry.findPermission(key)?.let(::isPermissionVisible) ?: true

    /** A scope can be chosen while the API itself and the scope's module are on. */
    fun isScopeAvailable(scope: ApiTokenScope): Boolean =
        isEnabled(PanelModules.API_TOKENS) && isEnabled(scope.moduleKey)

    private fun modulesForPath(path: String): List<PanelModule> = routeCache.computeIfAbsent(path) { p ->
        ModuleRegistry.modules.filter { module -> module.routes.any { matcher.match(it, p) } }
    }.also { if (routeCache.size > ROUTE_CACHE_LIMIT) routeCache.clear() }

    private fun loadStates(): Map<String, Boolean> =
        states ?: repository.findAll().associate { it.key to it.enabled }.also { states = it }

    private companion object {
        const val ROUTE_CACHE_LIMIT = 5_000
    }
}
