-- Resources of the item extensions (te_bridge/server/items/resources.lua) outside of FiveM: where a resource
-- lies relative to the resources folder, and the report in te_bridge_state.
-- Start from the repository root: lua5.3 src/test/lua/resources_paths_test.lua

local failures = 0
local function check(ok, what)
    if not ok then
        failures = failures + 1
        print("FAILED: " .. what)
    end
end

-- json stub: flat tables of strings, keys sorted (enough for states and paths)
json = {
    encode = function(t)
        local keys = {}
        for k in pairs(t) do keys[#keys + 1] = k end
        table.sort(keys)
        local parts = {}
        for _, k in ipairs(keys) do parts[#parts + 1] = ('"%s":"%s"'):format(k, t[k]) end
        return "{" .. table.concat(parts, ",") .. "}"
    end,
}
local state = {}
Schema = {
    getState = function(key) return state[key] end,
    setState = function(key, value) state[key] = value end,
}
Actions = { register = function() end }
function AddEventHandler() end
Citizen = { CreateThread = function() end }
function debugPrint() end

local resources = {
    ox_inventory = { state = "started", path = "/home/fx/server-data/resources/[standalone]/ox_inventory" },
    esx_basicneeds = { state = "stopped", path = "C:\\FXServer\\server-data\\resources\\[esx]\\esx_basicneeds" },
    devcore_needs = { state = "missing" },
}
function GetResourceState(name) return resources[name] and resources[name].state or "missing" end
function GetResourcePath(name) return resources[name] and resources[name].path end

dofile("te_bridge/server/items/resources.lua")

local rel = Resources.relativePath
check(rel("/home/fx/server-data/resources/[ox]/ox_inventory") == "[ox]/ox_inventory", "category folder kept")
check(rel("/srv/resources/fx/resources/[standalone]/ox_inventory") == "[standalone]/ox_inventory", "the last resources folder counts")
check(rel("C:\\FX\\server-data\\resources\\ox_inventory\\") == "ox_inventory", "Windows path, trailing separator")
check(rel("C:/FX/server-data/resources//[ox]//ox_inventory") == "[ox]/ox_inventory", "double separators")
check(rel("/home/fx/server-data/ox_inventory") == nil, "no resources folder: nothing")
check(rel("/x/resources/../etc") == nil, "never leaves the resources folder")
check(rel(nil) == nil and rel("") == nil, "no path: nothing")

local ok = Resources.scan()
check(ok, "scan succeeds")
check(state["resources.paths"] == '{"esx_basicneeds":"[esx]/esx_basicneeds","ox_inventory":"[standalone]/ox_inventory"}',
    "paths of the known resources, missing ones left out: " .. tostring(state["resources.paths"]))
check(type(state["resources.scanned_at"]) == "number", "scanned_at is epoch seconds")

local many = { ox_inventory = "[standalone]/ox_inventory" }
for i = 1, 40 do many[("res_%02d"):format(i)] = ("[category_%02d]/res_%02d"):format(i, i) end
local text = Resources.encodePaths(many)
check(#text <= 500, "paths fit into a state value")
check(text:find('"ox_inventory":"[standalone]/ox_inventory"', 1, true) ~= nil, "ox_inventory is kept first")
check(Resources.encodePaths({}) == nil, "no paths: no value")

if failures > 0 then
    print(("%d check(s) failed"):format(failures))
    os.exit(1)
end
print("resources_paths_test: ok")
