-- Loads every script of every te_ resource in the order of its manifest, server and client half, as FXServer does at the
-- start, with an instruction limit: a loop that never ends there keeps the whole server from starting, without any
-- error, and a file that fails to load leaves its resource half dead. Natives answer nothing, so only what runs at load
-- is covered.
-- Start from the repository root: lua5.3 src/test/lua/resources_load_test.lua [<resource> <server|client>]

if not arg[1] then
    -- one process per half: the resources share global names
    local lua, failed, halves = arg[-1] or "lua5.3", 0, 0
    local list = assert(io.popen("ls -d te_*/fxmanifest.lua"))
    for manifest in list:lines() do
        for _, side in ipairs({ "server", "client" }) do
            halves = halves + 1
            local run = assert(io.popen(("%s %s %s %s 2>&1"):format(lua, arg[0], manifest:match("^[^/]+"), side)))
            local out = run:read("a")
            if not run:close() then failed = failed + 1; print(out) end
        end
    end
    list:close()
    if failed > 0 or halves == 0 then print(("FAILED: %d of %d halves"):format(failed, halves)); os.exit(1) end
    print(("resources_load_test: all checks passed (%d halves)"):format(halves))
    return
end

local RES, SIDE = arg[1], arg[2]
local LIMIT = 50 * 1000 * 1000   -- VM instructions for the whole load; it needs a small part of that

-- the manifest: collects the script lists
local manifest = {}
local env = setmetatable({}, { __index = function(_, key)
    return function(value)
        if type(value) == "table" then manifest[key] = value end
        return function() end
    end
end })
assert(loadfile(RES .. "/fxmanifest.lua", "t", env))()

local function expand(pattern)
    if not pattern:find("*", 1, true) then return { pattern } end
    local pipe = assert(io.popen('ls ' .. RES .. '/' .. pattern .. ' 2>/dev/null'))
    local list = {}
    for line in pipe:lines() do list[#list + 1] = line:sub(#RES + 2) end
    pipe:close()
    return list
end

-- FiveM: what the files read while loading; every other native is a function without an answer
local convars = {}
local function noop() end
local json = { encode = function() return "{}" end }
-- enough JSON for the locale files: nested objects with string values
function json.decode(text)
    local pos = 1
    local value
    local function skip() pos = text:find("%S", pos) or #text + 1 end
    local function str()
        local out, i = {}, pos + 1
        while text:sub(i, i) ~= '"' do
            if text:sub(i, i) == "\\" then i = i + 1 end
            out[#out + 1] = text:sub(i, i)
            i = i + 1
            if i > #text then error("json") end
        end
        pos = i + 1
        return table.concat(out)
    end
    function value()
        skip()
        local c = text:sub(pos, pos)
        if c == '"' then return str() end
        if c ~= "{" then error("json: only objects and strings") end
        local out = {}
        pos = pos + 1
        skip()
        while text:sub(pos, pos) ~= "}" do
            local key = str()
            skip()
            pos = pos + 1   -- the colon
            out[key] = value()
            skip()
            if text:sub(pos, pos) == "," then pos = pos + 1; skip() end
        end
        pos = pos + 1
        return out
    end
    return value()
end

local commands = {}
local function same(a) return a end
local vectors = { __sub = same, __add = same, __mul = same, __unm = same, __len = function() return 1.0 end }
function vectors.__index(v, key) if key == "xyz" or key == "xy" then return v end end
local function vec(x, y, z, w)
    if type(x) == "table" then return x end
    return setmetatable({ x = x or 0, y = y or 0, z = z or 0, w = w or 0 }, vectors)
end
-- a library: every field and every call is allowed
local mock = setmetatable({}, { __call = noop })
getmetatable(mock).__index = function() return mock end
local bag = setmetatable({}, { __index = function(_, k) if k == "set" then return noop end end })
local bridgeStub = setmetatable({ loadConfig = function()
    for _, p in ipairs({ RES .. "/config/config.default.lua", RES .. "/config.default.lua" }) do
        local chunk = loadfile(p)
        if chunk then return chunk() end
    end
    return {}
end }, { __index = function() return noop end })
local exportsStub = setmetatable({ te_bridge = bridgeStub }, {
    __call = noop,
    __index = function() return setmetatable({}, { __index = function() return noop end }) end,
})
local globals = {
    StartFindKvp = function() return -1 end, FindKvp = noop, EndFindKvp = noop,
    PlayerId = function() return 0 end, PlayerPedId = function() return 0 end, GetPlayerServerId = function() return 1 end,
    vec = vec, vec2 = vec, vec3 = vec, vec4 = vec, vector2 = vec, vector4 = vec, GetEntityCoords = function() return vec() end,
    joaat = function() return 7 end, GetHashKey = function() return 7 end,
    MySQL = setmetatable({ ready = noop, query = setmetatable({ await = function() return {} end }, { __call = noop }) },
        { __index = function() return mock end }),
    lib = mock, cache = {}, GlobalState = bag, LocalPlayer = { state = bag },
    json = json, exports = exportsStub, source = 0,
    Citizen = setmetatable({}, { __index = function() return noop end }),
    promise = { new = function() return { resolve = noop, reject = noop } end },
    vector3 = vec,
    IsDuplicityVersion = function() return SIDE == "server" end,
    GetCurrentResourceName = function() return RES end,
    GetResourceState = function() return "missing" end,
    GetConvar = function(name, default) return convars[name] or default end,
    GetConvarInt = function(_, default) return default or 0 end,
    GetResourceKvpInt = function() return 0 end,
    GetNumResources = function() return 0 end,
    GetNumResourceMetadata = function() return 0 end,
    GetResourceMetadata = function() return "1.2.0" end,
    GetGameTimer = function() return 0 end,
    GetPlayers = function() return {} end,
    GetRegisteredCommands = function() return {} end,
    LoadResourceFile = function(res, path)
        local file = io.open(res .. "/" .. path, "rb")
        local text = file and file:read("a")
        if file then file:close() end
        return text
    end,
    RegisterCommand = function(name) commands[name] = true end,
}
for name, value in pairs(globals) do _G[name] = value end
-- natives start with a verb; the modules of te_bridge (ConfigChannel = ConfigChannel or {}) have to stay nil
local VERBS = { "Add", "Get", "Set", "Is", "Register", "Trigger", "Create", "Perform", "Load", "Save", "Execute", "Does", "Wait",
    "Cancel", "Remove", "Drop", "Network", "Print", "Has", "Delete", "Stop", "Start", "Mumble", "Scan", "Ensure" }
setmetatable(_G, { __index = function(_, name)
    for _, verb in ipairs(VERBS) do
        if type(name) == "string" and name:sub(1, #verb) == verb then return noop end
    end
end })

local current = "?"
debug.sethook(function()
    -- not error(): a pcall inside the loop would catch it and go on
    print(("FAILED: %s: still running after %d instructions, a loop without an end"):format(current, LIMIT))
    print(debug.traceback())
    os.exit(1)
end, "", LIMIT)
local failures, loaded = 0, 0
for _, list in ipairs({ manifest.shared_scripts or {}, manifest[SIDE .. "_scripts"] or {} }) do
    for _, pattern in ipairs(list) do
        for _, path in ipairs(expand(pattern)) do
            current = path
            local file = path:sub(1, 1) == "@" and path:sub(2) or RES .. "/" .. path
            local chunk, broken = loadfile(file)
            if not file:find("^te_") then chunk = noop end   -- other libraries, answered by the mocks
            local ok, err = false, broken
            if chunk then ok, err = pcall(chunk) end
            if not ok then
                failures = failures + 1
                print(("FAILED: %s: %s"):format(current, tostring(err)))
            end
            loaded = loaded + 1
        end
    end
end
debug.sethook()

if failures > 0 then os.exit(1) end
print(("ok (%d files)"):format(loaded))
