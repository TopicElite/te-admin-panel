package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.models.ActivityItem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Sanction ids stay separate from the reason, so the pages can label them in the reader's language. */
class ActivityItemIdsTest {

    @Test
    fun `ids are fields, not text in the reason`() {
        val ban = ActivityItem.fromTempBan(UserTempBan(reason = "Cheating", txAdminId = "TX-1", antiCheatId = "AC-2"))
        assertEquals("Cheating", ban.reason)
        assertEquals("TX-1", ban.txAdminId)
        assertEquals("AC-2", ban.antiCheatId)

        val warn = ActivityItem.fromWarn(UserWarn(reason = "Spam", txAdminId = ""))
        assertEquals("Spam", warn.reason)
        assertNull(warn.txAdminId)
        assertNull(warn.antiCheatId)
    }
}
