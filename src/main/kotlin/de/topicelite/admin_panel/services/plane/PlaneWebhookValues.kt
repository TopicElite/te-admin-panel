package de.topicelite.admin_panel.services.plane

/** `old_value`/`new_value` eines Plane-Webhooks kommen als Text, Zahl, UUID oder Liste. */
internal object PlaneWebhookValues {

    private const val UUID_LENGTH = 36
    private const val UUID_DASHES = 4

    fun strings(value: Any?): List<String> = when (value) {
        null -> emptyList()
        is Collection<*> -> value.mapNotNull { it?.toString()?.takeIf(String::isNotBlank) }
        else -> value.toString().takeIf(String::isNotBlank)?.let { listOf(it) } ?: emptyList()
    }

    fun first(value: Any?): String = strings(value).firstOrNull().orEmpty()

    fun looksLikeUuid(value: String): Boolean =
        value.length == UUID_LENGTH && value.count { it == '-' } == UUID_DASHES
}
