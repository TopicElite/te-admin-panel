package de.topicelite.admin_panel.scriptmodules.garages

import de.topicelite.admin_panel.services.devserver.DevRestartTarget
import org.springframework.stereotype.Component

/** "Restart script" on `/fivem/garages`: garages are only read at resource start; the fleet needs no restart. */
@Component
class GarageRestartTarget : DevRestartTarget {
    override val target = "garages"
    override val resource = "te_garage"
    override val origin = "/fivem/garages"
}
