-- Medical scripts (server).
--   revivePlayer(playerId, options), options = { reason, bySrc }. A provider gets (playerId, options); the
--   fallback resurrects the player in place with full health.
--   getDownState(playerId) → nil while the player stands, otherwise "downed" (down, conscious) |
--   "unconscious" | "cardiac_arrest" | "dead". A provider may answer it (optional downState); without one
--   the health of the ped decides ("dead" at 0).
--   medicalHoldsVoice(playerId) → true while the medical script keeps the player muted (optional holdsVoice),
--   so a tool that muted the player for a while does not free them too early.

Integrations.area("revive", {
    side = "server",
    required = { "revive" },
    optional = { "downState", "holdsVoice" },
    custom = "revive",
    fallback = "native",
})

local function clientEvent(name)
    return function(playerId) TriggerClientEvent(name, playerId) end
end

local DOWN_STATES = { downed = true, unconscious = true, cardiac_arrest = true, dead = true }

--- A provider's answer as one of the states, nil = standing; an unknown non-empty text counts as "downed".
--- Global for the tests.
function Revive_downState(value)
    if type(value) ~= "string" or value == "" then return nil end
    return DOWN_STATES[value] and value or "downed"
end

local function nativeDownState(playerId)
    local ped = GetPlayerPed(playerId)
    if not ped or ped == 0 or not DoesEntityExist(ped) then return nil end
    return GetEntityHealth(ped) <= 0 and "dead" or nil
end

Integrations.provide("revive", { id = "native", revive = clientEvent("te_bridge:revive"), downState = nativeDownState })
Integrations.provide("revive", { id = "esx_ambulancejob", resources = { "esx_ambulancejob" }, revive = clientEvent("esx_ambulancejob:revive") })
Integrations.provide("revive", { id = "qb-ambulancejob", resources = { "qb-ambulancejob" }, revive = clientEvent("hospital:client:Revive") })

if Integrations.IS_SERVER then
    exports("revivePlayer", function(playerId, options)
        playerId = tonumber(playerId)
        if not playerId or not GetPlayerName(playerId) then return false end
        options = type(options) == "table" and options or {}
        return (Integrations.call("revive", "revive", playerId, { reason = options.reason, bySrc = options.bySrc }))
    end)

    exports("getDownState", function(playerId)
        playerId = tonumber(playerId)
        if not playerId or not GetPlayerName(playerId) then return nil end
        local ok, state = Integrations.call("revive", "downState", playerId)
        if ok then return Revive_downState(state) end
        -- the medical script does not tell: the ped's health does
        return nativeDownState(playerId)
    end)

    exports("medicalHoldsVoice", function(playerId)
        playerId = tonumber(playerId)
        if not playerId then return false end
        local ok, held = Integrations.call("revive", "holdsVoice", playerId)
        return ok and held == true
    end)
else
    RegisterNetEvent("te_bridge:revive", function()
        local ped = PlayerPedId()
        NetworkResurrectLocalPlayer(GetEntityCoords(ped), GetEntityHeading(ped), true, false)
        ped = PlayerPedId()
        SetEntityHealth(ped, GetEntityMaxHealth(ped))
        ClearPedBloodDamage(ped)
        ClearPedTasksImmediately(ped)
    end)
end
