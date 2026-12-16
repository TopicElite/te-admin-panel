package de.topicelite.admin_panel.settings

import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.WebUser
import kotlin.test.Test
import kotlin.test.assertEquals

/** Every protocol line names its actor the same way (scenario find P-001). */
class AuditActorTest {

    @Test
    fun `name and discord id`() {
        val user = User(username = "Owner", discordIdLong = 100000000000000001L)
        assertEquals("Owner (100000000000000001)", AuditActor.of(user))
        assertEquals(AuditActor.of(user), AuditActor.of(WebUser(user = user)))
    }
}
