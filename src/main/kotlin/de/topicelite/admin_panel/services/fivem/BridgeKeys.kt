package de.topicelite.admin_panel.services.fivem

import java.security.SecureRandom

/**
 * New bridge keys for "Generate key" on the server page: 32 bytes from [SecureRandom] as 64 hex digits,
 * so the value fits `set te_bridge_key "…"` without any quoting. Panel and te_bridge use the text itself
 * as HMAC key ([BridgeSignature]), the format only has to be easy to copy.
 */
object BridgeKeys {
    private const val BYTES = 32
    private val random = SecureRandom()

    fun generate(): String = ByteArray(BYTES).also(random::nextBytes).joinToString("") { "%02x".format(it) }
}
