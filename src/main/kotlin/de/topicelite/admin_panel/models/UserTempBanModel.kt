package de.topicelite.admin_panel.models

import de.topicelite.admin_panel.time.utcNow
import java.time.LocalDateTime

data class UserTempBanModel(
    var reason: String? = "",
    var endTimeStamp: LocalDateTime? = utcNow(),
    var sendInfoToUser: Boolean = false,
)
