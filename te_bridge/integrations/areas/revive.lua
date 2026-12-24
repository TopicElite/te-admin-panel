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
    if GetEntityHealth(ped) <= 0 then return "dead" end
    -- medical scripts stand the ped up again and lay it down with an animation: the framework or a state bag knows
    local known = Framework and Framework.call("downState", playerId)
    if known then return known end
    local state = Player and Player(playerId).state
    return state and (state.isDead == true or state.dead == true) and "dead" or nil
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

if Integrations.IS_SERVER then return end

-- Client: whether the own player is down, for everything that must not be offered to him (integrations/areas/target.lua).
local metadataDown = false   -- QBCore and Qbox keep it in the metadata, the ped itself is alive

local isDead, inLastStand = false, false

local function fromMetadata(meta)
    if type(meta) ~= "table" then return end
    if meta.isdead ~= nil then isDead = meta.isdead == true end
    if meta.inlaststand ~= nil then inLastStand = meta.inlaststand == true end
    metadataDown = isDead or inLastStand
end

RegisterNetEvent("QBCore:Player:SetPlayerData", function(data)
    if type(data) == "table" then fromMetadata(data.metadata) end
end)
-- newer qb-core sends a single change as key and value, the whole PlayerData only for the key "all"
RegisterNetEvent("QBCore:Client:OnPlayerUpdated", function(key, value)
    if key == "metadata" then fromMetadata(value)
    elseif key == "all" and type(value) == "table" then fromMetadata(value.metadata) end
end)
RegisterNetEvent("QBCore:Client:OnPlayerUnload", function() isDead, inLastStand, metadataDown = false, false, false end)

local CHECK_MS = 200
local checkedAt, down = nil, false

--- Asked for every option in reach, so the state is read at most every CHECK_MS. Global: areas/*.lua share one state.
function Revive_selfDown()
    local now = GetGameTimer()
    if checkedAt and now - checkedAt < CHECK_MS then return down end
    checkedAt = now
    local dead = IsEntityDead(PlayerPedId())
    local state = LocalPlayer.state
    down = metadataDown or state.isDead == true or state.dead == true or (dead and dead ~= 0) or false
    return down
end

exports("isPlayerDown", function() return Revive_selfDown() end)
