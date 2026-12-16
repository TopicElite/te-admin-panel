package de.topicelite.admin_panel.sso

import de.topicelite.admin_panel.utils.Slugs
import org.junit.jupiter.api.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.ObjectInputStream
import java.io.ObjectOutputStream
import java.io.ObjectStreamClass
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RegistrationIdTest {

    @Test
    fun `accepts what the service hands out`() {
        listOf("keycloak", "discord", "firmen-sso", "sso-2", "a".repeat(RegistrationId.MAX_LENGTH)).forEach {
            assertEquals(it, RegistrationId(it).value)
        }
        listOf("Firmen-SSO", "Grüne Gruppe", "!!!", "x".repeat(80)).forEach { name ->
            val id = Slugs.free(LoginProviderService.slug(name), RegistrationId.MAX_LENGTH, setOf(LoginProviderService.slug(name)))
            assertTrue(RegistrationId.isValid(id), id)
        }
    }

    @Test
    fun `refuses anything else`() {
        listOf("", " ", "Keycloak", "-x", "a b", "../x", "a_b", "a.b", "a".repeat(RegistrationId.MAX_LENGTH + 1)).forEach {
            assertFalse(RegistrationId.isValid(it), it)
            assertFailsWith<IllegalArgumentException>(it) { RegistrationId(it) }
        }
        assertFalse(RegistrationId.isValid(null))
    }

    @Test
    fun `parse reads an ID as it comes in a settings address, orNull only the exact spelling`() {
        assertEquals(RegistrationId("keycloak"), RegistrationId.parse(" KeyCloak "))
        assertNull(RegistrationId.parse(null))
        assertNull(RegistrationId.parse("a b"))
        assertEquals(RegistrationId("keycloak"), RegistrationId.orNull("keycloak"))
        assertNull(RegistrationId.orNull("KeyCloak"))
        assertNull(RegistrationId.orNull(null))
    }

    @Test
    fun `prints as the plain ID`() {
        val id = RegistrationId("keycloak")
        assertEquals("keycloak", id.toString())
        assertEquals("/oauth2/authorization/keycloak", "/oauth2/authorization/$id")
        assertEquals(id, RegistrationId.of(LoginProvider(registrationId = "keycloak")))
    }

    @Test
    fun `a pending link in the session keeps a plain String field`() {
        assertEquals(String::class.java, ObjectStreamClass.lookup(PendingLink::class.java).getField("provider").type)
        val pending = PendingLink(RegistrationId("keycloak"), "Keycloak", "kc-alice", "alice", arrayListOf("panel-team"))
        val bytes = ByteArrayOutputStream().also { ObjectOutputStream(it).use { out -> out.writeObject(pending) } }.toByteArray()
        val back = ObjectInputStream(ByteArrayInputStream(bytes)).use { it.readObject() } as PendingLink
        assertEquals(pending, back)
        assertEquals(RegistrationId("keycloak"), back.provider)
    }
}
