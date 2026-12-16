-- SQL on the owned vehicles table of the framework, for resources that query it themselves (te_garage,
-- te_mechanic). Load on the server after oxmysql:
--
--   server_scripts { '@oxmysql/lib/MySQL.lua', '@te_bridge/imports/vehicledb.lua', ... }
--
-- Queries are written with tokens that are replaced by the names of the framework (te_bridge export
-- getVehicleSchema):
--   {vehicles}  the table          ESX owned_vehicles      QBCore/Qbox player_vehicles
--   {props}     properties (JSON)  ESX vehicle             QBCore/Qbox mods
--   {stored}    parking state      ESX stored              QBCore/Qbox state   (0 out, 1 in, 2 impounded)
-- Select them with an alias (`{props} AS vehicle`, `{stored} AS stored`), then a row looks the same on every
-- framework. `owner` stays a plain column: ESX has it; on QBCore/Qbox VehicleDb.ensureOwnerColumn() adds it
-- (citizenid has a foreign key to players on Qbox, so a job vehicle "job:police" cannot live there) and
-- VehicleDb.adopt() copies citizenid into it for vehicles that other scripts created.
--
--   VehicleDb.sql(template)            the query with the names of this server (cached)
--   VehicleDb.schema()                 the table of getVehicleSchema (ESX names until te_bridge answers)
--   VehicleDb.ready(cb)                cb() once te_bridge named the table (at most 30 s)
--   VehicleDb.ownerIsOwn()             true when `owner` is our column next to the framework's owner column
--   VehicleDb.ensureOwnerColumn(cb)    adds `owner` + index on QBCore/Qbox, cb(ok)
--   VehicleDb.adopt(cb)                owner = citizenid where owner is empty (QBCore/Qbox, at most every 10 s)
--   VehicleDb.insertValues(owner, model, src)  extra columns for an INSERT: { column = value }

VehicleDb = {}

local ESX_DEFAULT = {
    framework = "esx", table = "owned_vehicles", owner = "owner", plate = "plate", props = "vehicle",
    stored = "stored", storedValue = 1, outValue = 0, impoundValue = 2,
}

local schema = nil
local cache, cached = {}, 0
local CACHE_MAX = 500   -- queries with inlined numbers (LIMIT) would grow it forever
local lastAdopt = -math.huge
local ADOPT_INTERVAL = 10000

local function quote(name)
    return "`" .. tostring(name):gsub("`", "") .. "`"
end

local function fetch()
    if schema then return schema end
    if GetResourceState("te_bridge") ~= "started" then return nil end
    local ok, result = pcall(function() return exports.te_bridge:getVehicleSchema() end)
    if ok and type(result) == "table" and result.table then
        schema = result
        cache, cached = {}, 0
    end
    return schema
end

function VehicleDb.schema()
    return fetch() or ESX_DEFAULT
end

function VehicleDb.ready(cb)
    if fetch() then return cb() end
    CreateThread(function()
        local waited = 0
        while not fetch() and waited < 30000 do
            Wait(500)
            waited = waited + 500
        end
        if not schema then
            print(("^3[%s] te_bridge named no vehicle table, using the ESX names^0"):format(GetCurrentResourceName()))
        end
        cb()
    end)
end

function VehicleDb.sql(template)
    local s = VehicleDb.schema()
    local done = cache[template]
    if done then return done end
    done = template
        :gsub("{vehicles}", quote(s.table))
        :gsub("{props}", quote(s.props))
        :gsub("{stored}", quote(s.stored))
    if schema then
        if cached >= CACHE_MAX then cache, cached = {}, 0 end
        cache[template] = done
        cached = cached + 1
    end
    return done
end

function VehicleDb.ownerIsOwn()
    return VehicleDb.schema().owner ~= "owner"
end

function VehicleDb.ensureOwnerColumn(cb)
    cb = cb or function() end
    if not VehicleDb.ownerIsOwn() then return cb(true) end
    local s = VehicleDb.schema()
    MySQL.query(
        "SELECT COLUMN_NAME AS c FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ? AND COLUMN_NAME = 'owner'",
        { s.table },
        function(rows)
            if rows and rows[1] then return VehicleDb.adopt(cb, true) end
            MySQL.query(("ALTER TABLE %s ADD COLUMN `owner` VARCHAR(64) NULL DEFAULT NULL"):format(quote(s.table)), {},
                function(result)
                    if result == nil then return cb(false) end
                    MySQL.query(("CREATE INDEX `idx_te_vehicles_owner` ON %s (`owner`)"):format(quote(s.table)), {},
                        function() VehicleDb.adopt(cb, true) end)
                end)
        end)
end

function VehicleDb.adopt(cb, force)
    cb = cb or function() end
    if not VehicleDb.ownerIsOwn() then return cb(true) end
    local now = GetGameTimer()
    if not force and now - lastAdopt < ADOPT_INTERVAL then return cb(true) end
    lastAdopt = now
    local s = VehicleDb.schema()
    MySQL.update(
        ("UPDATE %s SET `owner` = %s WHERE `owner` IS NULL AND %s IS NOT NULL"):format(quote(s.table), quote(s.owner), quote(s.owner)),
        {},
        function() cb(true) end)
end

--- Columns the framework needs on a new row besides owner, plate, props and stored. `owner` = our owner
--- value (character id or "job:<name>"), `model` = spawn name, `src` = the player who gets it (optional).
function VehicleDb.insertValues(owner, model, src)
    local s = VehicleDb.schema()
    local values = {}
    if VehicleDb.ownerIsOwn() then
        local personal = type(owner) == "string" and not owner:find("^job:")
        if personal then
            values[s.owner] = owner
            local extra = src and exports.te_bridge:getVehicleOwnerValues(src)
            if type(extra) == "table" then
                for column, value in pairs(extra) do
                    if column ~= s.owner then values[column] = value end
                end
            end
        end
    end
    if model and s.model then values[s.model] = model end
    if model and s.hash then values[s.hash] = tostring(GetHashKey(model)) end
    return values
end
