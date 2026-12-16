-- Records in the database: rows → records, records → rows, the population row.

TeWorld = TeWorld or {}

local PERCENTS, SWITCHES = TeWorldClean.PERCENTS, TeWorldClean.SWITCHES

TeWorld.TABLES = { blip = 'te_world_blips', npc = 'te_world_npcs', elevator = 'te_world_elevators' }

local function bool(v) return v == true or v == 1 or v == '1' end

local ROW = {}
function ROW.blip(r)
    return { id = r.id, title = r.title, sprite = r.sprite, colour = r.colour, scale = r.scale,
             x = r.x, y = r.y, z = r.z, shortRange = bool(r.short_range), enabled = bool(r.enabled) }
end
function ROW.npc(r)
    return { id = r.id, label = r.label, model = r.model, x = r.x, y = r.y, z = r.z,
             heading = r.heading, scenario = r.scenario or '', enabled = bool(r.enabled) }
end
function ROW.elevator(r)
    local ok, floors = pcall(json.decode, r.floors or '[]')
    return { id = r.id, name = r.name, floors = (ok and type(floors) == 'table') and floors or {},
             direct = bool(r.direct), enabled = bool(r.enabled) }
end

local function populationOf(r)
    local v = {}
    for _, k in ipairs(PERCENTS) do v[k] = tonumber(r[k]) or 0 end
    for k, col in pairs(SWITCHES) do v[k] = bool(r[col]) end
    return v
end

--- Each writer stores record `v`: an UPDATE of `id` or, without `id`, an INSERT. → id
local WRITE = {}
function WRITE.blip(v, actor, id)
    local p = { v.title, v.sprite, v.colour, v.scale, v.x, v.y, v.z, v.shortRange and 1 or 0, v.enabled and 1 or 0, actor }
    if id then
        p[#p + 1] = id
        MySQL.update.await('UPDATE te_world_blips SET title=?, sprite=?, colour=?, scale=?, x=?, y=?, z=?, short_range=?, enabled=?, updated_by=? WHERE id=?', p)
        return id
    end
    return MySQL.insert.await('INSERT INTO te_world_blips (title, sprite, colour, scale, x, y, z, short_range, enabled, updated_by) VALUES (?,?,?,?,?,?,?,?,?,?)', p)
end
function WRITE.npc(v, actor, id)
    local p = { v.label, v.model, v.x, v.y, v.z, v.heading, v.scenario, v.enabled and 1 or 0, actor }
    if id then
        p[#p + 1] = id
        MySQL.update.await('UPDATE te_world_npcs SET label=?, model=?, x=?, y=?, z=?, heading=?, scenario=?, enabled=?, updated_by=? WHERE id=?', p)
        return id
    end
    return MySQL.insert.await('INSERT INTO te_world_npcs (label, model, x, y, z, heading, scenario, enabled, updated_by) VALUES (?,?,?,?,?,?,?,?,?)', p)
end
function WRITE.elevator(v, actor, id)
    local p = { v.name, json.encode(v.floors), v.direct and 1 or 0, v.enabled and 1 or 0, actor }
    if id then
        p[#p + 1] = id
        MySQL.update.await('UPDATE te_world_elevators SET name=?, floors=?, direct=?, enabled=?, updated_by=? WHERE id=?', p)
        return id
    end
    return MySQL.insert.await('INSERT INTO te_world_elevators (name, floors, direct, enabled, updated_by) VALUES (?,?,?,?,?)', p)
end

--- All records of the three tables: { blip = { [id] = record }, npc = …, elevator = … }.
function TeWorld.loadRecords()
    local data = { blip = {}, npc = {}, elevator = {} }
    for kind, t in pairs(TeWorld.TABLES) do
        for _, r in ipairs(MySQL.query.await(('SELECT * FROM `%s`'):format(t)) or {}) do
            local v = ROW[kind](r)
            data[kind][v.id] = v
        end
    end
    return data
end

--- → id of the stored record
function TeWorld.writeRecord(kind, v, actor, id)
    return WRITE[kind](v, actor, id)
end

function TeWorld.deleteRecord(kind, id)
    MySQL.update.await(('DELETE FROM `%s` WHERE id = ?'):format(TeWorld.TABLES[kind]), { id })
end

--- The population row, created with the first values of a new installation (the single-player game,
--- 100 %); an existing row stays. → values | nil
function TeWorld.loadPopulation()
    local first = TeWorldRules.FIRST_POPULATION
    MySQL.insert.await('INSERT IGNORE INTO te_world_population (id, peds, traffic, parked, scenario, updated_by) VALUES (1, ?, ?, ?, ?, ?)',
        { first.peds, first.traffic, first.parked, first.scenario, 'te_world:start' })
    -- The convar only takes effect at the server start; the panel shows it next to the percentages.
    MySQL.update.await('UPDATE te_world_population SET onesync_population = ?, updated_at = updated_at WHERE id = 1',
        { GetConvar('onesync_population', 'true') })
    local r = MySQL.single.await('SELECT * FROM te_world_population WHERE id = 1')
    return r and populationOf(r) or nil
end

--- Stores checked population values `v`; `who` lands in updated_by.
function TeWorld.savePopulation(v, who)
    local p = { v.peds, v.traffic, v.parked, v.scenario }
    local sets = { 'peds=?', 'traffic=?', 'parked=?', 'scenario=?' }
    for k, col in pairs(SWITCHES) do
        sets[#sets + 1] = col .. '=?'
        p[#p + 1] = v[k] and 1 or 0
    end
    sets[#sets + 1] = 'updated_by=?'
    p[#p + 1] = who
    MySQL.update.await('UPDATE te_world_population SET ' .. table.concat(sets, ', ') .. ' WHERE id = 1', p)
end
