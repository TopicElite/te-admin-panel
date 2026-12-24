-- The resources running on this server with their version, from which the panel picks the profiles of
-- its schema mapping (docs/game-database.md). Read once at the start, then kept by the resource events;
-- the health answer sends the list as it is. After a change it also goes through the event queue, bundled
-- by PUSH_DELAY_MS: a restart is a stop and a start, and a server start starts hundreds.

-- Each resource may name the oldest te_bridge it works with (manifest entry te_bridge_min, docs/bridge-api.md#versions):
-- a start with a newer minimum than this te_bridge gives one error line and compatible = false in the list. The
-- resource keeps running: a start refused over a too strict entry would be worse than the warning.

RunningResources = {}

local running = {}      -- [name] = version or false
local minimums = {}     -- [name] = te_bridge_min of the manifest
local folders = {}      -- [name] = path below the resources folder, for one-click updates in the panel
local warned = {}       -- [name .. "@" .. version .. ">" .. min] = true: one line per start of a resource state
local MAX = 2000        -- the panel reads no more
local PUSH_DELAY_MS = 15000
local pushPending = false

local function versionOf(name)
    local version = GetResourceMetadata(name, "version", 0)
    if type(version) ~= "string" or version == "" then return false end
    return version:sub(1, 40)
end

local function minimumOf(name)
    local min = GetResourceMetadata(name, "te_bridge_min", 0)
    if type(min) ~= "string" or min == "" then return nil end
    return min:sub(1, 40)
end

--- true/false against the running te_bridge (TE.bridgeMeets: a te_bridge X.Y.Z-SNAPSHOT meets a minimum X.Y.Z, so the
--- resources of the same working tree do not warn), nil without an entry or when one of both is unreadable.
function RunningResources.compatible(min, bridgeVersion)
    if not min then return nil end
    return TE.bridgeMeets(bridgeVersion, min)
end

local function check(name)
    local min = minimums[name]
    if RunningResources.compatible(min, BridgeVersion) ~= false then return end
    local key = ("%s@%s>%s"):format(name, tostring(running[name]), min)
    if warned[key] then return end
    warned[key] = true
    local who = running[name] and (name .. " " .. running[name]) or name
    print(("^1[te_bridge] %s needs te_bridge >= %s, this is %s — update te_bridge^0"):format(who, min, BridgeVersion))
end

--- Path of the resource relative to the server's resources folder (`[te]/te_garage`), nil when it lies outside of
--- one. The panel reaches the server's files by that folder, not by the absolute path of this host, which it may see
--- under another name (SSH user, container mount).
function RunningResources.folderOf(path)
    if type(path) ~= "string" or path == "" then return nil end
    path = path:gsub("\\", "/")
    local rest
    local from = 1
    while true do
        local s, e = path:find("/resources/", from, true)
        if not s then break end
        rest, from = path:sub(e + 1), e
    end
    if not rest or rest == "" or #rest > 200 then return nil end
    for part in rest:gmatch("[^/]+") do
        if part == ".." or part == "." then return nil end
    end
    return (rest:gsub("/+$", ""))
end

local function remember(name)
    if type(name) == "string" and name ~= "" then
        running[name] = versionOf(name)
        minimums[name] = minimumOf(name)
        folders[name] = RunningResources.folderOf(GetResourcePath(name))
        check(name)
    end
end

--- Reads every started resource again (at start; the events keep the list afterwards).
function RunningResources.scan()
    running = {}
    for i = 0, GetNumResources() - 1 do
        local name = GetResourceByFindIndex(i)
        if name and GetResourceState(name) == "started" then remember(name) end
    end
end

--- { { name, version, bridgeMin, compatible, folder }, ... } sorted by name; version nil when the manifest has none,
--- bridgeMin and compatible nil without a te_bridge_min entry (compatible also when a version is unreadable), folder nil
--- outside of a resources folder.
function RunningResources.list()
    local list = {}
    for name, version in pairs(running) do
        local min = minimums[name]
        list[#list + 1] = { name = name, version = version or nil, bridgeMin = min,
            compatible = RunningResources.compatible(min, BridgeVersion), folder = folders[name] }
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
--- The resources whose te_bridge_min this te_bridge does not meet: { { name, version, bridgeMin }, ... }.
function RunningResources.incompatible()
    local out = {}
    for _, r in ipairs(RunningResources.list()) do
        if r.compatible == false then out[#out + 1] = { name = r.name, version = r.version, bridgeMin = r.bridgeMin } end
    end
    return out
end

--- Version of a running resource (false without one, nil when it does not run).
function RunningResources.version(name)
    return running[name]
end

AddEventHandler("onResourceStop", function(name)
    running[name] = nil
    minimums[name] = nil
    folders[name] = nil
    schedulePush()
end)

RunningResources.scan()
schedulePush()
