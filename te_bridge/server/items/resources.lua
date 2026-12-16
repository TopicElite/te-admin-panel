-- Whether the resources of the item extensions run (ox_inventory, esx_basicneeds, devcore_needs …) and
-- where they lie, for the panel's suggestions and default paths: written to te_bridge_state at the start,
-- when one of them starts or stops and on the action resources.scan. The panel sets the list
-- (resources.watch), so a new extension needs no new bridge.

Resources = {}

-- until the panel has written its list
local DEFAULT_WATCH = { "devcore_needs", "devcore_smoke", "esx_basicneeds", "ox_inventory" }
local MAX_WATCH = 30

local function watched()
    local text = Schema.getState("resources.watch")
    if type(text) ~= "string" or text == "" then return DEFAULT_WATCH end
    local list = {}
    for name in text:gmatch("[^,%s]+") do
        if #list < MAX_WATCH and name:match("^[%w_%-%.]+$") then list[#list + 1] = name end
    end
    return #list > 0 and list or DEFAULT_WATCH
end

--- The folder of a resource relative to the resources folder of the server ("[ox]/ox_inventory"), from
--- the absolute path GetResourcePath gives: the part after the last "/resources/". nil when the path has
--- no such part or leaves it ("..").
function Resources.relativePath(path)
    if type(path) ~= "string" or path == "" then return nil end
    path = path:gsub("\\", "/"):gsub("/+", "/"):gsub("/$", "")
    local after
    local from = 1
    while true do
        local first, last = path:find("/resources/", from, true)
        if not first then break end
        after = last
        from = first + 1
    end
    if not after then return nil end
    local relative = path:sub(after + 1)
    if relative == "" or relative:find("..", 1, true) then return nil end
    return relative
end

--- JSON of the folders that fits into a state value (500 characters): ox_inventory first, then by name;
--- folders that no longer fit are left out. nil when none fits or there is none.
function Resources.encodePaths(paths, limit)
    local names = {}
    for name in pairs(paths) do names[#names + 1] = name end
    table.sort(names, function(a, b)
        if a == "ox_inventory" or b == "ox_inventory" then return a == "ox_inventory" and b ~= a end
        return a < b
    end)
    local kept, text = {}, nil
    for _, name in ipairs(names) do
        kept[name] = paths[name]
        local ok, encoded = pcall(json.encode, kept)
        if ok and #encoded <= (limit or 500) then
            text = encoded
        else
            kept[name] = nil
        end
    end
    return text
end

--- Writes resources.state ({"name":"started", …}), resources.paths ({"name":"[ox]/name", …}, only
--- resources the server knows) and resources.scanned_at (epoch seconds, UTC). Call from a thread.
function Resources.scan()
    local states, paths = {}, {}
    for _, name in ipairs(watched()) do
        states[name] = GetResourceState(name)
        if states[name] ~= "missing" then
            paths[name] = Resources.relativePath(GetResourcePath(name))
        end
    end
    local ok, text = pcall(json.encode, states)
    if not ok then return false, "cannot encode the states" end
    local pathsText = Resources.encodePaths(paths)
    Schema.setState("resources.state", text)
    Schema.setState("resources.paths", pathsText)
    Schema.setState("resources.scanned_at", os.time())
    debugPrint("resources: %s %s", text, pathsText or "")
    return true, text
end

Actions.register("resources.scan", function()
    return Resources.scan()
end)

local function rescanFor(resource)
    if not Schema.ready then return end
    for _, name in ipairs(watched()) do
        if name == resource then
            Citizen.CreateThread(Resources.scan)
            return
        end
    end
end

-- watched() reads the database: only from a thread, never in the event itself.
AddEventHandler("onResourceStart", function(resource)
    Citizen.CreateThread(function() rescanFor(resource) end)
end)
AddEventHandler("onResourceStop", function(resource)
    Citizen.CreateThread(function() rescanFor(resource) end)
end)

Citizen.CreateThread(function()
    while not Schema.ready do Citizen.Wait(1000) end
    Citizen.Wait(10000)
    Resources.scan()
end)
