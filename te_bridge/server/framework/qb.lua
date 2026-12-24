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

    --- QBCore and Qbox keep a gang next to the job; "none" is no gang.
    function adapter.getGang(src)
        local p = player(src)
        local gang = p and p.PlayerData.gang
        if type(gang) ~= "table" or not gang.name or gang.name == "none" then return nil end
        local grade = type(gang.grade) == "table" and gang.grade or {}
        return { name = gang.name, label = gang.label, grade = tonumber(grade.level) or 0, gradeLabel = grade.name,
            boss = gang.isboss == true }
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

    --- Names of characters from the database, offline included: { [id] = name } | nil. ids = a list that is not empty.
    function adapter.characterNames(ids)
        local rows = Db.await(("SELECT p.citizenid AS id, %s AS name FROM players p WHERE p.citizenid IN (%s)")
            :format(CHAR_NAME, ("?,"):rep(#ids):sub(1, -2)), ids)
        if not rows then return nil end
        local out = {}
        for _, r in ipairs(rows) do
            if r.name and r.name ~= "" then out[r.id] = r.name end
        end
        return out
    end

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

    --- Takes money from a character that is not online, straight in players.money. Only when the column
    --- covers the amount, in one statement: two debits at once cannot both pass.
    function adapter.removeOfflineMoney(id, account, amount)
        local path = "$." .. account
        local changed = Db.await(("UPDATE players SET money = JSON_SET(money, '%s', " ..
            "CAST(JSON_EXTRACT(money, '%s') AS DECIMAL(20, 2)) - ?) WHERE citizenid = ? " ..
            "AND CAST(JSON_EXTRACT(money, '%s') AS DECIMAL(20, 2)) >= ?"):format(path, path, path),
            { amount, id, amount })
        return type(changed) == "table" and tonumber(changed.affectedRows) == 1
    end

    --- "dead", "downed" (last stand) or nil: qb-ambulancejob and qbx_medical keep it in the metadata.
    function adapter.downState(src)
        local p = player(src)
        local meta = p and p.PlayerData.metadata
        if type(meta) ~= "table" then return nil end
        return meta.isdead == true and "dead" or meta.inlaststand == true and "downed" or nil
    end

    function adapter.vehicleOwnerValues(src)
        local p = player(src)
        if not p then return nil end
        return { citizenid = p.PlayerData.citizenid, license = p.PlayerData.license }
    end

    --- The stacks of an item in the player's slots → list by slot, pieces altogether. GetItemByName only finds the first
    --- stack, so a count from it refuses what the player carries in two.
    local function carried(src, item)
        local p = player(src)
        local list, total = {}, 0
        for slot, entry in pairs(p and p.PlayerData.items or {}) do
            local amount = type(entry) == "table" and type(entry.name) == "string"
                and entry.name:lower() == tostring(item):lower() and tonumber(entry.amount) or 0
            if amount > 0 then
                list[#list + 1] = { slot = tonumber(entry.slot) or tonumber(slot) or 0, amount = amount, info = entry.info }
                total = total + amount
            end
        end
        table.sort(list, function(a, b) return a.slot < b.slot end)
        return list, total
    end

    --- Puts back what is missing from the stacks `before`, each into its slot with its metadata.
    local function restore(src, item, before)
        local now = {}
        for _, stack in ipairs((carried(src, item))) do now[stack.slot] = stack.amount end
        local p = player(src)
        for _, stack in ipairs(before) do
            local missing = stack.amount - (now[stack.slot] or 0)
            if missing > 0 and (not p or p.Functions.AddItem(item, missing, stack.slot, stack.info) == false) then
                consolePrint("^1[INVENTORY] %d x %s could not be given back to player %s after a refused removal.^0",
                    missing, tostring(item), tostring(src))
            end
        end
    end

    adapter.inventory = {
        addItem = function(src, item, count, metadata)
            return withPlayer(src, function(p) return p.Functions.AddItem(item, count, nil, metadata) end)
        end,
        -- All or nothing. Some inventories only take from one stack when no slot is named, so the rest goes stack by
        -- stack. What is really gone decides, not the answer of the inventory; the player object may be a copy, so every
        -- count reads a fresh one.
        removeItem = function(src, item, count)
            local p = player(src)
            if not p then return false, "character not loaded" end
            local before, had = carried(src, item)
            if had < count then return false, "not enough items" end
            local function left() return count - (had - select(2, carried(src, item))) end

            local said = p.Functions.RemoveItem(item, count)
            if left() <= 0 then return true end
            -- "yes" without any change: asking again could take the items twice
            if said and left() == count then return false, "refused by " .. resource end

            for _, stack in ipairs((carried(src, item))) do
                local rest = left()
                if rest <= 0 then break end
                local take = math.min(stack.amount, rest)
                p.Functions.RemoveItem(item, take, stack.slot)
                if left() > rest - take then break end
            end
            if left() <= 0 then return true end
            restore(src, item, before)
            return false, "refused by " .. resource
        end,
        getItemCount = function(src, item)
            return (select(2, carried(src, item)))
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

        -- item names are lower case in QBCore; settings often write weapons in capitals like ox_inventory
        adapter.inventory.getItemLabel = function(item)
            local list = access.getItems() or {}
            local found = list[item] or list[tostring(item):lower()]
            return found and found.label or nil
        end

        --- True for an item qb-style inventories put into one stack by its name alone.
        adapter.inventory.stacksByName = function(item)
            local list = access.getItems() or {}
            local found = list[item] or list[tostring(item):lower()]
            return found ~= nil and not found.unique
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
