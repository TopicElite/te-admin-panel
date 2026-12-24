-- te_bridge/imports/schema.lua outside of FiveM: tables, foreign columns with another type, failures per step.
-- Start from the repository root: lua5.3 src/test/lua/teschema_test.lua

local failures = 0
local function check(ok, what)
    io.write((ok and "ok   " or "FAIL ") .. what .. "\n")
    if not ok then failures = failures + 1 end
end

GetCurrentResourceName = function() return "te_mechanic" end

-- A tiny database: { [table] = { [column] = data_type } }, indexes by name, statements that fail.
local db, indexes, broken, statements
local function reset(tables)
    db, indexes, broken, statements = tables or {}, {}, {}, {}
end

local function fails(sql)
    for pattern in pairs(broken) do
        if sql:find(pattern, 1, true) then error("SQL error: " .. pattern, 0) end
    end
end

MySQL = {
    scalar = { await = function(sql, params)
        fails(sql)
        if sql:find("information_schema.TABLES", 1, true) then return db[params[1]] and 1 or 0 end
        if sql:find("information_schema.STATISTICS", 1, true) then return indexes[params[2]] and 1 or 0 end
        error("unexpected scalar " .. sql)
    end },
    query = { await = function(sql, params)
        fails(sql)
        local rows = {}
        for name, kind in pairs(db[params[1]] or {}) do rows[#rows + 1] = { name = name, type = kind:upper() } end
        return rows
    end },
    update = { await = function(sql)
        statements[#statements + 1] = sql
        fails(sql)
        local created = sql:match("^%s*CREATE TABLE `([%w_]+)`")
        if created then db[created] = { id = "int", name = "varchar" } return 0 end
        local tableName, column, kind = sql:match("ALTER TABLE `([%w_]+)` ADD COLUMN `([%w_]+)` (%a+)")
        if tableName then db[tableName][column] = kind:lower() return 0 end
        local index = sql:match("CREATE INDEX `([%w_]+)`")
        if index then indexes[index] = true return 0 end
        return 0
    end },
}

dofile("te_bridge/imports/schema.lua")

local logged
local function session()
    logged = { error = {}, warn = {}, info = {} }
    local function into(list) return function(fmt, ...) list[#list + 1] = fmt:format(...) end end
    return TESchema.new({ error = into(logged.error), warn = into(logged.warn), info = into(logged.info) })
end
local function anyLogged(level, pattern)
    for _, line in ipairs(logged[level]) do if line:find(pattern) then return true end end
    return false
end

check(TESchema.baseType("BIGINT NOT NULL DEFAULT 0") == "bigint" and TESchema.baseType("varchar(17) NULL") == "varchar"
    and TESchema.baseType("BOOLEAN") == "tinyint" and TESchema.baseType("INTEGER") == "int",
    "baseType: the type as information_schema names it")
check(TESchema.sameType("json", "json") and TESchema.sameType("json", "longtext") and TESchema.sameType("int", "int")
    and not TESchema.sameType("int", "bigint") and not TESchema.sameType("longtext", "json"),
    "sameType: json is longtext on MariaDB, other types must match")

local orders = { name = "te_x_orders", create = "CREATE TABLE `te_x_orders` (...)",
    columns = { { name = "price", definition = "INT NOT NULL DEFAULT 0" } }, required = { "id", "name", "price" } }

reset()
local s = session()
check(s:ensureTable(orders) == false and s.ok == false and anyLogged("error", "te_x_orders exists but lacks price"),
    "a new table that lacks a required column is a failure with the column named")

reset({ te_x_orders = { id = "int", name = "varchar" } })
s = session()
check(s:ensureTable(orders) and s.ok and db.te_x_orders.price == "int" and anyLogged("info", "column te_x_orders.price created"),
    "an existing table gets the missing column")

reset({ owned_vehicles = { owner = "varchar", plate = "varchar", mileage = "decimal" } })
s = session()
local ok = s:ensureColumns("owned_vehicles", {
    { name = "mileage", definition = "BIGINT NOT NULL DEFAULT 0" },
    { name = "vin", definition = "VARCHAR(17) NULL" },
}, { foreign = true })
local retyped = false
for _, sql in ipairs(statements) do if sql:find("mileage") then retyped = true end end
check(ok and s.ok and not retyped and db.owned_vehicles.mileage == "decimal" and db.owned_vehicles.vin == "varchar"
    and anyLogged("warn", "owned_vehicles.mileage is decimal, expected bigint .*another script"),
    "a foreign column with another type is kept, warned about, and the other columns still come")

reset({ owned_vehicles = { owner = "varchar" } })
broken["ADD COLUMN `wear`"] = true
s = session()
ok = s:ensureColumns("owned_vehicles", {
    { name = "wear", definition = "JSON NULL" },
    { name = "vin", definition = "VARCHAR(17) NULL" },
})
check(not ok and not s.ok and db.owned_vehicles.vin == "varchar" and #s.failures == 1
    and anyLogged("error", "column owned_vehicles.wear created failed: SQL error"),
    "one failing column is logged, the next one still runs")

reset({ owned_vehicles = { owner = "varchar" } })
broken["CREATE INDEX"] = true
s = session()
check(s:ensureIndex("owned_vehicles", { name = "idx_m", columns = "`mileage`" }) == false and s.ok
    and anyLogged("warn", "index idx_m on owned_vehicles not created"), "a failing index is only a warning")

reset()
broken["information_schema.TABLES"] = true
s = session()
check(s:ensureTable(orders) == false and not s.ok and anyLogged("error", "cannot read whether table te_x_orders exists"),
    "a database that cannot be asked is a failure, not a hang")

reset({ te_x_orders = { id = "int", name = "varchar", price = "int" } })
s = session()
check(s:ensureTable(orders) and #statements == 0, "a complete table is left alone")

reset()
broken["te_y_b"] = true
s = session()
ok = s:runStatements({
    "CREATE TABLE IF NOT EXISTS `te_y_a` (id INT)",
    "CREATE TABLE IF NOT EXISTS te_y_b (id INT)",
    "CREATE TABLE IF NOT EXISTS `te_y_c` (id INT)",
})
check(not ok and #s.failures == 1 and anyLogged("error", "table te_y_b could not be created: SQL error")
    and anyLogged("error", "1 database statement%(s%) failed %- te_mechanic stays inactive"),
    "runStatements: a failing CREATE is named, the next still runs, the closing line says inactive")
reset()
s = session()
check(s:runStatements({ "CREATE TABLE IF NOT EXISTS `te_y_a` (id INT)" }) and #logged.error == 0,
    "runStatements: all fine, nothing logged")

if failures > 0 then
    io.write(failures .. " failed\n")
    os.exit(1)
end
io.write("all passed\n")
