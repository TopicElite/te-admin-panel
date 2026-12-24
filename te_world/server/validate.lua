-- Checks what the panel and the editor in the game send: blips, NPCs, elevators, population. Plain Lua without
-- natives (only the text function L for the default floor label), so
-- src/test/lua/teworld_validate_test.lua can load it outside FiveM.
-- Every check returns the clean record or nil, reason.

TeWorldClean = {}

local MAP_XY = 12000.0
local Z_MIN, Z_MAX = -1000.0, 2000.0
local MAX_FLOORS = 20
local MAX_JOBS = 20
local NAME = '^[%w_%-]+$'

-- Population in percent of the single-player game (0-150) and the AI services.
TeWorldClean.PCT_MAX = 150
TeWorldClean.PERCENTS = { 'peds', 'traffic', 'parked', 'scenario' }
--- Switch in the export → column of te_world_population.
TeWorldClean.SWITCHES = {
    boats = 'boats', garbage = 'garbage', randomCops = 'random_cops',
    dispatchPolice = 'dispatch_police', dispatchAmbulance = 'dispatch_ambulance', dispatchFire = 'dispatch_fire',
}

local function num(v, minV, maxV, default)
    v = tonumber(v)
    if not v or v ~= v then return default end
    if minV and v < minV then v = minV end
    if maxV and v > maxV then v = maxV end
    return v + 0.0
end

local function str(v, maxLen)
    if v == nil then return '' end
    v = tostring(v):gsub('^%s+', ''):gsub('%s+$', '')
    if maxLen and #v > maxLen then v = v:sub(1, maxLen) end
    return v
end

local function coords(p)
    local x = num(p.x, -MAP_XY, MAP_XY)
    local y = num(p.y, -MAP_XY, MAP_XY)
    local z = num(p.z, Z_MIN, Z_MAX)
    if not (x and y and z) then return nil end
    return x, y, z
end

function TeWorldClean.blip(b)
    local x, y, z = coords(b)
    if not x then return nil, 'bad_coords' end
    return {
        title = str(b.title, 100),
        sprite = math.floor(num(b.sprite, 0, 2000, 1)),
        colour = math.floor(num(b.colour, 0, 255, 0)),
        scale = num(b.scale, 0.1, 3.0, 0.8),
        x = x, y = y, z = z,
        shortRange = b.shortRange ~= false,
        enabled = b.enabled ~= false,
    }
end

function TeWorldClean.npc(n)
    local x, y, z = coords(n)
    if not x then return nil, 'bad_coords' end
    local model = str(n.model, 64)
    if not model:match(NAME) then return nil, 'bad_model' end
    local scenario = str(n.scenario, 64)
    if scenario ~= '' and not scenario:match('^[%w_]+$') then return nil, 'bad_scenario' end
    return {
        label = str(n.label, 100), model = model,
        x = x, y = y, z = z, heading = num(n.heading, 0, 360, 0),
        scenario = scenario,
        enabled = n.enabled ~= false,
    }
end

--- "ambulance:0, police 2" → { { 'ambulance', '0' }, { 'police', '2' } }; nil when a part is broken.
local function parseJobText(text)
    local out = {}
    for part in text:gmatch('[^,;\n]+') do
        if part:match('%S') then
            local name, grade = part:match('^%s*([^%s:=]+)%s*[:=%s]?%s*(%-?%d*)%s*$')
            if not name then return nil end
            out[#out + 1] = { name, grade }
        end
    end
    return out
end

--- Job lock of a floor: { jobname = minimum grade }. Takes the table or text
--- ("ambulance:0, police 2"; without grade = 0), so panel and editor can send the same field.
--- The panel parses the text the same way (FiveMWorldService.parseJobs).
--- @return table|nil jobs (nil = everybody), string|nil reason
function TeWorldClean.jobs(v)
    local entries = {}
    if type(v) == 'string' then
        entries = parseJobText(v)
        if not entries then return nil, 'bad_jobs' end
    elseif type(v) == 'table' then
        for k, g in pairs(v) do entries[#entries + 1] = { k, g } end
    end
    local out, n = {}, 0
    for _, e in ipairs(entries) do
        local name = str(e[1], 50)
        if not name:match(NAME) then return nil, 'bad_jobs' end
        if not out[name] then n = n + 1 end
        out[name] = math.floor(num(e[2], 0, 1000, 0))
    end
    if n > MAX_JOBS then return nil, 'bad_jobs' end
    return n > 0 and out or nil
end

--- One floor; `number` is its position (for the default label). → floor | nil, reason
local function cleanFloor(f, number)
    local x, y, z = coords(f)
    if not x then return nil, 'bad_coords' end
    local jobs, reason = TeWorldClean.jobs(f.jobs)
    if reason then return nil, reason end
    local description = str(f.description, 100)
    local label = str(f.label, 60)
    return {
        label = label ~= '' and label or L('floor', number),
        description = description ~= '' and description or nil,
        x = x, y = y, z = z, heading = num(f.heading, 0, 360, 0),
        jobs = jobs,
        arrivalOnly = f.arrivalOnly == true or nil,
    }
end

function TeWorldClean.elevator(e)
    local name = str(e.name, 100)
    if name == '' then return nil, 'bad_name' end
    local floors, stops = {}, 0
    for _, f in ipairs(type(e.floors) == 'table' and e.floors or {}) do
        local floor, reason = cleanFloor(f, #floors + 1)
        if not floor then return nil, reason end
        floors[#floors + 1] = floor
        if not floor.arrivalOnly then stops = stops + 1 end
        if #floors > MAX_FLOORS then return nil, 'too_many_floors' end
    end
    if #floors < 2 then return nil, 'need_two_floors' end
    if stops == 0 then return nil, 'no_stop' end
    local direct = e.direct == true
    if direct and #floors ~= 2 then return nil, 'direct_two_floors' end
    return { name = name, floors = floors, direct = direct, enabled = e.enabled ~= false }
end

function TeWorldClean.population(p)
    local out = {}
    for _, k in ipairs(TeWorldClean.PERCENTS) do
        if p[k] == nil then return nil, 'bad_percent' end
        local v = tonumber(p[k])
        if not v or v ~= v or v < 0 or v > TeWorldClean.PCT_MAX then return nil, 'bad_percent' end
        out[k] = math.floor(v + 0.5)
    end
    for k in pairs(TeWorldClean.SWITCHES) do out[k] = p[k] == true end
    return out
end
