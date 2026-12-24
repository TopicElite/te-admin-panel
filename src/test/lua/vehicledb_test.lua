-- te_bridge/imports/vehicledb.lua outside of FiveM: tokens, owner column and insert values per framework.
-- Start from the repository root: lua5.3 src/test/lua/vehicledb_test.lua

local fx = dofile("src/test/lua/fx_exports.lua")   -- calls between resources lose what FiveM loses
local failures = 0
local function check(ok, what)
    io.write((ok and "ok   " or "FAIL ") .. what .. "\n")
    if not ok then failures = failures + 1 end
end

local bridgeSchema, ownerValues, queries, bridgeState = nil, nil, {}, "started"
GetResourceState = function() return bridgeState end
GetCurrentResourceName = function() return "te_garage" end
GetGameTimer = function() return 100000 end
GetHashKey = function(model) return #model end
CreateThread = function(fn) fn() end
Wait = function() end
exports = fx.exports({ te_bridge = {
    getVehicleSchema = function() return bridgeSchema end,
    getVehicleOwnerValues = function() return ownerValues end,
} })
local function record(sql, params, cb)
    queries[#queries + 1] = sql
    if cb then cb({}) end
end
MySQL = { query = record, update = record }
local printed = {}
print = function(text) printed[#printed + 1] = text end

local function load(schema)
    bridgeSchema, queries, printed = schema, {}, {}
    dofile("te_bridge/imports/vehicledb.lua")
end

local QB = { framework = "qbcore", table = "player_vehicles", owner = "citizenid", plate = "plate", props = "mods",
    stored = "state", model = "vehicle", hash = "hash", storedValue = 1, outValue = 0, impoundValue = 2 }
local ESX = { framework = "esx", table = "owned_vehicles", owner = "owner", plate = "plate", props = "vehicle",
    stored = "stored", storedValue = 1, outValue = 0, impoundValue = 2 }

load(ESX)
local template = "SELECT plate, {props} AS vehicle, {stored} AS stored FROM {vehicles} v WHERE v.{stored} = 1"
check(VehicleDb.sql(template) == "SELECT plate, `vehicle` AS vehicle, `stored` AS stored FROM `owned_vehicles` v WHERE v.`stored` = 1",
    "esx: tokens become the ESX names")
check(VehicleDb.ownerIsOwn() == false, "esx: owner is the framework's column")
local adopted = false
VehicleDb.ensureOwnerColumn(function(ok) adopted = ok end)
check(adopted and #queries == 0, "esx: no owner column is added")
local values = VehicleDb.insertValues("char1:abc", "adder", 7)
check(next(values) == nil, "esx: no extra insert columns")

load(QB)
check(VehicleDb.sql(template) == "SELECT plate, `mods` AS vehicle, `state` AS stored FROM `player_vehicles` v WHERE v.`state` = 1",
    "qbcore: tokens become the QBCore names")
check(VehicleDb.ownerIsOwn() == true, "qbcore: owner is our own column")
VehicleDb.ensureOwnerColumn(function() end)
check(queries[2] and queries[2]:find("ALTER TABLE `player_vehicles` ADD COLUMN `owner`", 1, true)
    and queries[#queries]:find("SET `owner` = `citizenid` WHERE `owner` IS NULL", 1, true),
    "qbcore: owner is added and filled from citizenid")
queries = {}
VehicleDb.adopt()
check(#queries == 0, "qbcore: adopt runs at most every 10 s")

ownerValues = { citizenid = "ABC123", license = "license:1" }
values = VehicleDb.insertValues("ABC123", "adder", 7)
check(values.citizenid == "ABC123" and values.license == "license:1" and values.vehicle == "adder" and values.hash == "5",
    "qbcore: a personal vehicle gets citizenid, license, model and hash")
values = VehicleDb.insertValues("job:police", "police", nil)
check(values.citizenid == nil and values.vehicle == "police", "qbcore: a job vehicle has no citizenid (foreign key on Qbox)")

load(nil)
bridgeState = "stopped"
check(VehicleDb.sql("FROM {vehicles}") == "FROM `owned_vehicles`", "without te_bridge the ESX names are used")
local readyCalled = false
VehicleDb.ready(function() readyCalled = true end)
check(readyCalled and printed[1] and printed[1]:find("ESX names", 1, true), "ready gives up and says so")

if failures > 0 then
    io.write(failures .. " failed\n")
    os.exit(1)
end
io.write("all passed\n")
