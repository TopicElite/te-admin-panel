-- Players and characters: connect check, join and leave, the player list and positions.

-- The player list goes out only once the event queue is empty: the panel closes every session that
-- is missing from it with the current time, so a leave still waiting in the queue would get the
-- wrong time and play time. Waits up to this long, otherwise the next run (30 min) catches up.
local PLAYER_LIST_DRAIN_MS = 10000
local DRAIN_POLL_MS = 250

local positionsFailing = false

local function notifyPlayerJoin(identifierData)
    debugPrint("PlayerJoin queued: %s", identifierData.playerName)
    EventQueue.push("/api/fivem/player/join", "PlayerJoin", identifierData)
end

local function notifyPlayerDrop(dropData)
    debugPrint("PlayerDrop queued: %s", dropData.playerName)
    EventQueue.push("/api/fivem/player/drop", "PlayerDrop", dropData)
end

local function notifyCharLogin(charData)
    debugPrint("CharLogin queued: %s", charData.playerName)
    EventQueue.push("/api/fivem/character/join", "CharLogin", charData)
end

local function notifyCharLogout(data)
    debugPrint("CharLogout queued: %s", data.playerName)
    EventQueue.push("/api/fivem/character/leave", "CharLogout", data)
end

--- Whitelist, bans, maintenance and priority. callback(table), or callback(nil) when the panel gave no
--- verdict (unreachable, error, unreadable): te_staff then runs its fallback check, never lets the player in.
local function checkPlayerConnect(identifierData, callback)
    debugPrint("PlayerConnect check: %s", identifierData.playerName)
    Panel.request("POST", "/api/fivem/player/connect/check", identifierData, function(status, data)
        if status == 200 and data then return callback(data) end
        Panel.failed("PlayerConnect check (te_staff runs its fallback check)", status)
        callback(nil)
    end)
end

local function fetchPlayersInfo(discordIds, callback)
    Panel.request("GET", "/api/internal/admin/players-info?discordIds=" .. Panel.idList(discordIds), nil, function(status, data)
        callback(status == 200 and data or {})
    end)
end

local function eventQueueDrained()
    local waited = 0
    while EventQueue.pending() > 0 and waited < PLAYER_LIST_DRAIN_MS do
        Citizen.Wait(DRAIN_POLL_MS)
        waited = waited + DRAIN_POLL_MS
    end
    return EventQueue.pending() == 0
end

--- Not queued: an old list is an outdated state, not an event.
local function sendPlayerList(playerList)
    Citizen.CreateThread(function()
        if not eventQueueDrained() then
            consolePrint("player list held back: %d event(s) still wait for the panel, next run catches up", EventQueue.pending())
            return
        end
        Panel.request("POST", "/api/fivem/player/list", playerList, function(status)
            debugPrint("PlayerList answer: %s", status)
            if not Panel.success(status) then Panel.failed("PlayerList", status) end
        end)
    end)
end

--- Every 4 s for the live map, not queued: old positions are worthless. A failure is logged once per
--- outage, so it does not flood the log while the panel is away.
local function sendPlayerPositions(positions)
    Panel.request("POST", "/api/fivem/player/positions", positions, function(status)
        debugPrint("PlayerPositions answer: %s", status)
        if not Panel.success(status) then
            if not positionsFailing then
                positionsFailing = true
                errorPrint("PlayerPositions failed: status %s, further failures only in debug until it recovers", status)
            end
        elseif positionsFailing then
            positionsFailing = false
            consolePrint("PlayerPositions recovered")
        end
    end)
end

exports("notifyPlayerJoin",    notifyPlayerJoin)
exports("notifyPlayerDrop",    notifyPlayerDrop)
exports("notifyCharLogin",     notifyCharLogin)
exports("notifyCharLogout",    notifyCharLogout)
exports("checkPlayerConnect",  checkPlayerConnect)
exports("fetchPlayersInfo",    fetchPlayersInfo)
exports("sendPlayerList",      sendPlayerList)
exports("sendPlayerPositions", sendPlayerPositions)
