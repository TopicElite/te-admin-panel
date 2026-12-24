-- ESX adapter (es_extended, Legacy). Character id = users.identifier, its slot from CharacterKey.

local NAME = "esx"
-- ESX.Items of the cached copy (FrameworkObject) is frozen; ESX loads its items only at its start anyway
local ESX_ITEMS_MAX_AGE_MS = 60000

local function core()
    return FrameworkObject.get("esx")
end

local function xPlayer(src)
    return core().GetPlayerFromId(tonumber(src))
end

local function character(x)
    if not x then return nil end
    local id = x.identifier
    local first = x.get and x.get("firstName") or nil
    local last  = x.get and x.get("lastName") or nil
    local name  = x.getName and x.getName() or x.name
    return {
        id        = id,
        slot      = CharacterKey.slot(id),
        firstName = first,
        lastName  = last,
        name      = name,
    }
end

local adapter = {
    name     = NAME,
    resource = "es_extended",
    accounts = { cash = "money", bank = "bank", black = "black_money" },
    vehicles = {
        table  = "owned_vehicles",
        owner  = "owner",
        plate  = "plate",
        props  = "vehicle",
        stored = "stored",
        type   = "type",
        -- 1 = in the garage, 0 = out; other values of garage scripts (2 = impounded) are read as they come
        storedValue = 1,
    },
}

function adapter.getCharacter(src)
    return character(xPlayer(src))
end

--- Play time of the character in minutes: getPlayTime() of ESX Legacy (seconds), else the metadata
--- `totalplaytime` (minutes) some multicharacter scripts keep; nil when neither exists.
function adapter.getPlaytime(src)
    local x = xPlayer(src)
    if not x then return nil end
    if x.getPlayTime then
        local seconds = tonumber(x.getPlayTime())
        if seconds then return seconds / 60 end
    end
    local minutes
    if x.getMeta then minutes = x.getMeta("totalplaytime")
    elseif x.getMetaData then minutes = x.getMetaData("totalplaytime") end
    return tonumber(minutes)
end

function adapter.getSourceByCharacterId(id)
    local x = core().GetPlayerFromIdentifier(id)
    return x and tonumber(x.source) or nil
end

function adapter.getLoadedSources()
    local list = {}
    for _, x in pairs(core().GetExtendedPlayers()) do list[#list + 1] = tonumber(x.source) end
    return list
end

function adapter.getJob(src)
    local x = xPlayer(src)
    local job = x and (x.getJob and x.getJob() or x.job)
    if not job then return nil end
    return { name = job.name, label = job.label, grade = tonumber(job.grade) or 0, gradeLabel = job.grade_label,
        gradeName = job.grade_name, boss = job.grade_name == "boss", onDuty = job.onDuty ~= false }
end

function adapter.setJob(src, name, grade)
    local x = xPlayer(src)
    if not x then return false, "character not loaded" end
    x.setJob(name, grade)
    return true
end

function adapter.jobExists(name, grade)
    return core().DoesJobExist(name, grade) == true
end

--- ESX keeps `grades` with the grade as TEXT key ("0", "1", …); here a sorted list.
function adapter.getJobs()
    local list = {}
    for key, job in pairs(core().GetJobs() or {}) do
        local grades = {}
        for gradeKey, g in pairs(job.grades or {}) do
            local nr = tonumber(g.grade) or tonumber(gradeKey)
            if nr then
                grades[#grades + 1] = { grade = nr, name = g.name or "", label = g.label or g.name or "", salary = tonumber(g.salary) }
            end
        end
        table.sort(grades, function(a, b) return a.grade < b.grade end)
        list[#list + 1] = {
            name = job.name or key, label = job.label or key, grades = grades,
            whitelisted = job.whitelisted == true or tonumber(job.whitelisted) == 1,
        }
    end
    return list
end

--- Duty flag of the current job (ESX Legacy keeps it in job.onDuty, setJob takes it as third value).
function adapter.setDuty(src, on)
    local x = xPlayer(src)
    if not x then return false, "character not loaded" end
    local job = x.getJob and x.getJob() or x.job
    if not job then return false, "no job" end
    x.setJob(job.name, job.grade, on == true)
    return true
end

local function fullName(row)
    local full = ((row.firstname or "") .. " " .. (row.lastname or "")):gsub("^%s+", ""):gsub("%s+$", "")
    return full ~= "" and full or nil
end

--- Names of characters from the database, offline included: { [id] = name } | nil. ids = a list that is not empty.
function adapter.characterNames(ids)
    local rows = Db.await(("SELECT identifier, firstname, lastname FROM users WHERE identifier IN (%s)")
        :format(("?,"):rep(#ids):sub(1, -2)), ids)
    if not rows then return nil end
    local out = {}
    for _, r in ipairs(rows) do out[r.identifier] = fullName(r) end
    return out
end

--- Everybody with the job, offline included: { { id, name, grade } } | nil
function adapter.jobEmployees(name)
    local rows = Db.await("SELECT identifier, firstname, lastname, job_grade AS grade FROM users WHERE job = ? LIMIT 500", { name })
    if not rows then return nil end
    local out = {}
    for i, r in ipairs(rows) do
        out[i] = { id = r.identifier, name = fullName(r) or r.identifier, grade = tonumber(r.grade) or 0 }
    end
    return out
end

-- Jobs of a job creator: ESX keeps them in `jobs`/`job_grades` and reads them again on RefreshJobs().

--- Members of a job per grade from the database: { [grade] = count } | nil. skip = character ids left out (the
--- online characters: ESX saves their job late, getJobMembers counts them live).
function adapter.jobMembers(name, skip)
    local sql, values = "SELECT job_grade AS grade, COUNT(*) AS c FROM users WHERE job = ?", { name }
    if type(skip) == "table" and #skip > 0 then
        sql = sql .. (" AND identifier NOT IN (%s)"):format(("?,"):rep(#skip):sub(1, -2))
        for _, id in ipairs(skip) do values[#values + 1] = id end
    end
    local rows = Db.await(sql .. " GROUP BY job_grade", values)
    if not rows then return nil end
    local out = {}
    for _, r in ipairs(rows) do out[tonumber(r.grade) or 0] = tonumber(r.c) or 0 end
    return out
end

--- Creates or changes a job. def = { name, label, whitelisted, grades = { { grade, name, label, salary } } },
--- map = { [old grade] = new grade } moves the members (database and online) in the same step.
function adapter.saveJob(def, map)
    local queries = {
        { query = "INSERT INTO jobs (name, label, whitelisted) VALUES (?, ?, ?) ON DUPLICATE KEY UPDATE label = VALUES(label), whitelisted = VALUES(whitelisted)",
          values = { def.name, def.label, def.whitelisted and 1 or 0 } },
        -- job_grades has no unique key on (job_name, grade): delete and write again
        { query = "DELETE FROM job_grades WHERE job_name = ?", values = { def.name } },
    }
    for _, g in ipairs(def.grades) do
        queries[#queries + 1] = {
            query = "INSERT INTO job_grades (job_name, grade, name, label, salary, skin_male, skin_female) VALUES (?, ?, ?, ?, ?, '{}', '{}')",
            values = { def.name, g.grade, g.name, g.label, g.salary },
        }
    end
    local cases = JobRemap.cases(map)
    if cases then
        queries[#queries + 1] = {
            query = ("UPDATE users SET job_grade = CASE job_grade %s END WHERE job = ? AND job_grade IN (%s)"):format(cases.when, cases.list),
            values = { def.name },
        }
    end
    if not Db.transaction(queries) then return false, "db_error" end
    core().RefreshJobs()
    -- label and salary live in memory, and members may have a new grade
    for _, x in pairs(core().GetExtendedPlayers("job", def.name)) do
        local old = tonumber(x.job.grade) or 0
        local grade = (map and map[old]) or old
        if core().DoesJobExist(def.name, grade) then x.setJob(def.name, grade) end
    end
    return true
end

function adapter.deleteJob(name)
    local ok = Db.transaction({
        { query = "DELETE FROM job_grades WHERE job_name = ?", values = { name } },
        { query = "DELETE FROM jobs WHERE name = ?", values = { name } },
    })
    if not ok then return false, "db_error" end
    core().RefreshJobs()
    return true
end

function adapter.registerUsableItem(item, fn)
    core().RegisterUsableItem(item, function(src) fn(tonumber(src)) end)
    return true
end

function adapter.getMoney(src, account)
    local x = xPlayer(src)
    if not x then return nil end
    local acc = x.getAccount(account)
    return acc and tonumber(acc.money) or nil
end

local function withPlayer(src, fn)
    local x = xPlayer(src)
    if not x then return false, "character not loaded" end
    fn(x)
    return true
end

function adapter.addMoney(src, account, amount, reason)
    return withPlayer(src, function(x) x.addAccountMoney(account, amount, reason or "te_bridge") end)
end

-- ESX returns nothing from removeAccountMoney/removeInventoryItem and lets an account go below zero: only the
-- balance before and after tells whether something was really taken.
local function balance(x, account)
    local acc = x.getAccount(account)
    return acc and tonumber(acc.money) or nil
end

function adapter.removeMoney(src, account, amount, reason)
    local x = xPlayer(src)
    if not x then return false, "character not loaded" end
    local before = balance(x, account)
    if not before or before < amount then return false, "not enough money" end
    x.removeAccountMoney(account, amount, reason or "te_bridge")
    if amount > 0 and (balance(x, account) or before) > before - amount then return false, "refused by es_extended" end
    return true
end

function adapter.setMoney(src, account, amount, reason)
    return withPlayer(src, function(x) x.setAccountMoney(account, amount, reason or "te_bridge") end)
end

--- Takes money from a character that is not online, straight in users.accounts. Only when the account covers the
--- amount, in one statement: two debits at once cannot both pass.
function adapter.removeOfflineMoney(id, account, amount)
    local path = "$." .. account
    local changed = Db.await(("UPDATE users SET accounts = JSON_SET(accounts, '%s', " ..
        "CAST(JSON_EXTRACT(accounts, '%s') AS DECIMAL(20, 2)) - ?) WHERE identifier = ? " ..
        "AND CAST(JSON_EXTRACT(accounts, '%s') AS DECIMAL(20, 2)) >= ?"):format(path, path, path),
        { amount, id, amount })
    return type(changed) == "table" and tonumber(changed.affectedRows) == 1
end

function adapter.vehicleOwnerValues(src)
    local c = adapter.getCharacter(src)
    if not c then return nil end
    return { owner = c.id }
end

adapter.inventory = {
    addItem = function(src, item, count)
        return withPlayer(src, function(x) x.addInventoryItem(item, count) end)
    end,
    removeItem = function(src, item, count)
        local x = xPlayer(src)
        if not x then return false, "character not loaded" end
        local function held()
            local entry = x.getInventoryItem(item)
            return entry and tonumber(entry.count) or 0
        end
        local before = held()
        if before < count then return false, "not enough items" end
        x.removeInventoryItem(item, count)
        if held() > before - count then return false, "refused by es_extended" end
        return true
    end,
    getItemCount = function(src, item)
        local x = xPlayer(src)
        local entry = x and x.getInventoryItem(item)
        return entry and tonumber(entry.count) or 0
    end,
    canCarryItem = function(src, item, count)
        local x = xPlayer(src)
        return x ~= nil and x.canCarryItem(item, count) == true
    end,
    getInventory = function(src)
        local x = xPlayer(src)
        if not x then return nil end
        local list = {}
        for _, item in ipairs(x.getInventory() or {}) do
            if type(item) == "table" and item.name and (tonumber(item.count) or 0) > 0 then
                list[#list + 1] = {
                    name = item.name, label = item.label or item.name, count = tonumber(item.count) or 0,
                    weight = tonumber(item.weight) or 0, metadata = {},
                }
            end
        end
        return list
    end,
    getItems = function()
        local list = {}
        for name, item in pairs(FrameworkObject.get("esx", ESX_ITEMS_MAX_AGE_MS).Items or {}) do
            list[name] = { label = item.label or name, weight = tonumber(item.weight) or 0, stack = true }
        end
        return list
    end,
}

-- ESX without ox_inventory reads its items from the table `items` at its start. The KVP remembers which
-- rows the bridge wrote, to remove them again.
local ESX_ITEMS_KVP = "te_bridge:esx_items"

function adapter.registerItems(rows)
    local previous = json.decode(GetResourceKvpString(ESX_ITEMS_KVP) or "[]") or {}
    local keep, names, queries = {}, {}, {}
    for _, row in ipairs(rows) do
        keep[row.name] = true
        names[#names + 1] = row.name
        queries[#queries + 1] = {
            query = "INSERT INTO items (name, label, weight) VALUES (?, ?, ?) ON DUPLICATE KEY UPDATE label = VALUES(label), weight = VALUES(weight)",
            values = { row.name, tostring(row.label):sub(1, 50), row.weight },
        }
    end
    for _, name in ipairs(previous) do
        if not keep[name] then queries[#queries + 1] = { query = "DELETE FROM items WHERE name = ?", values = { name } } end
    end
    if #queries > 0 and not Db.transaction(queries) then return nil, "writing the table items failed" end
    SetResourceKvp(ESX_ITEMS_KVP, json.encode(names))
    return #rows, "written to the table items, active after the next start of es_extended"
end

--- { [name] = { label, weight, stack, close } } of the items ESX loaded at its start.
function adapter.registeredItems()
    local list = {}
    for name, item in pairs(FrameworkObject.get("esx", ESX_ITEMS_MAX_AGE_MS).Items or {}) do
        list[name] = { label = item.label, weight = item.weight, stack = true, close = true }
    end
    return list
end

Framework.register(adapter)

-- The xPlayer of the event arrives serialized (functions as references); read it fresh from ESX.
AddEventHandler("esx:playerLoaded", function(src, x)
    if not Framework.isActive(NAME) then return end
    Framework.characterLoaded(src, adapter.getCharacter(src) or character(x))
end)

AddEventHandler("esx:setJob", function(src, job)
    if not Framework.isActive(NAME) then return end
    Framework.jobChanged(src, adapter.getJob(src) or (job and { name = job.name, label = job.label, grade = tonumber(job.grade) or 0 }))
end)

AddEventHandler("esx:playerLogout", function(src)
    if not Framework.isActive(NAME) then return end
    Framework.characterUnloaded(src)
end)
