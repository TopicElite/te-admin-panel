package de.topicelite.admin_panel.enums

enum class DeployRequestStatus {
    PENDING,
    TRANSFERRING,
    TRANSFER_FAILED,
    DEPLOYED,
    PUBLISHED,
    ROLLING_BACK,
    ROLLED_BACK,
    ROLLBACK_FAILED
}
