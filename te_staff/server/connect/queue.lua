-- Queue while connecting. The priority comes from the panel's connect answer (queuePriority).

Queue = { Players = {}, SortedKeys = {}, PlayerInfo = {}, Blocked = {} }

-- { [license] = { id = playerId, name = playerName, connectedAt } }
queueConnecting = {}
queueCurrentConnectors = 0

local queueIndex            = 0
local GHOST_CLEANUP_MS      = 40000
local CONNECTING_TIMEOUT_MS = 90000
MAX_CONNECTORS = Config.Queue.maxConnecting

function Queue:SetupPriority(license, playerName, priority)
    queueIndex = queueIndex + 1
    -- same priority: the order of joining decides
    self.Players[license] = priority + queueIndex
    self.PlayerInfo[license] = { name = playerName, priority = priority }
    self:updateSortedKeys()
end

-- Who waits in maintenance mode without clearance stays in the queue but no longer blocks its head. Otherwise a
-- cleared player (or staff member) lands behind everyone waiting, who cannot get in before maintenance ends anyway.
-- The connect thread sets the state on every pass, so a push from the panel (maintenance on/off) takes effect.
function Queue:SetBlocked(license, blocked)
    if not license then return end
    self.Blocked[license] = blocked and true or nil
end

--- First entry that may connect at all (blocked ones are skipped).
function Queue:GetHead()
    for _, license in ipairs(self.SortedKeys) do
        if not self.Blocked[license] then return license end
    end
    return nil
end

--- Position and total WITHIN the own group (cleared vs. waiting for clearance): a cleared player should not see
--- "position 26 of 26" when 25 of them cannot connect.
function Queue:GetPositionInfo(license)
    local blocked = self.Blocked[license] == true
    local pos, max = 0, 0
    for _, key in ipairs(self.SortedKeys) do
        if (self.Blocked[key] == true) == blocked then
            max = max + 1
            if key == license then pos = max end
        end
    end
    return pos, max
end

function Queue:CheckQueue(license, currentConnectors, slots)
    if not self:IsSetUp(license) then return false end
    if self.Blocked[license] then return false end
    local maxQueue = GetConvarInt('sv_maxclients', slots)
    -- The position within the group: counted over everyone it would exceed maxQueue with many waiting and lock out
    -- the cleared player too.
    local pos = self:GetPositionInfo(license)
    if pos > maxQueue then return false end
    return self:GetHead() == license
end

function Queue:PopLicense(license)
    if self.Players[license] then
        self.Players[license]    = nil
        self.PlayerInfo[license] = nil
        self.Blocked[license]    = nil
        self:updateSortedKeys()
    end
end

function Queue:IsSetUp(license)
    return self.Players[license] ~= nil
end

function Queue:updateSortedKeys()
    local keys = {}
    for k in pairs(self.Players) do table.insert(keys, k) end
    table.sort(keys, function(a, b) return self.Players[a] < self.Players[b] end)
    self.SortedKeys = keys
end

local function dropConnecting(license)
    Queue:PopLicense(license)
    queueConnecting[license] = nil
    queueCurrentConnectors   = math.max(0, queueCurrentConnectors - 1)
end

-- Removes players that never finished connecting: gone (no name any more) or stuck in the loading screen longer
-- than CONNECTING_TIMEOUT_MS, where they hold a connecting slot.
Citizen.CreateThread(function()
    while true do
        Wait(GHOST_CLEANUP_MS)
        local now = GetGameTimer()
        for license, data in pairs(queueConnecting) do
            local isGhost   = GetPlayerName(data.id) == nil
            local isTimeout = (now - (data.connectedAt or 0)) > CONNECTING_TIMEOUT_MS
            if isGhost or isTimeout then
                dropConnecting(license)
                if isTimeout and not isGhost then
                    consolePrint("[Queue] connecting timeout for %s (id=%s), removed after %ds",
                        tostring(data.name), tostring(data.id), CONNECTING_TIMEOUT_MS / 1000)
                else
                    debugPrint("[Queue] ghost removed: %s (id=%s)", tostring(license), tostring(data.id))
                end
            end
        end
    end
end)

-- Console only: resets the whole queue (when it hangs).
Locale.command("resetqueue", { restricted = true }, function(source)
    if source ~= 0 then return end

    local queueCount      = #Queue.SortedKeys
    local connectingCount = 0
    for _ in pairs(queueConnecting) do connectingCount = connectingCount + 1 end

    Queue.Players          = {}
    Queue.SortedKeys       = {}
    Queue.PlayerInfo       = {}
    Queue.Blocked          = {}
    queueConnecting        = {}
    queueCurrentConnectors = 0

    consolePrint("[Queue] reset, %d queue entries and %d connecting entries removed", queueCount, connectingCount)
end)
