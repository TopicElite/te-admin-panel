-- Framework detection. The adapters (esx.lua, qb.lua, qbox.lua) register as providers of the area
-- framework (integrations/areas/framework.lua), the registry picks the running one; the setting
-- integrations.framework can fix it.
--
-- Every adapter offers the same functions:
--   getCharacter(src)              -> { id, slot, firstName, lastName, name } | nil
--   getSourceByCharacterId(id)     -> src | nil
--   getLoadedSources()             -> { src, ... }
--   getJob(src)                    -> { name, label, grade, gradeLabel, onDuty } | nil
--   setJob(src, name, grade)       -> ok, err
--   jobExists(name, grade)         -> bool
--   getJobs()                      -> { { name, label, whitelisted?, type?, grades = { { grade, name, label, salary, boss? } } } }
--   jobMembers(name, skip)         -> { [grade] = count }, complete | nil   (database; skip = character ids to
--                                     leave out, complete = true: the database is up to date, no live count)
--   jobEmployees(name)             -> { { id, name, grade } } | nil   (offline included)
--   characterNames(ids)            -> { [id] = name } | nil   (offline included, one query for the list)
--   setDuty(src, on)               -> ok, err   (duty flag of the current job)
--   saveJob(def, map)              -> ok, err   (map = { [old grade] = new grade })
--   deleteJob(name)                -> ok, err
--   accounts                       -> { cash = '<name>', bank = '<name>', black = '<name>' | nil }
--   getMoney(src, account)         -> number | nil
--   addMoney/removeMoney/setMoney(src, account, amount) -> ok, err   (account = framework name)
--   vehicles                       -> table and columns of owned vehicles (server/api/vehicles.lua)
--   vehicleOwnerValues(src)        -> extra columns for a new owned vehicle
--   inventory                      -> item functions for when neither ox_inventory nor qb-inventory runs
--   registerItems(rows)            -> count, note | nil, err   (items of te_items; not Qbox)
--   registeredItems()              -> { [name] = { label, weight, stack, close, description } }

Framework = { adapters = {} }

-- Order under "auto": qbx_core before qb-core, because Qbox also starts qb-core.
local PRIORITY = { qbox = 10, qbcore = 20, esx = 30 }
local REPORT_DELAY_MS = 10000

local announced = nil
local warned = false

function Framework.register(adapter)
    Framework.adapters[adapter.name] = adapter
    adapter.id = adapter.name
    adapter.resources = { adapter.resource }
    adapter.priority = PRIORITY[adapter.name] or 100
    Integrations.provide("framework", adapter)
end

--- The adapter of the running framework, nil while none runs. A framework that starts after the bridge
--- is still found: the registry forgets its choice whenever a resource starts.
function Framework.get()
    local active = Integrations.get("framework")
    if active then
        if announced ~= active then
            announced = active
            consolePrint("framework: %s (%s)", active.name, active.resource)
        end
    elseif not warned then
        warned = true
        errorPrint("no framework found (es_extended, qb-core, qbx_core); player functions answer nil")
    end
    return active
end

--- True when `name` is the adapter in use; the event handlers of the other adapters stay silent.
function Framework.isActive(name)
    local adapter = Framework.get()
    return adapter ~= nil and adapter.name == name
end

--- Calls adapter[fn](...) protected. nil when no framework runs or the call throws.
function Framework.call(fn, ...)
    local adapter = Framework.get()
    if not adapter or not adapter[fn] then return nil end
    local results = table.pack(pcall(adapter[fn], ...))
    if not results[1] then
        errorPrint("%s.%s failed: %s", adapter.name, fn, tostring(results[2]))
        return nil
    end
    return table.unpack(results, 2, results.n)
end

function Framework.characterLoaded(src, character)
    TriggerEvent("te_bridge:characterLoaded", src, character)
end

function Framework.characterUnloaded(src)
    TriggerEvent("te_bridge:characterUnloaded", src)
end

--- The job of a loaded character changed (by a script, the panel or the framework).
function Framework.jobChanged(src, job)
    TriggerEvent("te_bridge:jobChanged", src, job)
end

Citizen.SetTimeout(REPORT_DELAY_MS, Framework.get)
