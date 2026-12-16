-- The one place that fetches the core object of a framework (client and server).
--
-- exports["qb-core"]:GetCoreObject() and exports.es_extended:getSharedObject() serialize the whole object
-- across the resource border: about 27 ms per call on the client, a visible hitch. So it is fetched once and
-- cached here. The copy keeps working for functions (Functions.*, Game.*, GetJobs …: references that call
-- back into the framework), but its data tables (QBCore Shared.Jobs/Items, ESX Items) are frozen at the
-- moment of the fetch. Readers of those tables pass `maxAgeMs`; writers call `reset` after a change.
--
--   FrameworkObject.get(kind[, maxAgeMs]) -> core object or nil; kind = "qb" | "esx"
--   FrameworkObject.reset(kind)           -> the next get fetches again
--
-- Dropped as well on QBCore:Server:UpdateObject / QBCore:Client:UpdateObject (qb-core fires them after
-- AddJob, AddItem …) and when the framework resource stops.
-- No other file calls GetCoreObject/getSharedObject (src/test/js/framework-object.test.js).

FrameworkObject = {}

local SOURCES = {
    -- qbx_core provides qb-core: its compatibility object comes through the same export
    qb  = { resources = { "qb-core", "qbx_core" }, fetch = function() return exports["qb-core"]:GetCoreObject() end },
    esx = { resources = { "es_extended" }, fetch = function() return exports.es_extended:getSharedObject() end },
}

local cache = {}

function FrameworkObject.get(kind, maxAgeMs)
    local source = SOURCES[kind]
    if not source then return nil end
    local entry = cache[kind]
    local now = GetGameTimer()
    if entry and (not maxAgeMs or now - entry.at <= maxAgeMs) then return entry.object end
    local ok, object = pcall(source.fetch)
    if not ok or object == nil then return nil end
    cache[kind] = { object = object, at = now }
    return object
end

function FrameworkObject.reset(kind)
    cache[kind] = nil
end

local function dropQb() cache.qb = nil end
if IsDuplicityVersion() then
    AddEventHandler("QBCore:Server:UpdateObject", dropQb)
else
    -- sent by the server with TriggerClientEvent
    RegisterNetEvent("QBCore:Client:UpdateObject", dropQb)
end

AddEventHandler("onResourceStop", function(resource)
    for kind, source in pairs(SOURCES) do
        for _, name in ipairs(source.resources) do
            if name == resource then cache[kind] = nil end
        end
    end
end)
