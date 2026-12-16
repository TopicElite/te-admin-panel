package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.models.ActivityItem
import de.topicelite.admin_panel.time.utcNow
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** A temporary ban past its end shows as expired and offers no "lift ban" (scenario find NAM-015). */
class UserTempBanExpiryTest {

    @Test
    fun `a ban past its end is expired, a running or lifted one is not`() {
        assertTrue(UserTempBan(endTimeStamp = utcNow().minusDays(60)).expired)
        assertFalse(UserTempBan(endTimeStamp = utcNow().plusDays(1)).expired)
        assertFalse(UserTempBan(endTimeStamp = utcNow().minusDays(60), revoked = true).expired, "lifted is not expired")
    }

    @Test
    fun `the activity timeline marks the same ban as expired`() {
        assertTrue(ActivityItem.fromTempBan(UserTempBan(endTimeStamp = utcNow().minusDays(1))).expired)
        assertFalse(ActivityItem.fromTempBan(UserTempBan(endTimeStamp = utcNow().plusDays(1))).expired)
        assertFalse(ActivityItem.fromTempBan(UserTempBan(endTimeStamp = utcNow().minusDays(1), revoked = true)).expired)
    }
}
