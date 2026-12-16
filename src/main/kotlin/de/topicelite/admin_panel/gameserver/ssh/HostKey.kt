package de.topicelite.admin_panel.gameserver.ssh

import java.io.Serializable
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.Base64

/**
 * Public host key of an SSH server, as it stands in `known_hosts` after the host name.
 * Serializable because a scan hands the keys back as flash attribute (JDBC session).
 */
data class HostKey(val type: String, val base64: String) : Serializable {

    /** Same notation as `ssh-keygen -lf`, so it can be compared on the server. */
    val fingerprint: String
        get() {
            val digest = MessageDigest.getInstance("SHA-256").digest(Base64.getDecoder().decode(base64))
            return "SHA256:" + Base64.getEncoder().withoutPadding().encodeToString(digest)
        }

    override fun toString(): String = "$type $base64"

    companion object {
        private val TYPE = Regex("^[a-z0-9][a-z0-9@.-]{2,63}$")

        /** Stored form: one `type base64` per line. Invalid lines are rejected as a whole. */
        fun parseStored(text: String?): List<HostKey> =
            text.orEmpty().lineSequence().map { it.trim() }.filter { it.isNotEmpty() }
                .map { parse(it) ?: throw IllegalArgumentException("Ungültiger Host-Key: ${it.take(60)}") }
                .distinct().toList()

        /** Output of `ssh-keyscan`: `host type base64`, comments start with `#`. */
        fun parseKeyscan(output: String): List<HostKey> =
            output.lineSequence().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }
                .mapNotNull { parse(it.substringAfter(' ')) }
                .distinct().sortedBy { it.type }.toList()

        fun format(keys: List<HostKey>): String = keys.joinToString("\n")

        private fun parse(line: String): HostKey? {
            val parts = line.split(' ', '\t').filter { it.isNotEmpty() }
            if (parts.size < 2 || !TYPE.matches(parts[0])) return null
            return HostKey(parts[0], parts[1]).takeIf { it.isConsistent() }
        }
    }

    /** The key blob starts with its own type; a mismatch means the line was cut or altered. */
    private fun isConsistent(): Boolean {
        val blob = runCatching { ByteBuffer.wrap(Base64.getDecoder().decode(base64)) }.getOrNull() ?: return false
        if (blob.remaining() < Int.SIZE_BYTES) return false
        val length = blob.int
        if (length !in 1..blob.remaining()) return false
        return ByteArray(length).also { blob.get(it) }.toString(Charsets.US_ASCII) == type
    }
}
