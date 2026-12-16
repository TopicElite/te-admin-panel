-- Admins hidden from everyone: invisible or in noclip. The visibility flag of the own ped alone is not enough: other
-- clients lose it (scope re-entry, skin reload, ped change) and the admin flashes up. So the server keeps the list
-- and every client hides the listed admins.

HiddenAdmins = {}

local invisible = {}   -- [src] = true
local noclip    = {}   -- [src] = true
local JOIN_SYNC_DELAY_MS = 2000

local function anyHidden()
    return next(invisible) ~= nil or next(noclip) ~= nil
end

local function hiddenList()
    local list = {}
    for id in pairs(invisible) do list[id] = true end
    for id in pairs(noclip)    do list[id] = true end
    return list
end

local function broadcast(src)
    TriggerClientEvent('te_staff:setAdminInvisible', -1, src, invisible[src] == true or noclip[src] == true)
end

function HiddenAdmins.isNoclip(src)
    return noclip[src] == true
end

function HiddenAdmins.isInvisible(src)
    return invisible[src] == true
end

--- Sets noclip; tells everyone only when it changed. The client gets its own state back.
function HiddenAdmins.setNoclip(src, active)
    local changed = (noclip[src] == true) ~= active
    noclip[src] = active or nil
    TriggerClientEvent('te_staff:doNoclip', src, active)
    if changed then broadcast(src) end
end

function HiddenAdmins.setInvisible(src, active)
    invisible[src] = active or nil
    TriggerClientEvent('te_staff:doInvisible', src, active)
    broadcast(src)
end

--- Noclip off without telling the client (it already ended noclip itself).
function HiddenAdmins.forgetNoclip(src)
    if not noclip[src] then return end
    noclip[src] = nil
    broadcast(src)
end

--- Duty ended: invisibility ends; noclip only with duty required (the client ends it only then).
function HiddenAdmins.onDutyEnded(src, session)
    if invisible[src] then HiddenAdmins.setInvisible(src, false) end
    if noclip[src] and session.permissions['dutyRequired'] == true then HiddenAdmins.forgetNoclip(src) end
end

--- Export isNoclipActive: GPS scripts leave admins in noclip out of their lists, or colleagues would see the point
--- fly over the map. Deliberately the server's list and no state bag: a client can set its own state bag.
function IsStaffNoclipActive(src)
    return noclip[tonumber(src)] == true
end

--- Character change, rank gone, disconnect: without this the admin would stay hidden for everyone. Ends the modes
--- on the client too: with the rank taken away, noclip would otherwise keep running there unseen by the server.
function ClearStaffHiddenModes(src)
    src = tonumber(src)   -- the logout event does not always pass a number
    if not src then return end
    local wasInvisible, wasNoclip = invisible[src], noclip[src]
    if not wasInvisible and not wasNoclip then return end
    invisible[src] = nil
    noclip[src]    = nil
    broadcast(src)
    if wasNoclip    then TriggerClientEvent('te_staff:doNoclip',    src, false) end
    if wasInvisible then TriggerClientEvent('te_staff:doInvisible', src, false) end
end

--- Like ClearStaffHiddenModes, but per mode: the rank stays, only the right `noclip` or `invisible` is gone (icRefresh,
--- token refresh). Otherwise the mode would run on without the right and the server would hide the admin for good.
--- Checked with HasPermission, so with duty required.
function HiddenAdmins.clearRevoked(src, session)
    if not session then return end
    local changed = false
    if noclip[src] and not HasPermission(session, 'noclip') then
        noclip[src] = nil
        TriggerClientEvent('te_staff:doNoclip', src, false)
        changed = true
    end
    if invisible[src] and not HasPermission(session, 'invisible') then
        invisible[src] = nil
        TriggerClientEvent('te_staff:doInvisible', src, false)
        changed = true
    end
    if changed then broadcast(src) end
end

AddEventHandler('playerJoining', function()
    local src = source
    if not anyHidden() then return end
    Citizen.SetTimeout(JOIN_SYNC_DELAY_MS, function()
        TriggerClientEvent('te_staff:syncInvisibleAdmins', src, hiddenList())
    end)
end)

-- The client asks itself at start: the push from playerJoining often arrives before te_staff runs on a fresh
-- client and is lost. Deliberately without a token: every player needs the list.
RegisterNetEvent('te_staff:requestHiddenAdmins', function()
    local src = source
    if not checkRateLimit(src, 'requestHiddenAdmins') then return end
    if not anyHidden() then return end
    TriggerClientEvent('te_staff:syncInvisibleAdmins', src, hiddenList())
end)
