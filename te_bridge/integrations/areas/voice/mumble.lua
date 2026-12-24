-- Voice provider mumble-voip (FrazzIe, archived; FiveM's own Mumble). Exports as of mumble-voip 1.5.5. Its folder is
-- named mumble-voip or mumble-voip-fivem. pma-voice provides the name mumble-voip as well, so this provider steps
-- aside while pma-voice runs.
-- Only the radio channel, calls, radio on/off and "is talking" are supported. Its radio and call channels are set
-- by the client only and its server takes them unchecked, so secured ranges are kept for getRadioPermittedRanges
-- but cannot be enforced. Channels are integers: frequency × 1000 (911.5 → 911500), so frequencies stay
-- apart up to three decimals; with fewer, 123.41 would be the same channel as a locked 123.4.

local ID = "mumble-voip"
local server = Integrations.IS_SERVER

local function voip() return exports[VoiceKit.resource() or "mumble-voip"] end

--- A frequency string as mumble-voip channel, 0 = none. Global for the tests.
function Voice_mumbleChannel(frequency)
    local value = tonumber(frequency)
    if not value or value <= 0 then return 0 end
    return math.floor(value * 1000 + 0.5)
end

local function joinRadio(frequency)
    local channel = Voice_mumbleChannel(frequency)
    if channel == 0 then voip():removePlayerFromRadio() else voip():SetRadioChannel(channel) end
end

local ranges = server and VoiceKit.ranges() or nil
local nextCall = 0
local calls = server and VoiceKit.calls(function()
    nextCall = nextCall + 1
    return nextCall
end, function(src, id) TriggerClientEvent("te_bridge:voiceRelay:call", src, id or false) end) or nil

local radio = not server and VoiceKit.singleRadio(joinRadio) or nil

Integrations.provide("voice", {
    id = "mumble-voip",
    resources = { "mumble-voip", "mumble-voip-fivem" },
    conflicts = { "pma-voice" },
    priority = 40,
    features = {
        listen = false, secureRanges = false, channels = 1, volume = false,
        events = { "ready", "plugin", "radioEnabled", "radioChannel", "radioFrequency" },
    },
    setRadio = function(src, channel, frequency, previous)
        if frequency then
            ranges.permit(src, true, frequency, frequency)
        elseif previous then
            ranges.permit(src, false, previous, previous)
        end
        TriggerClientEvent("te_bridge:voiceRelay:team", src, frequency or false)
    end,
    setActiveRadio = function() end,
    secureRange = function(secured, from, to) ranges.secure(secured, from, to) end,
    permitRange = function(src, permitted, from, to) ranges.permit(src, permitted, from, to) end,
    permittedRanges = function(src) return ranges.permitted(src) end,
    phoneCall = function(a, b, on) calls.link(a, b, on) end,
    -- client
    enableRadio = function(on)
        voip():SetMumbleProperty("radioEnabled", on)
        radio.enable(on)
    end,
    setFrequency = function(channel, frequency) radio.setFrequency(channel, frequency) end,
    selectChannel = function(channel) radio.select(channel) end,
    isTalking = function(serverId)
        local player = GetPlayerFromServerId(serverId)
        if not player or player == -1 then return false end
        return NetworkIsPlayerTalking(player) == true
    end,
    state = function()
        return {
            plugin = MumbleIsConnected() and "IN_INGAME_CHANNEL" or "NOT_CONNECTED",
            meters = 0, range = 1, ranges = 1, muted = false, megaphone = false,
            radioEnabled = radio.enabled, activeChannel = radio.active, frequency = radio.frequency(),
        }
    end,
})

if server then
    AddEventHandler("playerDropped", function()
        local src = source
        ranges.drop(src)
        calls.drop(src)
    end)
    return
end

RegisterNetEvent("te_bridge:voiceRelay:team", function(frequency)
    if VoiceKit.active(ID) then radio.setTeam(frequency or nil) end
end)

RegisterNetEvent("te_bridge:voiceRelay:call", function(id)
    if not VoiceKit.active(ID) then return end
    if id then voip():SetCallChannel(id) else voip():removePlayerFromCall() end
end)

AddEventHandler("mumble:Initialised", function()
    if not VoiceKit.active(ID) then return end
    VoiceKit.emit("plugin", "IN_INGAME_CHANNEL")
    VoiceKit.emit("ready")
end)

AddEventHandler("mumbleDisconnected", function()
    if VoiceKit.active(ID) then VoiceKit.emit("plugin", "NOT_CONNECTED") end
end)
