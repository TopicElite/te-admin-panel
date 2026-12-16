-- Who is on duty (server), for scripts that only count or alert officers on duty.
--   isOnDuty(src)               -> true | false
--   getOnDutySources(jobs)      -> server ids of players on duty whose job is in `jobs` (list of names)
-- No duty script is built in; a provider (also export:) answers `onDuty(job)` with the character ids on duty in that job (nil =
-- unknown). Without a duty script the fallback `framework` reads the duty flag of the framework job
-- (QBCore/Qbox `onduty`, ESX `onDuty`; a framework without one counts everybody with the job).

Integrations.area("duty", {
    side = "server",
    required = { "onDuty" },
    custom = "onDuty",
    fallback = "framework",
})

-- nil = ask the job of each player
Integrations.provide("duty", {
    id = "framework",
    onDuty = function() return nil end,
})

if Integrations.IS_SERVER then
    local function bridge() return exports[GetCurrentResourceName()] end

    --- { [character id] = true } of the job, or false when the provider does not know (framework flag).
    local function dutySet(job)
        local ok, ids = Integrations.call("duty", "onDuty", job)
        if not ok or type(ids) ~= "table" then return false end
        local set = {}
        for _, id in ipairs(ids) do set[id] = true end
        return set
    end

    local function onDuty(src, job, sets)
        if not job then return false end
        local set = sets[job.name]
        if set == nil then
            set = dutySet(job.name)
            sets[job.name] = set
        end
        if set == false then return job.onDuty ~= false end
        return set[bridge():getCharacterId(src)] == true
    end

    exports("isOnDuty", function(src)
        src = tonumber(src)
        if not src then return false end
        return onDuty(src, bridge():getJob(src), {})
    end)

    exports("getOnDutySources", function(jobs)
        local wanted = {}
        for _, name in ipairs(type(jobs) == "table" and jobs or { jobs }) do
            if type(name) == "string" then wanted[name] = true end
        end
        local out, sets = {}, {}
        for _, src in ipairs(bridge():getCharacterSources() or {}) do
            local job = bridge():getJob(src)
            if job and wanted[job.name] and onDuty(src, job, sets) then out[#out + 1] = src end
        end
        return out
    end)
end
