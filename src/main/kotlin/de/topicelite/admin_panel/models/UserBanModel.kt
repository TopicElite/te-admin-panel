package de.topicelite.admin_panel.models

import java.time.LocalDateTime

data class UserBanModel(
    var reason: String? = "",
    var sendInfoToUser: Boolean = false,
)
