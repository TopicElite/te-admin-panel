-- Issuing and revoking licenses through the area licenses of te_bridge: QBCore/Qbox metadata and esx_license.
-- Start from the repository root: lua5.3 src/test/lua/bridge_licenses_test.lua

local failures = 0
local function check(ok, what)
    io.write((ok and "ok   " or "FAIL ") .. what .. "\n")
    if not ok then failures = failures + 1 end
end

local fx = dofile("src/test/lua/fx_exports.lua")
local providers, exported, current = {}, {}, nil
Integrations = {
    IS_SERVER = true,
    area = function() end,
    provide = function(_, provider) providers[provider.id] = provider end,
    get = function() return current end,
    call = function(_, fn, ...)
        if not current or not current[fn] then return false end
        local r = table.pack(pcall(current[fn], ...))
        if not r[1] then return false end
        return true, table.unpack(r, 2, r.n)
    end,
}
local resources = { te_bridge = { getSourceByCharacterId = function(_, id) return id == "CHAR7" and 7 or nil end } }
exports = setmetatable({}, {
    __call = function(_, name, fn) exported[name] = fx.cross(fn) end,
    __index = function(_, name) return resources[name] end,
})
GetCurrentResourceName = function() return "te_bridge" end
local qbox = false
GetResourceState = function(name) return name == "qbx_core" and qbox and "started" or "missing" end

local metadata = { licences = { driver = true, weapon = false }, hunger = 50 }
local player = { PlayerData = { metadata = metadata }, Functions = { SetMetaData = function(key, value) metadata[key] = value end } }
FrameworkObject = { get = function() return { Functions = { GetPlayer = function(src) return src == 7 and player or nil end } } end }
resources.qbx_core = { GetPlayer = function(_, src) return src == 7 and player or nil end }

-- esx_license: no answer at all about a type it does not know
local held, added = {}, 0
promise = { new = function()
    return { state = 0, resolve = function(self, v)
        if self.state == 0 then self.state, self.value = 1, v end
    end }
end }
Citizen = { Await = function(p) return p.value end }
SetTimeout = function() end
TriggerEvent = function(name, _, kind, cb)
    if name == "esx_license:checkLicense" then cb(held[kind] == true)
    elseif kind == "unknown" then return
    elseif name == "esx_license:addLicense" then held[kind] = true added = added + 1 cb(1)
    elseif name == "esx_license:removeLicense" then held[kind] = nil cb(1) end
end

dofile("te_bridge/integrations/areas/licenses.lua")
local grant, revoke, has = exported.grantLicense, exported.revokeLicense, exported.hasLicense

local function refused(why, ok, reason) return ok == false and reason == why end

for _, name in ipairs({ "qb-core", "qbx_core" }) do
    qbox, current = name == "qbx_core", providers.qbcore
    metadata.licences = { driver = true, weapon = false }
    check(grant(7, "hunting") == true and has(7, "hunting") == true, name .. ": issued")
    check(metadata.licences.driver == true and metadata.licences.weapon == false, name .. ": the other licenses stay")
    check(revoke("CHAR7", "hunting") == true and has(7, "hunting") == false, name .. ": revoked by character id")
    check(refused("offline", grant("CHAR8", "hunting")) and refused("offline", grant(8, "hunting")), name .. ": offline")
end

current = providers.esx_license
check(grant(7, "hunting") == true and has(7, "hunting") == true, "esx_license: issued")
check(grant(7, "hunting") == true and added == 1, "esx_license: twice is one row")
check(revoke(7, "hunting") == true and has(7, "hunting") == false, "esx_license: revoked")
check(refused("refused", grant(7, "unknown")), "esx_license: a type it does not know is refused")
check(refused("offline", grant("CHAR8", "hunting")), "esx_license: offline")

current = { id = "export:my:Has", has = function() return true end }
check(refused("unsupported", grant(7, "hunting")) and refused("unsupported", revoke(7, "hunting")), "a script that only answers: unsupported")
current = nil
check(refused("unsupported", grant(7, "hunting")), "no license script: unsupported")
check(refused("invalid", grant(nil, "hunting")) and refused("invalid", grant(7)), "invalid arguments")

if failures > 0 then
    io.write(failures .. " failed\n")
    os.exit(1)
end
io.write("all passed\n")
