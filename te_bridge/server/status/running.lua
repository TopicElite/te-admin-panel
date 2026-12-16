-- The resources running on this server with their version, from which the panel picks the profiles of
-- its schema mapping (docs/game-database.md). Read once at the start, then kept by the resource events;
-- the health answer sends the list as it is. After a change it also goes through the event queue, bundled
-- by PUSH_DELAY_MS: a restart is a stop and a start, and a server start starts hundreds.

RunningResources = {}

local running = {}      -- [name] = version or false
local MAX = 2000        -- the panel reads no more
local PUSH_DELAY_MS = 15000
local pushPending = false

local function versionOf(name)
    local version = GetResourceMetadata(name, "version", 0)
    if type(version) ~= "string" or version == "" then return false end
    return version:sub(1, 40)
end

local function remember(name)
    if type(name) == "string" and name ~= "" then running[name] = versionOf(name) end
end

--- Reads every started resource again (at start; the events keep the list afterwards).
function RunningResources.scan()
    running = {}
    for i = 0, GetNumResources() - 1 do
        local name = GetResourceByFindIndex(i)
        if name and GetResourceState(name) == "started" then remember(name) end
    end
end

--- { { name, version }, ... } sorted by name; version nil when the manifest has none.
function RunningResources.list()
    local list = {}
    for name, version in pairs(running) do
        list[#list + 1] = { name = name, version = version or nil }
    end
    table.sort(list, function(a, b) return a.name < b.name end)
    while #list > MAX do list[#list] = nil end
    return list
end

--- Sends the list once things are quiet again.
local function schedulePush()
    if pushPending then return end
    pushPending = true
    Citizen.SetTimeout(PUSH_DELAY_MS, function()
        pushPending = false
        EventQueue.push("/api/fivem/server/resources", "Resources", { resources = RunningResources.list() })
    end)
end

AddEventHandler("onResourceStart", function(name)
    remember(name)
    schedulePush()
end)
AddEventHandler("onResourceStop", function(name)
    running[name] = nil
    schedulePush()
end)

RunningResources.scan()
schedulePush()
