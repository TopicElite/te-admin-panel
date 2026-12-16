-- Maintenance mode. The state comes from the panel: pushed through /v1/server/maintenance (export setMaintenance)
-- and fetched at start (te_bridge fetchMaintenance). The connect flow reads maintenanceState directly.

maintenanceState = {
    active  = false,
    title   = T('maintenance.title'),
    message = T('maintenance.message'),
}

local STARTUP_SYNC_DELAY_MS = 5000
local STARTUP_RETRY_MS      = 30000

local function applyState(state)
    maintenanceState.active = state.active == true
    if state.title   and state.title   ~= "" then maintenanceState.title   = state.title end
    if state.message and state.message ~= "" then maintenanceState.message = state.message end
end

function SetMaintenance(body)
    local wasActive = maintenanceState.active
    applyState(body)
    if wasActive ~= maintenanceState.active then
        consolePrint("[Maintenance] maintenance mode %s", maintenanceState.active and "ON" or "off")
    else
        debugPrint("[Maintenance] texts updated (active=%s)", tostring(maintenanceState.active))
    end
    return json.encode({ success = true, active = maintenanceState.active })
end

local function onlineDiscordIds()
    local idToPlayer, discordIds = {}, {}
    for _, pid in ipairs(GetPlayers()) do
        local discordId = getDiscordId(pid)
        if discordId then
            local key = tostring(discordId)
            idToPlayer[key] = pid
            table.insert(discordIds, key)
        end
    end
    return idToPlayer, discordIds
end

--- Kicks every player without clearance. The panel decides who is cleared (roles and single users); here only
--- the Discord IDs online go out and the answer is kicked.
function MaintenanceKick(body)
    local reason = (body and body.reason) or T('maintenance.kick_reason')
    local idToPlayer, discordIds = onlineDiscordIds()

    if #discordIds == 0 then
        consolePrint("[Maintenance] kick requested, but nobody is online")
        return json.encode({ success = true, kicked = 0 })
    end

    Bridge:fetchMaintenanceKickList(discordIds, function(kickList)
        if not kickList then
            errorPrint("[Maintenance] kick cancelled, the panel sent no list")
            return
        end
        local kicked = 0
        for _, discordId in ipairs(kickList) do
            local pid = idToPlayer[tostring(discordId)]
            if pid then
                DropPlayer(pid, reason)
                kicked = kicked + 1
            end
        end
        consolePrint("[Maintenance] %d of %d players without clearance kicked", kicked, #discordIds)
    end)

    return json.encode({ success = true, requested = #discordIds })
end

-- Retries as long as the panel does not answer: "not reachable" must not pass as "no maintenance", or everyone
-- would get in during maintenance.
local function syncMaintenanceFromPanel()
    Bridge:fetchMaintenance(function(state)
        if not state then
            debugPrint("[Maintenance] start sync failed, next try in %ds", STARTUP_RETRY_MS / 1000)
            Citizen.SetTimeout(STARTUP_RETRY_MS, syncMaintenanceFromPanel)
            return
        end
        applyState(state)
        consolePrint("[Maintenance] start sync: maintenance mode is %s", maintenanceState.active and "ON" or "off")
    end)
end

Citizen.SetTimeout(STARTUP_SYNC_DELAY_MS, syncMaintenanceFromPanel)
