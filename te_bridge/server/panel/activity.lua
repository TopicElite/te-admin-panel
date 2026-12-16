-- Support activity: duty mode of the staff menu and immigration (admissions and immigration duty).
-- Both duty lists are queued: the panel applies a list with its occurredAt, so a list sent past the
-- queue could overtake a newer single report and undo it.

--- Duty mode of the staff menu (te_staff), not the immigration duty.
local function notifyStaffDuty(discordId, active)
    debugPrint("StaffDuty queued: discordId=%s active=%s", tostring(discordId), tostring(active))
    EventQueue.push("/api/fivem/staff/duty", "StaffDuty", { discordId = tostring(discordId), active = active == true })
end

--- Every Discord id in duty mode (te_staff, after the start and every 5 min).
local function syncStaffDuty(discordIds)
    EventQueue.push("/api/fivem/staff/duty/sync", "StaffDutySync", { discordIds = Panel.idList(discordIds) })
end

--- One admission (integrations/areas/immigration.lua).
--- data = { officerDiscordId, character, characterName, license, note, source }
function Panel.reportImmigration(data)
    debugPrint("Immigration queued: %s", data.characterName or data.character or "?")
    EventQueue.push("/api/fivem/immigration/completed", "ImmigrationCompleted", data)
end

--- Every Discord id on immigration duty. The list is the only source of the immigration duty times;
--- without the queue every start and end of duty during an outage would be missing.
function Panel.syncImmigrationDuty(discordIds)
    EventQueue.push("/api/fivem/immigration/duty", "ImmigrationDuty", { discordIds = Panel.idList(discordIds) })
end

exports("notifyStaffDuty", notifyStaffDuty)
exports("syncStaffDuty",   syncStaffDuty)
