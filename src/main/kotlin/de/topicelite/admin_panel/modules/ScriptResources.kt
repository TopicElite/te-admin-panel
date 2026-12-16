package de.topicelite.admin_panel.modules

import de.topicelite.admin_panel.gameserver.PrimaryServer
import de.topicelite.admin_panel.gameserver.RunningResources
import org.springframework.stereotype.Component

/** Whether the resource of a script module runs on the main server, as te_bridge last reported it. */
enum class ResourceState { RUNNING, NOT_RUNNING, UNKNOWN }

/**
 * Resource detection for script modules ([PanelModule.script]). te_bridge reports the started resources of its
 * server (`te_bridge/server/status/running.lua`: in the health answer and after every start/stop through the event queue),
 * the panel keeps them in `game_server.resources` ([RunningResources]). A new report changes the server and thereby
 * [PrimaryServer], so this reads the current list without a cache of its own.
 *
 * Pages of `jobs`/`world` show a notice card instead of data while their resource is not [ResourceState.RUNNING];
 * [ResourceState.UNKNOWN] = no main server or no report yet (older bridge, server never reached).
 * Bean `scriptResources` for the templates.
 */
@Component("scriptResources")
class ScriptResources(private val primary: PrimaryServer) {

    /** State of the resource of module [moduleKey]; a module without a resource counts as running. */
    fun state(moduleKey: String): ResourceState {
        val resource = ModuleRegistry.find(moduleKey)?.script ?: return ResourceState.RUNNING
        return stateOf(resource)
    }

    fun stateOf(resource: String): ResourceState {
        val server = primary.get() ?: return ResourceState.UNKNOWN
        val running = RunningResources.read(server.resources) ?: return ResourceState.UNKNOWN
        return if (running.any { it.name == resource }) ResourceState.RUNNING else ResourceState.NOT_RUNNING
    }

    /** Name of the resource of module [moduleKey], for the notice. */
    fun resourceOf(moduleKey: String): String? = ModuleRegistry.find(moduleKey)?.script
}
