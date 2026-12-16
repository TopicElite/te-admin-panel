-- QBCore adapter (qb-core) and the base of the Qbox adapter: the same player object (PlayerData,
-- Functions), reached in a different way (`access`). Character id = players.citizenid.

QbFamily = {}

--- Builds an adapter. `access` = { getPlayer(src), getPlayerByCitizenId(id), getPlayers(), getJobs(),
--- upsertJob(name, job), removeJob(name), gradeKey(grade), groupsTable, createUseableItem(item, fn) },
--- optionally getItems(),
--- addItem(name, item), updateItem(name, item) for the shared item list.
function QbFamily.create(name, resource, access)
    local function player(src)
        return access.getPlayer(tonumber(src))
    end

    local function character(p)
        if not p or not p.PlayerData then return nil end
        local data = p.PlayerData
        local info = data.charinfo or {}
        local fullName = table.concat({ info.firstname or "", info.lastname or "" }, " "):match("^%s*(.-)%s*$")
        return {
            id        = data.citizenid,
            slot      = tonumber(data.cid) or CharacterKey.slot(data.citizenid),
            firstName = info.firstname,
            lastName  = info.lastname,
            name      = fullName ~= "" and fullName or nil,
        }
    end

    local function withPlayer(src, fn)
        local p = player(src)
        if not p then return false, "character not loaded" end
        local result = fn(p)
        if result == false then return false, "refused by " .. resource end
        return true
    end

    local adapter = {
        name     = name,
        resource = resource,
        accounts = { cash = "cash", bank = "bank", black = nil },
        vehicles = {
            table  = "player_vehicles",
            owner  = "citizenid",
            plate  = "plate",
            props  = "mods",
            stored = "state",
            model  = "vehicle",
            hash   = "hash",
            garage = "garage",
            -- `state`: 0 = out, 1 = in the garage, 2 = impounded
            storedValue = 1,
        },
    }

    function adapter.getCharacter(src)
        return character(player(src))
    end

    --- QBCore and Qbox keep no play time of their own; a script that does writes the metadata
    --- `playtime` (minutes). nil = unknown.
    function adapter.getPlaytime(src)
        local p = player(src)
        local meta = p and p.PlayerData and p.PlayerData.metadata
        return meta and tonumber(meta.playtime) or nil
    end

    function adapter.getSourceByCharacterId(id)
        local p = access.getPlayerByCitizenId(id)
        return p and p.PlayerData and tonumber(p.PlayerData.source) or nil
    end

    function adapter.getLoadedSources()
        local list = {}
        for src in pairs(access.getPlayers() or {}) do list[#list + 1] = tonumber(src) end
        return list
    end

    function adapter.registerUsableItem(item, fn)
        access.createUseableItem(item, function(src) fn(tonumber(src)) end)
        return true
    end

    function adapter.getJob(src)
        local p = player(src)
        local job = p and p.PlayerData.job
        if not job then return nil end
        local grade = type(job.grade) == "table" and job.grade or {}
        return { name = job.name, label = job.label, grade = tonumber(grade.level) or 0, gradeLabel = grade.name,
            gradeName = grade.name, boss = job.isboss == true, onDuty = job.onduty ~= false }
    end

    function adapter.setJob(src, jobName, grade)
        return withPlayer(src, function(p) return p.Functions.SetJob(jobName, grade) end)
    end

    local function jobGrades(job)
        return job and (job.grades or {}) or nil
    end

    function adapter.jobExists(jobName, grade)
        local grades = jobGrades((access.getJobs() or {})[jobName])
        return grades ~= nil and (grades[grade] ~= nil or grades[tostring(grade)] ~= nil)
    end

    function adapter.getJobs()
        local list = {}
        for key, job in pairs(access.getJobs() or {}) do
            local grades = {}
            for gradeKey, g in pairs(job.grades or {}) do
                local nr = tonumber(gradeKey)
                if nr then
                    grades[#grades + 1] = { grade = nr, name = g.name or "", label = g.name or "", salary = tonumber(g.payment), boss = g.isboss == true }
                end
            end
            table.sort(grades, function(a, b) return a.grade < b.grade end)
            list[#list + 1] = { name = key, label = job.label or key, grades = grades, type = job.type }
        end
        return list
    end

    -- Jobs live in shared Lua files: one added at run time lives until the core restarts, so the job
    -- creator registers its jobs again at every start. Members: players.job (JSON), on Qbox
    -- player_groups (several jobs per character).
    local JOB_NAME = "JSON_UNQUOTE(JSON_EXTRACT(job, '$.name'))"
    local JOB_GRADE = "CAST(JSON_EXTRACT(job, '$.grade.level') AS UNSIGNED)"

    function adapter.setDuty(src, on)
        return withPlayer(src, function(p) return p.Functions.SetJobDuty(on == true) end)
    end

    local CHAR_NAME = "TRIM(CONCAT(COALESCE(JSON_UNQUOTE(JSON_EXTRACT(p.charinfo, '$.firstname')), ''), ' ', COALESCE(JSON_UNQUOTE(JSON_EXTRACT(p.charinfo, '$.lastname')), '')))"

    --- Everybody with the job, offline included: { { id, name, grade } } | nil
    function adapter.jobEmployees(jobName)
        local rows
        if access.groupsTable then
            rows = Db.await(("SELECT g.citizenid AS id, g.grade, %s AS name FROM player_groups g LEFT JOIN players p ON p.citizenid = g.citizenid WHERE g.`group` = ? AND g.`type` = 'job' LIMIT 500"):format(CHAR_NAME), { jobName })
        else
            rows = Db.await(("SELECT p.citizenid AS id, CAST(JSON_EXTRACT(p.job, '$.grade.level') AS UNSIGNED) AS grade, %s AS name FROM players p WHERE JSON_UNQUOTE(JSON_EXTRACT(p.job, '$.name')) = ? LIMIT 500"):format(CHAR_NAME), { jobName })
        end
        if not rows then return nil end
        local out = {}
        for i, r in ipairs(rows) do
            out[i] = { id = r.id, name = (r.name and r.name ~= "") and r.name or r.id, grade = tonumber(r.grade) or 0 }
        end
        return out
    end

    --- Members per grade from the database: { [grade] = count }, complete | nil. QBCore saves the job of an online
    --- character late, so skip (character ids, the online ones) leaves them out and getJobMembers counts them live.
    --- Qbox writes player_groups at once and keeps several jobs per character there: complete = true, skip unused.
    function adapter.jobMembers(jobName, skip)
        local rows, complete
        if access.groupsTable then
            rows = Db.await("SELECT grade, COUNT(*) AS c FROM player_groups WHERE `group` = ? AND `type` = 'job' GROUP BY grade", { jobName })
            complete = true
        else
            local sql, values = ("SELECT %s AS grade, COUNT(*) AS c FROM players WHERE %s = ?"):format(JOB_GRADE, JOB_NAME), { jobName }
            if type(skip) == "table" and #skip > 0 then
                sql = sql .. (" AND citizenid NOT IN (%s)"):format(("?,"):rep(#skip):sub(1, -2))
                for _, id in ipairs(skip) do values[#values + 1] = id end
            end
            rows = Db.await(sql .. " GROUP BY grade", values)
        end
        if not rows then return nil end
        local out = {}
        for _, r in ipairs(rows) do out[tonumber(r.grade) or 0] = tonumber(r.c) or 0 end
        return out, complete
    end

    --- def = { name, label, type, whitelisted, grades = { { grade, name, label, salary, boss } } }
    local function coreJob(def)
        local grades = {}
        for _, g in ipairs(def.grades) do
            grades[access.gradeKey(g.grade)] = { name = g.label ~= "" and g.label or g.name, payment = g.salary, isboss = g.boss == true or nil }
        end
        return {
            label = def.label,
            type = def.type == "state" and "leo" or nil,
            defaultDuty = true,
            offDutyPay = false,
            grades = grades,
        }
    end

    function adapter.saveJob(def, map)
        local cases = JobRemap.cases(map)
        if cases then
            local queries = {{
                query = ("UPDATE players SET job = JSON_SET(job, '$.grade.level', CASE %s %s END) WHERE %s = ? AND %s IN (%s)")
                    :format(JOB_GRADE, cases.when, JOB_NAME, JOB_GRADE, cases.list),
                values = { def.name },
            }}
            if access.groupsTable then
                queries[#queries + 1] = {
                    query = ("UPDATE player_groups SET grade = CASE grade %s END WHERE `group` = ? AND `type` = 'job' AND grade IN (%s)"):format(cases.when, cases.list),
                    values = { def.name },
                }
            end
            if not Db.transaction(queries) then return false, "db_error" end
        end
        local ok, err = access.upsertJob(def.name, coreJob(def))
        if ok == false then return false, tostring(err or "refused by " .. resource) end
        -- grade name and payment live in memory, and members may have a new grade
        for src in pairs(access.getPlayers() or {}) do
            local p = player(src)
            local job = p and p.PlayerData.job
            if job and job.name == def.name then
                local old = tonumber(type(job.grade) == "table" and job.grade.level or job.grade) or 0
                p.Functions.SetJob(def.name, (map and map[old]) or old)
            end
        end
        return true
    end

    function adapter.deleteJob(jobName)
        local ok, err = access.removeJob(jobName)
        if ok == false then return false, tostring(err or "refused by " .. resource) end
        return true
    end

    function adapter.getMoney(src, account)
        local p = player(src)
        return p and tonumber((p.PlayerData.money or {})[account]) or nil
    end

    function adapter.addMoney(src, account, amount, reason)
        return withPlayer(src, function(p) return p.Functions.AddMoney(account, amount, reason or "te_bridge") end)
    end

    function adapter.removeMoney(src, account, amount, reason)
        return withPlayer(src, function(p) return p.Functions.RemoveMoney(account, amount, reason or "te_bridge") end)
    end

    function adapter.setMoney(src, account, amount, reason)
        return withPlayer(src, function(p) return p.Functions.SetMoney(account, amount, reason or "te_bridge") end)
    end

    function adapter.vehicleOwnerValues(src)
        local p = player(src)
        if not p then return nil end
        return { citizenid = p.PlayerData.citizenid, license = p.PlayerData.license }
    end

    adapter.inventory = {
        addItem = function(src, item, count, metadata)
            return withPlayer(src, function(p) return p.Functions.AddItem(item, count, nil, metadata) end)
        end,
        removeItem = function(src, item, count)
            return withPlayer(src, function(p) return p.Functions.RemoveItem(item, count) end)
        end,
        getItemCount = function(src, item)
            local p = player(src)
            local entry = p and p.Functions.GetItemByName(item)
            return entry and tonumber(entry.amount) or 0
        end,
        canCarryItem = function(src)
            return player(src) ~= nil
        end,
        getInventory = function(src)
            local p = player(src)
            if not p then return nil end
            local list = {}
            for slot, item in pairs(p.PlayerData.items or {}) do
                if type(item) == "table" and item.name then
                    list[#list + 1] = {
                        slot = tonumber(item.slot) or tonumber(slot), name = item.name, label = item.label or item.name,
                        count = tonumber(item.amount) or 1, weight = tonumber(item.weight) or 0, metadata = item.info or {},
                    }
                end
            end
            return list
        end,
    }

    -- Qbox has no item list of its own, ox_inventory keeps it.
    if access.getItems then
        --- Adds or updates the items of te_items in QBCore.Shared.Items; qb-core sends them to the
        --- clients. Items removed from te_items stay until the next start.
        function adapter.registerItems(rows)
            local shared = access.getItems() or {}
            local count = 0
            for _, row in ipairs(rows) do
                local data = type(row.data) == "table" and row.data or {}
                local item = {
                    name        = row.name,
                    label       = row.label,
                    weight      = row.weight,
                    type        = data.type or "item",
                    image       = row.image or (row.name .. ".png"),
                    unique      = not row.stackable,
                    useable     = data.useable ~= false,
                    shouldClose = row.closeOnUse,
                    combinable  = data.combinable,
                    description = row.description or "",
                }
                local ok
                if shared[row.name] then ok = access.updateItem(row.name, item) else ok = access.addItem(row.name, item) end
                if ok ~= false then count = count + 1 end
            end
            return count, "registered in QBCore.Shared.Items (live)"
        end

        --- { [name] = { label, weight, stack, close, description } } of QBCore.Shared.Items.
        function adapter.registeredItems()
            local list = {}
            for itemName, item in pairs(access.getItems() or {}) do
                list[itemName] = {
                    label = item.label, weight = item.weight, stack = not item.unique,
                    close = item.shouldClose ~= false, description = item.description,
                    client = item.image and { image = item.image } or nil,
                }
            end
            return list
        end

        adapter.inventory.getItems = function()
            local list = {}
            for itemName, item in pairs(adapter.registeredItems()) do
                list[itemName] = {
                    label = item.label or itemName, weight = tonumber(item.weight) or 0, stack = item.stack ~= false,
                    image = item.client and item.client.image or nil,
                }
            end
            return list
        end
    end

    Framework.register(adapter)

    AddEventHandler("QBCore:Server:PlayerLoaded", function(p)
        if not Framework.isActive(name) or not p or not p.PlayerData then return end
        local src = tonumber(p.PlayerData.source)
        Framework.characterLoaded(src, adapter.getCharacter(src) or character(p))
    end)

    AddEventHandler("QBCore:Server:OnJobUpdate", function(src, job)
        if not Framework.isActive(name) then return end
        src = tonumber(src)
        Framework.jobChanged(src, adapter.getJob(src) or (job and { name = job.name, label = job.label, grade = 0 }))
    end)

    AddEventHandler("QBCore:Server:OnPlayerUnload", function(src)
        if not Framework.isActive(name) then return end
        Framework.characterUnloaded(tonumber(src))
    end)

    return adapter
end

-- The core object comes from FrameworkObject (shared/framework_object.lua): a cached copy. Functions.* call
-- into qb-core; Shared.Jobs/Items of the copy are frozen, so they are read with a maximum age and the cache is
-- dropped after every own write (other writers: QBCore:Server:UpdateObject drops it, older qb-core lacks that
-- event, hence the age).
local SHARED_MAX_AGE_MS = 10000

local function qbCore()
    return FrameworkObject.get("qb")
end

local function shared()
    local core = FrameworkObject.get("qb", SHARED_MAX_AGE_MS)
    return core and core.Shared or {}
end

--- Runs a write of qb-core and drops the cached copy, so the next read sees it.
local function written(...)
    FrameworkObject.reset("qb")
    return ...
end

QbFamily.create("qbcore", "qb-core", {
    getPlayer            = function(src) return qbCore().Functions.GetPlayer(src) end,
    getPlayerByCitizenId = function(id) return qbCore().Functions.GetPlayerByCitizenId(id) end,
    getPlayers           = function() return qbCore().Functions.GetQBPlayers() end,
    getJobs              = function() return shared().Jobs end,
    createUseableItem    = function(item, fn) qbCore().Functions.CreateUseableItem(item, fn) end,
    -- AddJob refuses an existing job, UpdateJob a new one
    upsertJob            = function(jobName, job)
        FrameworkObject.reset("qb")
        local jobs = shared().Jobs or {}
        if jobs[jobName] then return written(qbCore().Functions.UpdateJob(jobName, job)) end
        return written(qbCore().Functions.AddJob(jobName, job))
    end,
    removeJob            = function(jobName) return written(qbCore().Functions.RemoveJob(jobName)) end,
    gradeKey             = function(grade) return tostring(grade) end,
    getItems             = function() return shared().Items end,
    addItem              = function(name, item) return written(qbCore().Functions.AddItem(name, item)) end,
    updateItem           = function(name, item) return written(qbCore().Functions.UpdateItem(name, item)) end,
})
