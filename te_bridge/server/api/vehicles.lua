-- Owned vehicle exports. Table and base columns come from the framework adapter; which optional columns
-- exist (garage, model name, nickname …) is read once from information_schema, so garage scripts that add
-- columns work without a setting. Used when present: `impound_records` (reason of an impound) and
-- `vehicle_parking` (position of a vehicle that is out).

local OPTIONAL_TABLES = { "impound_records", "vehicle_parking" }
local GARAGE_COLUMNS  = { "garage_id", "garage", "parking" }
local IMPOUNDED_VALUE = 2

local schema  = nil   -- { [table] = { [column] = true } }
local waiting = nil   -- callbacks while the probe runs

local function vehicleSchema()
    local adapter = Framework.get()
    return adapter and adapter.vehicles or nil
end

--- cb(columns) once the columns are known; cb(nil) without framework or database.
local function withSchema(cb)
    if schema then return cb(schema) end
    local spec = vehicleSchema()
    if not spec then return cb(nil) end
    if waiting then waiting[#waiting + 1] = cb return end
    waiting = { cb }
    local tables = { spec.table, table.unpack(OPTIONAL_TABLES) }
    Db.query(
        "SELECT TABLE_NAME AS t, COLUMN_NAME AS c FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME IN (?, ?, ?)",
        tables,
        function(rows)
            local found = {}
            for _, row in ipairs(rows or {}) do
                found[row.t] = found[row.t] or {}
                found[row.t][row.c] = true
            end
            if found[spec.table] then
                schema = found
            else
                errorPrint("table %s not found in the game database", spec.table)
            end
            local list = waiting
            waiting = nil
            for _, fn in ipairs(list) do fn(schema) end
        end
    )
end

local function quote(name)
    return "`" .. name:gsub("`", "") .. "`"
end

local function firstPresent(columns, candidates)
    for _, name in ipairs(candidates) do
        if name and columns[name] then return name end
    end
    return nil
end

--- Column the running garage script reads the garage from (area garage), else the first one the table has.
local function garageColumn(own)
    local provider = Integrations.get("garage")
    return firstPresent(own, { provider and provider.garageColumn or false, table.unpack(GARAGE_COLUMNS) })
end

--- withSchema for a write of the garage: a garage script adds its column on its first start, which can be after the
--- names were read; without it the vehicle would land in a column that script never looks at.
local function withGarageColumn(cb)
    withSchema(function(columns)
        local spec, provider = vehicleSchema(), Integrations.get("garage")
        local wanted = provider and provider.garageColumn
        if not columns or not spec or not wanted or columns[spec.table][wanted] then return cb(columns) end
        schema = nil
        withSchema(cb)
    end)
end

local function affected(result)
    if type(result) == "number" then return result end
    if type(result) == "table" then return tonumber(result.affectedRows) or 0 end
    return 0
end

local function trimPlate(plate)
    return tostring(plate or ""):match("^%s*(.-)%s*$")
end

--- Removes the vehicle with this plate from the world through the area garage, so a garage script
--- clears its own tracking; without one all vehicles are searched (needs OneSync).
local function removeWorldVehicle(plate)
    local handled, removed = Integrations.call("garage", "removeWorldVehicle", trimPlate(plate):upper())
    return handled and removed ~= false
end

--- cb(taken, err) like Lookup.count
local function isPlateTaken(plate, cb)
    local spec = vehicleSchema()
    if not spec then return cb(nil, "failed") end
    -- TRIM: FiveM pads plates with spaces depending on the source. It costs the index, hence the cache.
    Lookup.count(
        "plate:" .. tostring(plate):upper(),
        ("SELECT COUNT(*) AS cnt FROM %s WHERE TRIM(%s) = ?"):format(quote(spec.table), quote(spec.plate)),
        { trimPlate(plate) },
        cb
    )
end

local function modelName(row, props)
    local name = row.modelName or row.vehicleName or row.model or ""
    if name == "" and type(props) == "table" and type(props.model) == "string" and not props.model:match("^%d+$") then
        name = props.model
    end
    return name
end

local function status(spec, stored)
    stored = tonumber(stored) or 0
    if stored == IMPOUNDED_VALUE then return "impound" end
    if stored == spec.storedValue then return "stored" end
    return "out"
end

--- cb(list) with { plate, model, type, status = stored|out|impound, garage, place, impoundReason, position }
--- Lets the garage script say where a stored or impounded vehicle can be collected: a vehicle without a garage of
--- that script may still be offered in some or all of its garages, which the raw column cannot tell. Sets
--- entry.place (text for the player) and, when the script names one, entry.garage. Global for the tests.
function Vehicles_describe(entry, row)
    if entry.status == "out" then return entry end
    local handled, where = Integrations.call("garage", "describeVehicle", {
        plate = entry.plate, type = entry.type, status = entry.status, garage = row.garage,
        legacyGarage = row.legacyGarage, legacyJob = row.legacyJob, impoundGarage = row.impoundGarage,
    })
    if handled and type(where) == "table" then
        if type(where.garage) == "string" and where.garage ~= "" then entry.garage = where.garage end
        if type(where.place) == "string" and where.place ~= "" then entry.place = where.place end
    end
    return entry
end

local function getOwnedVehicles(characterId, cb)
    withSchema(function(columns)
        local spec = vehicleSchema()
        if not columns or not spec then return cb({}) end
        local own = columns[spec.table]
        local select = {
            "v." .. quote(spec.plate) .. " AS plate",
            "v." .. quote(spec.props) .. " AS props",
            "v." .. quote(spec.stored) .. " AS stored",
        }
        local function optional(column, alias)
            if column and own[column] then select[#select + 1] = ("v.%s AS %s"):format(quote(column), alias) end
        end
        optional(spec.type, "vehicleType")
        local column = garageColumn(own)
        optional(column, "garage")
        -- the framework's own column next to a garage script's: vehicles other scripts add name their garage only there
        for _, other in ipairs({ "garage", "parking" }) do
            if other ~= column and own[other] then optional(other, "legacyGarage") break end
        end
        optional("job", "legacyJob")
        optional("model_name", "modelName")
        optional("vehiclename", "vehicleName")
        optional(spec.model, "model")

        local joins = {}
        local impound = columns.impound_records
        if impound and impound.plate and impound.reason then
            select[#select + 1] = "ir.reason AS impoundReason"
            if impound.garage_id then select[#select + 1] = "ir.garage_id AS impoundGarage" end
            joins[#joins + 1] = ("LEFT JOIN impound_records ir ON ir.plate = v.%s"):format(quote(spec.plate))
        end
        local parking = columns.vehicle_parking
        if parking and parking.tuning and parking.posX then
            select[#select + 1] = "vp.posX AS posX, vp.posY AS posY, vp.posZ AS posZ"
            joins[#joins + 1] = ("LEFT JOIN vehicle_parking vp ON TRIM(JSON_UNQUOTE(JSON_EXTRACT(vp.tuning, '$[0]'))) = TRIM(v.%s)"):format(quote(spec.plate))
        end

        local sql = ("SELECT %s FROM %s v %s WHERE v.%s = ?"):format(
            table.concat(select, ", "), quote(spec.table), table.concat(joins, " "), quote(spec.owner))
        Db.query(sql, { characterId }, function(rows)
            local list = {}
            for _, row in ipairs(rows or {}) do
                local ok, props = pcall(json.decode, row.props or "")
                props = ok and props or nil
                local vehicleStatus = status(spec, row.stored)
                local entry = {
                    plate         = row.plate or "",
                    model         = modelName(row, props),
                    type          = row.vehicleType or "car",
                    status        = vehicleStatus,
                    garage        = row.garage,
                    impoundReason = row.impoundReason,
                    position      = (vehicleStatus == "out" and row.posX)
                        and { x = tonumber(row.posX), y = tonumber(row.posY), z = tonumber(row.posZ) } or nil,
                }
                Vehicles_describe(entry, row)
                list[#list + 1] = entry
            end
            cb(list)
        end)
    end)
end

--- Properties of a new vehicle with what the caller left out. Without stored colours the game rolls new ones each
--- time the vehicle is created (preview, every take-out), so a row always gets some (VehicleLook). Extras and livery
--- stay with the caller: which ones a model has only a client can tell.
local function newVehicleProps(data)
    local props = {}
    for key, value in pairs(data.props or { model = data.model, plate = data.plate }) do props[key] = value end
    VehicleLook.complete(props)
    local defaults = { dirtLevel = 0.0, fuelLevel = 100.0, bodyHealth = 1000.0, engineHealth = 1000.0, tankHealth = 1000.0 }
    for key, value in pairs(defaults) do
        if props[key] == nil then props[key] = value end
    end
    return props
end

--- Adds a vehicle to the character loaded by `src`, stored in its garage. Missing colours and condition are filled in.
--- data = { plate, props (table), model, type, garage, nickname }; garage goes into the column the running garage
--- script reads. cb(ok, err)
local function addOwnedVehicle(src, data, cb)
    cb = cb or function() end
    withGarageColumn(function(columns)
        local spec = vehicleSchema()
        local owner = Framework.call("vehicleOwnerValues", src)
        if not columns or not spec then return cb(false, "no framework or vehicle table") end
        if not owner then return cb(false, "character not loaded") end
        local own = columns[spec.table]

        local names, values = {}, {}
        local function put(column, value)
            if column and own[column] and value ~= nil then
                names[#names + 1] = quote(column)
                values[#values + 1] = value
            end
        end
        for column, value in pairs(owner) do put(column, value) end
        put(spec.plate, data.plate)
        put(spec.props, json.encode(newVehicleProps(data)))
        put(spec.stored, spec.storedValue)
        put(spec.type or "type", data.type)
        put(garageColumn(own), data.garage)
        put(spec.model, data.model)
        put("hash", data.model and GetHashKey(data.model) or nil)
        put("model_name", data.model)
        put("vehiclename", data.model)
        put(firstPresent(own, { "nickname", "custom_name" }), data.nickname)

        local placeholders = string.rep("?", #names, ", ")
        Db.query(
            ("INSERT INTO %s (%s) VALUES (%s)"):format(quote(spec.table), table.concat(names, ", "), placeholders),
            values,
            function(result) cb(result ~= nil and affected(result) > 0) end
        )
    end)
end

--- Marks the vehicle as parked in and removes it from the world. cb(ok)
local function storeVehicle(plate, cb)
    cb = cb or function() end
    withSchema(function(columns)
        local spec = vehicleSchema()
        if not columns or not spec then return cb(false) end
        Db.query(
            ("UPDATE %s SET %s = ? WHERE %s = ?"):format(quote(spec.table), quote(spec.stored), quote(spec.plate)),
            { spec.storedValue, plate },
            function(result)
                if affected(result) == 0 then return cb(false) end
                if columns.vehicle_parking and columns.vehicle_parking.tuning then
                    Db.query(
                        "DELETE FROM vehicle_parking WHERE TRIM(JSON_UNQUOTE(JSON_EXTRACT(tuning, '$[0]'))) = TRIM(?)",
                        { plate }
                    )
                end
                -- without this the vehicle would stay drivable in the world
                removeWorldVehicle(plate)
                cb(true)
            end
        )
    end)
end

--- Deletes the vehicle of a character and removes it from the world. cb(ok)
local function deleteOwnedVehicle(characterId, plate, cb)
    cb = cb or function() end
    withSchema(function(columns)
        local spec = vehicleSchema()
        if not columns or not spec then return cb(false) end
        Db.query(
            ("DELETE FROM %s WHERE %s = ? AND %s = ?"):format(quote(spec.table), quote(spec.owner), quote(spec.plate)),
            { characterId, plate },
            function(result)
                local ok = affected(result) > 0
                if ok then removeWorldVehicle(plate) end
                cb(ok)
            end
        )
    end)
end

--- Garage names already used in the garage column of the vehicle table (ESX `parking`, QB `garage`,
--- or `garage_id`), for a choice without a garage script that lists its garages.
--- cb({ column = name or nil, names = { ... } }); column nil = the table has no garage column.
local function getGarageNames(cb)
    withSchema(function(columns)
        local spec = vehicleSchema()
        local column = columns and spec and garageColumn(columns[spec.table])
        if not column then return cb({ column = nil, names = {} }) end
        Db.query(
            ("SELECT DISTINCT %s AS g FROM %s WHERE %s IS NOT NULL AND %s <> '' ORDER BY g LIMIT 200")
                :format(quote(column), quote(spec.table), quote(column), quote(column)),
            {},
            function(rows)
                local names = {}
                for _, row in ipairs(rows or {}) do names[#names + 1] = tostring(row.g) end
                cb({ column = column, names = names })
            end
        )
    end)
end

--- Names of the owned vehicles table for scripts that query it themselves (garage, mechanic):
--- { framework, table, owner, plate, props, stored, storedValue = 1, outValue = 0, impoundValue = 2,
---   model?, hash?, garage?, type? } — model/hash: columns with the model name and hash (QBCore/Qbox), props:
--- JSON of the vehicle properties (ESX `vehicle`, QBCore `mods`). nil while no framework is detected.
--- Names only ever go into SQL quoted; values always as parameters.
local function getVehicleSchema()
    local adapter = Framework.get()
    local spec = adapter and adapter.vehicles
    if not spec then return nil end
    local copy = { framework = adapter.name, outValue = 0, impoundValue = IMPOUNDED_VALUE }
    for key, value in pairs(spec) do copy[key] = value end
    return copy
end

--- Owner columns of a new owned vehicle for the character loaded by `src` (ESX `{ owner }`, QBCore/Qbox
--- `{ citizenid, license }`); nil while no character is loaded.
local function getVehicleOwnerValues(src)
    return Framework.call("vehicleOwnerValues", tonumber(src))
end

Vehicles = { store = storeVehicle }

exports("isPlateTaken",       isPlateTaken)
exports("getOwnedVehicles",   getOwnedVehicles)
exports("addOwnedVehicle",    addOwnedVehicle)
exports("storeVehicle",       storeVehicle)
exports("deleteOwnedVehicle", deleteOwnedVehicle)
exports("removeWorldVehicle", removeWorldVehicle)
exports("getGarageNames",     getGarageNames)
exports("getVehicleSchema",   getVehicleSchema)
exports("getVehicleOwnerValues", getVehicleOwnerValues)
