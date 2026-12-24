-- Hunger and thirst of the local player (client).
--   fillNeeds()            fills both; a provider gets ().
--   getNeed(name)          current value in percent (0–100), nil when unknown; name = "hunger" | "thirst".
--   setNeed(name, percent) sets the value, true when a provider handled it.
--   local event te_bridge:needsChanged(changes) with every need that changed, e.g. { hunger = 87.5 }: listen
--   instead of polling getNeed. One event per report of the framework, only for changes of at least 0.5 points
--   (and always for 0 and 100); getNeed returns the last reported value.
-- get and set are optional: a provider without them only fills, and export:/event: stand in for fill only.
-- A provider with `pushes = true` reports changes itself (framework events); for one without, te_bridge reads
-- get once a second and sends the event.

Integrations.area("needs", {
    side = "client",
    required = { "fill" },
    optional = { "get", "set" },
    -- pushes (flag): the provider reports changes through Needs_update
    custom = "fill",
})

-- esx_status counts 0–1000000
local ESX_STATUS_MAX = 1000000

Integrations.provide("needs", {
    id = "esx_status",
    resources = { "esx_status" },
    pushes = true,
    fill = function()
        TriggerEvent("esx_status:set", "hunger", ESX_STATUS_MAX)
        TriggerEvent("esx_status:set", "thirst", ESX_STATUS_MAX)
    end,
    get = function(name)
        local value = nil
        -- esx_status answers the callback right away
        TriggerEvent("esx_status:getStatus", name, function(status)
            if status and tonumber(status.val) then value = status.val / ESX_STATUS_MAX * 100 end
        end)
        return value
    end,
    set = function(name, percent)
        TriggerEvent("esx_status:set", name, math.floor(percent / 100 * ESX_STATUS_MAX + 0.5))
    end,
})

local QB_SET_EVENT = { hunger = "consumables:server:addHunger", thirst = "consumables:server:addThirst" }

-- PlayerData of the own character under QBCore/Qbox, kept from the framework events. Never fetched per call:
-- the core object crosses the resource border as a copy (about 27 ms on the client, a hitch every time).
local playerData = nil
local lastFetch = nil
local FETCH_EVERY_MS = 5000

local function fetchPlayerData()
    if GetResourceState("qbx_core") == "started" then return exports.qbx_core:GetPlayerData() end
    local core = FrameworkObject.get("qb")
    return core and core.Functions.GetPlayerData() or nil
end

--- PlayerData from the cache; fetched only when nothing is cached (te_bridge started after the login),
--- at most every FETCH_EVERY_MS.
function Needs_playerData()
    if playerData then return playerData end
    local now = GetGameTimer()
    if lastFetch and now - lastFetch < FETCH_EVERY_MS then return nil end
    lastFetch = now
    local ok, data = pcall(fetchPlayerData)
    if ok and type(data) == "table" and data.citizenid then playerData = data end
    return playerData
end

local function qbMetadata()
    local data = Needs_playerData()
    return data and data.metadata or nil
end

Integrations.provide("needs", {
    id = "qb-smallresources",
    resources = { "qb-smallresources" },
    pushes = true,
    -- the next read fetches PlayerData again (client only, never per call)
    resync = function() playerData, lastFetch = nil, nil end,
    fill = function()
        TriggerServerEvent(QB_SET_EVENT.hunger, 100)
        TriggerServerEvent(QB_SET_EVENT.thirst, 100)
    end,
    get = function(name)
        local metadata = qbMetadata()
        return metadata and tonumber(metadata[name]) or nil
    end,
    -- the add events of qb-smallresources set the value, they do not add to it
    set = function(name, percent)
        TriggerServerEvent(QB_SET_EVENT[name], percent)
    end,
})

local NEEDS = { hunger = true, thirst = true }

--- Value of a need clamped to 0–100, nil for anything else. Global for the tests.
function Needs_percent(value)
    value = tonumber(value)
    if not value or value ~= value then return nil end
    return math.max(0, math.min(100, value))
end

-- Smallest change that counts: esx_status lowers hunger by a hundredth of a percent every second, and every one of
-- those would be an event (and a HUD update) for nothing. 0 and 100 always count: empty and full are exact.
local NEEDS_STEP = 0.5

--- True when `value` differs enough from the cached `old` to be stored and reported. Global for the tests.
function Needs_changed(old, value)
    if value == nil or old == value then return false end
    if old == nil or value == 0 or value == 100 then return true end
    return math.abs(value - old) >= NEEDS_STEP
end

if not Integrations.IS_SERVER then
    -- last reported value per need, valid for `cachedFor` (the provider that delivered it)
    local values, cachedFor = {}, nil

    local function provider()
        local current = Integrations.get("needs")
        if current ~= cachedFor then values, cachedFor = {}, current end
        return current
    end

    --- Stores the values of the current provider ({ hunger = 87.5, thirst = … }) and sends ONE
    --- te_bridge:needsChanged(changes) with the needs that changed by at least NEEDS_STEP; nothing when none did.
    --- `from` = id of the reporting provider; ignored when it is not the chosen one.
    function Needs_report(list, from)
        local current = provider()
        if not current or (from and current.id ~= from) or type(list) ~= "table" then return end
        local changes = nil
        for name, value in pairs(list) do
            value = NEEDS[name] and Needs_percent(value)
            if value and Needs_changed(values[name], value) then
                values[name] = value
                changes = changes or {}
                changes[name] = value
            end
        end
        if changes then TriggerEvent("te_bridge:needsChanged", changes) end
    end

    local function pushMetadata(data)
        local metadata = type(data) == "table" and data.metadata
        if not metadata then return end
        Needs_report({ hunger = metadata.hunger, thirst = metadata.thirst }, "qb-smallresources")
    end

    -- QBCore and Qbox send the whole PlayerData after every change (SetMetaData hunger/thirst included)
    RegisterNetEvent("QBCore:Player:SetPlayerData", function(data)
        if type(data) ~= "table" then return end
        playerData = data
        pushMetadata(data)
    end)
    -- newer qb-core sends a single change as key and value, the whole PlayerData only for the key "all"
    RegisterNetEvent("QBCore:Client:OnPlayerUpdated", function(key, value)
        if type(value) ~= "table" then return end
        if key == "all" then
            playerData = value
            pushMetadata(value)
        elseif key == "metadata" then
            if playerData then
                local kept = type(playerData.metadata) == "table" and playerData.metadata or {}
                for name, entry in pairs(value) do kept[name] = entry end
                playerData.metadata = kept
            end
            pushMetadata({ metadata = value })
        end
    end)
    RegisterNetEvent("QBCore:Client:OnPlayerLoaded", function()
        playerData, lastFetch = nil, nil
        pushMetadata(Needs_playerData())
    end)
    RegisterNetEvent("QBCore:Client:OnPlayerUnload", function()
        playerData = nil
        values = {}
    end)

    -- esx_status reports every status on each of its ticks (once a second): { { name, val, percent } }. One pass,
    -- one event at most; most ticks change nothing that counts (NEEDS_STEP).
    AddEventHandler("esx_status:onTick", function(list)
        if type(list) ~= "table" then return end
        local found = nil
        for i = 1, #list do
            local status = list[i]
            if type(status) == "table" and NEEDS[status.name] then
                found = found or {}
                found[status.name] = tonumber(status.percent)
                    or (tonumber(status.val) and status.val / ESX_STATUS_MAX * 100)
            end
        end
        if found then Needs_report(found, "esx_status") end
    end)

    -- Listening first, reading only to make up for it: a provider without events is read every POLL_MS; one
    -- with events (SetPlayerData, OnPlayerUpdated, esx_status:onTick) is read every RESYNC_MS in case an event was missed
    -- (resync drops its cached PlayerData first).
    local POLL_MS, RESYNC_MS = 1000, 60000
    CreateThread(function()
        local lastResync = GetGameTimer()
        while true do
            local current = provider()
            local now = GetGameTimer()
            local due = current and type(current.get) == "function"
                and (not current.pushes or now - lastResync >= RESYNC_MS)
            if due then
                if current.pushes then
                    lastResync = now
                    if type(current.resync) == "function" then pcall(current.resync) end
                end
                local read = {}
                for name in pairs(NEEDS) do
                    local ok, value = pcall(current.get, name)
                    if ok then read[name] = value end
                end
                Needs_report(read)
            end
            Wait(POLL_MS)
        end
    end)

    exports("fillNeeds", function()
        return (Integrations.call("needs", "fill"))
    end)

    exports("getNeed", function(name)
        if not NEEDS[name] then return nil end
        provider()
        if values[name] ~= nil then return values[name] end
        local ok, value = Integrations.call("needs", "get", name)
        if not ok then return nil end
        value = Needs_percent(value)
        if value ~= nil then Needs_report({ [name] = value }) end
        return value
    end)

    exports("setNeed", function(name, percent)
        percent = Needs_percent(percent)
        if not NEEDS[name] or not percent then return false end
        local handled = Integrations.call("needs", "set", name, percent)
        if handled then Needs_report({ [name] = percent }) end
        return (handled)
    end)
end
