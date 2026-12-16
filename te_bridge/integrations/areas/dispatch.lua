-- Police dispatch and weapon register (server).
--   dispatch(data) -> true when a script or the fallback took it
--     data = { title, text, coords = vector3|{x,y,z}, code?, kind?, priority? = 1..3, location?,
--              jobs? = { job names the fallback tells }, agency?, fields? = { { label, value } } }
--   registerWeapon(data) -> true when a script took it (optional; none = false)
--     data = { serial, weapon, label?, identifier, ownerName?, issuer?, note? }
-- A provider (also export:/event:) gets the cleaned-up table. Known script: cd_dispatch; other dispatch scripts
-- plug in with export:/event: or a provider in custom/. No script here has a weapon register. Without a dispatch script the fallback
-- `notify` sends a message to every player whose job is in data.jobs and puts a blip at the place for a
-- minute.

Integrations.area("dispatch", {
    side = "server",
    required = { "dispatch" },
    optional = { "registerWeapon" },
    custom = "dispatch",
    fallback = "notify",
})

local function vec(c)
    if type(c) ~= "table" and type(c) ~= "vector3" and type(c) ~= "vector4" then return nil end
    local x, y, z = tonumber(c.x), tonumber(c.y), tonumber(c.z)
    if not x or not y then return nil end
    return { x = x, y = y, z = z or 0.0 }
end

--- The cleaned-up dispatch, nil without title or text. Global for the tests.
function Dispatch_clean(data)
    if type(data) ~= "table" then return nil end
    local title = type(data.title) == "string" and data.title ~= "" and data.title or nil
    local text = type(data.text) == "string" and data.text ~= "" and data.text or nil
    if not title and not text then return nil end
    local jobs = {}
    for _, job in ipairs(type(data.jobs) == "table" and data.jobs or {}) do
        if type(job) == "string" then jobs[#jobs + 1] = job end
    end
    local priority = math.tointeger(tonumber(data.priority)) or 2
    return {
        title = title or text, text = text or title, coords = vec(data.coords),
        code = type(data.code) == "string" and data.code or nil,
        kind = type(data.kind) == "string" and data.kind or nil,
        priority = math.max(1, math.min(3, priority)),
        location = type(data.location) == "string" and data.location or nil,
        jobs = jobs,
        agency = data.agency,
        fields = type(data.fields) == "table" and data.fields or nil,
    }
end

-- cd_dispatch: a notification for the jobs of the call, sent to every client (the script filters by job).
Integrations.provide("dispatch", {
    id = "cd_dispatch",
    resources = { "cd_dispatch" },
    dispatch = function(data)
        if not data.coords then return false end
        TriggerClientEvent("cd_dispatch:AddNotification", -1, {
            job_table = #data.jobs > 0 and data.jobs or { "police" },
            coords = vector3(data.coords.x, data.coords.y, data.coords.z),
            title = data.code and (data.code .. " - " .. data.title) or data.title,
            message = data.location and (data.text .. " (" .. data.location .. ")") or data.text,
            flash = data.priority == 1 and 1 or 0,
            unique_id = tostring(math.random(100000, 999999)),
            sound = 1,
            blip = { sprite = 161, scale = 1.2, colour = data.priority == 1 and 1 or 3, flashes = data.priority == 1,
                text = data.title, time = 5, radius = 0 },
        })
        return true
    end,
})

local BLIP_MS = 60000

Integrations.provide("dispatch", {
    id = "notify",
    dispatch = function(data)
        if not Integrations.IS_SERVER or #data.jobs == 0 then return false end
        local wanted = {}
        for _, job in ipairs(data.jobs) do wanted[job] = true end
        local bridge = exports[GetCurrentResourceName()]
        for _, src in ipairs(bridge:getCharacterSources() or {}) do
            local job = bridge:getJob(src)
            if job and wanted[job.name] then
                bridge:notify(src, { title = data.title, text = data.text, kind = "warning", duration = 10000 })
                if data.coords then TriggerClientEvent("te_bridge:dispatchBlip", src, data.coords, data.title, BLIP_MS) end
            end
        end
        return true
    end,
})

if Integrations.IS_SERVER then
    exports("dispatch", function(data)
        data = Dispatch_clean(data)
        if not data then return false end
        local ok, taken = Integrations.call("dispatch", "dispatch", data)
        return ok and taken ~= false
    end)

    exports("registerWeapon", function(data)
        if type(data) ~= "table" or type(data.serial) ~= "string" or type(data.weapon) ~= "string" then return false end
        local ok, taken = Integrations.call("dispatch", "registerWeapon", data)
        return ok and taken ~= false
    end)
else
    RegisterNetEvent("te_bridge:dispatchBlip", function(coords, title, ms)
        if type(coords) ~= "table" then return end
        local blip = AddBlipForCoord(coords.x + 0.0, coords.y + 0.0, (coords.z or 0.0) + 0.0)
        SetBlipSprite(blip, 161)
        SetBlipColour(blip, 1)
        SetBlipScale(blip, 1.2)
        BeginTextCommandSetBlipName("STRING")
        AddTextComponentSubstringPlayerName(tostring(title or "Dispatch"))
        EndTextCommandSetBlipName(blip)
        SetTimeout(tonumber(ms) or BLIP_MS, function() RemoveBlip(blip) end)
    end)
end
