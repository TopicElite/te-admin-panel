package de.topicelite.admin_panel.models

data class UserWarnModel(
    var reason: String? = null,
    var verbal: Boolean = false,
    var sendInfoToUser: Boolean = false,
)
