package de.topicelite.admin_panel.driver

import de.topicelite.admin_panel.discord.templates.MessageTemplate
import de.topicelite.admin_panel.gameserver.GameServerConnectionCheck
import de.topicelite.admin_panel.gameserver.ssh.HostKey
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.settings.CheckResult
import org.junit.jupiter.api.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.ObjectInputStream
import java.io.ObjectOutputStream
import kotlin.test.assertEquals

/**
 * Flash attributes live in the JDBC session, so everything a controller hands to
 * `addFlashAttribute` must survive Java serialization. A value that does not ends in an error page
 * after the redirect (found 02.12.2026: a rejected Discord template save answered with 500).
 */
class FlashAttributesSerializableTest {

    @Test
    fun `a rejected Discord template survives the session`() {
        val template = MessageTemplate(title = "Test {unknown}", description = "Text")
        assertEquals(template, roundTrip(template))
    }

    @Test
    fun `scanned host keys survive the session`() {
        val keys = listOf(HostKey("ssh-ed25519", "AAAAC3NzaC1lZDI1NTE5AAAAIB"))
        assertEquals(keys, roundTrip(ArrayList(keys)))
    }

    @Test
    fun `connection test results survive the session`() {
        val nested = UiMessage("integration.check.item-images.folder.ox.missing", "web/images", "Live", UiMessage("integration.check.item-images.folder.ox.none-found"))
        val checks = arrayListOf(CheckResult(UiMessage("integration.check.item-images.test-image"), true, UiMessage("integration.check.item-images.test-image.ok", "water.png", 12L)))
        assertEquals(checks, roundTrip(checks))
        assertEquals(nested, roundTrip(nested))
        val serverChecks = arrayListOf(GameServerConnectionCheck.Check(UiMessage("server.check.data"), false, UiMessage("server.check.error", "fehlt")))
        assertEquals(serverChecks, roundTrip(serverChecks))
    }

    private fun roundTrip(value: Any): Any {
        val bytes = ByteArrayOutputStream().also { ObjectOutputStream(it).use { out -> out.writeObject(value) } }
        return ObjectInputStream(ByteArrayInputStream(bytes.toByteArray())).use { it.readObject() }
    }
}
