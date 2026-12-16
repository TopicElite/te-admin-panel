-- playerConnecting: the panel's verdict (or the fallback check), refusal card, queue and maintenance mode.

-- a restart of the script must not register the handlers twice
if PlayerConnectingHandlerRegistered then return end
PlayerConnectingHandlerRegistered = true

local PANEL_TIMEOUT_MS    = 15000
local QUEUE_WAIT_MS       = 3000
local POLL_MS             = 50
local DEFAULT_PRIORITY    = 500000
local REFUSAL_REPEATS     = 10
local REFUSAL_REPEAT_MS   = 500
-- Send the screen again at least this often, even without a change (txAdmin does the same).
local SCREEN_HEARTBEAT_MS = 30000

-- The FiveM client repeats initConnect when it hangs in the deferral for long (seen while waiting in maintenance
-- mode: three "Connecting" for the same player). Every try gets its own playerConnecting thread with the same
-- license. Without a generation counter the old threads keep running, lose their queue entry when the winner pops
-- it and hang on "position 0 of 0" for good. { [license] = number of the newest try }
local connectAttempts = {}

local REFUSAL_REASONS = {
    noDiscordIdFound = "no Discord ID found",
    notOnDiscord     = "not on the Discord",
    notWhitelisted   = "not whitelisted",
    banned           = "banned",
    securityBan      = "security ban",
    banEvasion       = "ban evasion",
}

--- The one console line per connect.
local function connectInfoPrint(response, playerName, priority, queuePos, queueMax)
    if response.allowed then
        print(("^2[te_staff] join allowed: %s | priority: %d | queue: %d / %d^0"):format(
            playerName, priority or DEFAULT_PRIORITY, queuePos or 1, queueMax or 1))
        return
    end
    local detail = json.encode(response)
    for key, text in pairs(REFUSAL_REASONS) do
        if response[key] then detail = text; break end
    end
    print(("^3[te_staff] join refused: %s: %s^0"):format(playerName, detail))
end

--- Marks this try as the newest of its license; the returned function tells whether a newer one took over.
local function newestAttemptGuard(license)
    if not license then return function() return false end end
    local attempt = (connectAttempts[license] or 0) + 1
    connectAttempts[license] = attempt
    return function() return connectAttempts[license] ~= attempt end
end

--- The panel's verdict; on timeout or error (cb(nil)) at once the fallback check instead of waiting it out.
local function verdict(identData, playerName)
    if not identData.discordId or identData.discordId == "" then
        return { allowed = false, noDiscordIdFound = true }
    end
    local result, done = nil, false
    Bridge:checkPlayerConnect(identData, function(answer)
        if done then return end   -- a late answer after the timeout
        result = type(answer) == "table" and answer or nil
        done = true
    end)
    local waited = 0
    while not done and waited < PANEL_TIMEOUT_MS do Wait(POLL_MS); waited = waited + POLL_MS end
    local timedOut = not done
    done = true
    if result == nil then
        consolePrint("[Connect] panel %s for %s, running the fallback check", timedOut and "timeout" or "error", playerName)
        return ConnectFallback.check(identData)
    end
    ConnectFallback.rememberAccountAge(result)
    return result
end

local function refuse(response, playerName, setKickReason, deferrals)
    local cardJson = buildAdaptiveCard(response)
    connectInfoPrint(response, playerName)
    local rejectionText = connectRejectionText(response)
    setKickReason(rejectionText)
    Citizen.CreateThread(function()
        for _ = 1, REFUSAL_REPEATS do
            if cardJson then deferrals.presentCard(cardJson) else deferrals.update(rejectionText) end
            Wait(REFUSAL_REPEAT_MS)
        end
    end)
    CancelEvent()
end

--- Queue switched off (setting queue.enabled): connect at once. Only maintenance mode still holds back (card
--- without a position); FiveM itself refuses a full server.
local function connectWithoutQueue(ctx)
    connectInfoPrint(ctx.response, ctx.playerName, ctx.priority)
    local lastSent = nil
    while ctx.maintenanceBlocked() do
        if not lastSent or (GetGameTimer() - lastSent) >= SCREEN_HEARTBEAT_MS then
            if not lastSent then
                consolePrint("[Maintenance] %s waits for the server to open (no queue)", ctx.playerName)
            end
            ctx.deferrals.presentCard(buildMaintenanceCard(maintenanceState))
            lastSent = GetGameTimer()
        end
        Wait(QUEUE_WAIT_MS)
        if ctx.isStale() then
            debugPrint("[Connect] outdated connect try of %s dropped (maintenance)", ctx.playerName)
            return
        end
    end
    if ctx.isStale() then return end
    ctx.deferrals.done()
end

--- Sends card or text only when something changed: presentCard replaces the whole card, sending it every few
--- seconds flickers visibly. Plus a heartbeat like txAdmin.
local function queueScreen(ctx)
    local lastPos, lastMax, lastMode, lastSent = -1, -1, nil, 0
    return function(force)
        local pos, max = Queue:GetPositionInfo(ctx.license)
        local mode = ctx.maintenanceBlocked() and "maintenance" or "queue"
        if not force and pos == lastPos and max == lastMax and mode == lastMode
            and (GetGameTimer() - lastSent) < SCREEN_HEARTBEAT_MS then
            return
        end
        if mode == "maintenance" then
            ctx.deferrals.presentCard(buildMaintenanceCard(maintenanceState, pos, max))
        else
            ctx.deferrals.update(GameTexts.text("CONNECT_QUEUE", { ["queue.position"] = pos, ["queue.size"] = max }))
        end
        lastPos, lastMax, lastMode, lastSent = pos, max, mode, GetGameTimer()
    end
end

local function mustWait(ctx)
    return ctx.maintenanceBlocked()
        or not Queue:CheckQueue(ctx.license, queueCurrentConnectors, ctx.slots)
        or queueCurrentConnectors >= MAX_CONNECTORS
        or #GetPlayers() >= ctx.slots
end

local function enterQueue(ctx)
    if not Queue:IsSetUp(ctx.license) then
        Queue:SetupPriority(ctx.license, ctx.playerName, ctx.priority)
    end
    -- cleared players overtake those waiting for the end of maintenance
    Queue:SetBlocked(ctx.license, ctx.maintenanceBlocked())

    local queuePos, queueMax = Queue:GetPositionInfo(ctx.license)
    connectInfoPrint(ctx.response, ctx.playerName, ctx.priority, queuePos, queueMax)
    if ctx.maintenanceBlocked() then
        consolePrint("[Maintenance] %s waits for the server to open (position %d of %d)", ctx.playerName, queuePos, queueMax)
    elseif maintenanceState.active then
        consolePrint("[Maintenance] %s is cleared and skips those waiting (position %d of %d)", ctx.playerName, queuePos, queueMax)
    end
end

local function waitInQueue(ctx)
    local refreshScreen = queueScreen(ctx)
    refreshScreen(true)
    while mustWait(ctx) do
        Wait(QUEUE_WAIT_MS)
        if ctx.isStale() then
            debugPrint("[Connect] outdated connect try of %s dropped (queue)", ctx.playerName)
            return false
        end
        -- Self-healing: if the entry fell out of the queue (ghost cleanup, popped by someone else), CheckQueue would
        -- stay false for good ("position 0 of 0").
        if not Queue:IsSetUp(ctx.license) then
            debugPrint("[Queue] %s was not in the queue any more, added again", ctx.playerName)
            Queue:SetupPriority(ctx.license, ctx.playerName, ctx.priority)
        end
        -- maintenance can end while waiting (panel push)
        Queue:SetBlocked(ctx.license, ctx.maintenanceBlocked())
        refreshScreen(false)
    end
    return true
end

local function admit(ctx)
    if ctx.isStale() then
        debugPrint("[Connect] outdated connect try of %s dropped (before done)", ctx.playerName)
        return
    end
    Queue:PopLicense(ctx.license)
    queueCurrentConnectors       = queueCurrentConnectors + 1
    queueConnecting[ctx.license] = { id = ctx.playerId, name = ctx.playerName, connectedAt = GetGameTimer() }
    Wait(1000)
    ctx.deferrals.done()
end

AddEventHandler("playerConnecting", function(playerName, setKickReason, deferrals)
    local playerId = source
    deferrals.defer()
    Wait(1000)
    deferrals.update(GameTexts.text("CONNECT_CHECKING"))

    local identData = getIdentifier(playerId)
    local isStale   = newestAttemptGuard(identData.license1Id)
    local response  = verdict(identData, playerName)

    -- A newer try of the same player took over: no done()/CancelEvent, its deferral decides.
    if isStale() then
        debugPrint("[Connect] outdated connect try of %s dropped (verdict)", playerName)
        return
    end

    if not response.allowed then
        refuse(response, playerName, setKickReason, deferrals)
        return
    end

    -- The connect answer is authoritative for maintenance; afterwards the panel's push keeps it current.
    if response.maintenanceActive ~= nil then
        maintenanceState.active = response.maintenanceActive == true
    end
    local maintenanceBypass = response.maintenanceBypass == true

    local ctx = {
        playerId   = playerId,
        playerName = playerName,
        response   = response,
        deferrals  = deferrals,
        isStale    = isStale,
        license    = identData.license1Id,
        priority   = response.queuePriority or DEFAULT_PRIORITY,
        slots      = GetConvarInt('sv_maxclients', 32),
        -- evaluated on every pass: the panel can switch maintenance at any time
        maintenanceBlocked = function() return maintenanceState.active and not maintenanceBypass end,
    }

    if not Config.Queue.enabled then
        connectWithoutQueue(ctx)
        return
    end
    enterQueue(ctx)
    if waitInQueue(ctx) then admit(ctx) end
end)

local function releaseConnectingSlot(license)
    if queueConnecting[license] then
        queueCurrentConnectors   = math.max(0, queueCurrentConnectors - 1)
        queueConnecting[license] = nil
    end
end

AddEventHandler("playerJoining", function()
    local playerId = source
    local license  = getIdentifier(playerId).license1Id
    if license then
        releaseConnectingSlot(license)
        connectAttempts[license] = nil
    end
    Bridge:notifyPlayerJoin(getIdentifier(playerId))
    Citizen.SetTimeout(2000, function() applyPermissionsForPlayer(playerId) end)
end)

AddEventHandler("playerDropped", function(reason, resourceName, clientDropReason)
    local playerId = source

    local license = getIdentifier(playerId).license1Id
    if license then
        releaseConnectingSlot(license)
        Queue:PopLicense(license)
        -- connectAttempts stays: if an old try ends while a new one runs, the new thread would wrongly think itself
        -- outdated. It is cleared on a successful playerJoining.
    end

    removePermissionsForPlayer(playerId)
    clearPlayerCharTracking(playerId)
    consolePrint("[Disconnect] %s left the server | reason: %s", GetPlayerName(playerId), reason)

    WaveShieldBans.onPlayerDropped(playerId, reason)

    Bridge:notifyPlayerDrop({
        playerName       = GetPlayerName(playerId),
        playerId         = playerId,
        reason           = reason,
        resource         = resourceName,
        clientDropReason = clientDropReason,
    })
end)
