-- Voice provider pma-voice (FiveM's own Mumble). Exports, events and state bags as of pma-voice v7.0.0; the radio
-- volume getter returns 0–1 there and 0–100 on main (7.0.1), both are read.
-- What pma-voice cannot do and stays unsupported: listening from another player's position (it only has a global
-- listener mode, which it switches on by itself in spectator mode), mute per radio channel, speaker and mute in
-- calls, the old-phone effect. One radio channel per player: te_bridge keeps the frequency of every slot and
-- connects the active one. Secured ranges are kept by te_bridge; a player who joins one without a permit is
-- removed again by the server (a modified client can still hear a moment).

local PMA = "pma-voice"
local ID = "pma-voice"

local server = Integrations.IS_SERVER
local ranges = server and VoiceKit.ranges() or nil
local teamBefore = {}   -- [src] = radio channel before the team frequency (server)
local nextCall = 0
local calls = server and VoiceKit.calls(function()
    nextCall = nextCall + 1
    return nextCall
end, function(src, id) exports[PMA]:setPlayerCall(src, id or 0) end) or nil

local radio = not server and VoiceKit.singleRadio(function(frequency)
    exports[PMA]:setRadioChannel(VoiceKit.number(frequency) or 0)
end) or nil

local function radioChannelOf(src)
    local player = Player(src)
    return tonumber(player and player.state.radioChannel) or 0
end

local voiceModes = nil

local function ownBag() return "player:" .. GetPlayerServerId(PlayerId()) end

Integrations.provide("voice", {
    id = "pma-voice",
    resources = { PMA },
    priority = 30,
    features = {
        listen = false, secureRanges = "bridge", channels = 1, volume = "global",
        events = { "ready", "plugin", "range", "radioEnabled", "radioChannel", "radioFrequency", "radioTalking",
            "radioReceiving", "radioVolume" },
    },
    -- pma-voice mutes with these natives itself (/muteply) and mirrors the flag in the state bag `muted`
    setMuted = function(src, muted)
        MumbleSetPlayerMuted(src, muted)
        Player(src).state:set("muted", muted, true)
    end,
    isMuted = function(src) return MumbleIsPlayerMuted(src) == true end,
    -- team radio: replaces the one channel of the player, the one before comes back afterwards
    setRadio = function(src, channel, frequency, previous)
        if frequency then
            ranges.secure(true, frequency, frequency)
            ranges.permit(src, true, frequency, frequency)
            if teamBefore[src] == nil then teamBefore[src] = radioChannelOf(src) end
            exports[PMA]:setPlayerRadio(src, VoiceKit.number(frequency))
        else
            local before = teamBefore[src] or 0
            teamBefore[src] = nil
            if previous then ranges.permit(src, false, previous, previous) end
            exports[PMA]:setPlayerRadio(src, before)
        end
    end,
    setActiveRadio = function(channel)
        if channel then exports[PMA]:setVoiceProperty("radioEnabled", true) end
    end,
    -- a lock also counts for those who are in the channel already
    secureRange = function(secured, from, to)
        ranges.secure(secured, from, to)
        if not secured then return end
        for _, id in ipairs(GetPlayers()) do
            local src = tonumber(id)
            local current = src and radioChannelOf(src) or 0
            if current ~= 0 and not ranges.allowed(src, current) then exports[PMA]:setPlayerRadio(src, 0) end
        end
    end,
    permitRange = function(src, permitted, from, to)
        ranges.permit(src, permitted, from, to)
        local current = radioChannelOf(src)
        if not permitted and current ~= 0 and not ranges.allowed(src, current) then
            exports[PMA]:setPlayerRadio(src, 0)
        end
    end,
    permittedRanges = function(src) return ranges.permitted(src) end,
    phoneCall = function(a, b, on) calls.link(a, b, on) end,
    -- client
    enableRadio = function(on)
        if on then
            exports[PMA]:setVoiceProperty("radioEnabled", true)
            radio.enable(true)
        else
            radio.enable(false)
            exports[PMA]:setVoiceProperty("radioEnabled", false)
        end
    end,
    setFrequency = function(channel, frequency) radio.setFrequency(channel, frequency) end,
    selectChannel = function(channel) radio.select(channel) end,
    setVolume = function(_, volume) exports[PMA]:setRadioVolume(math.floor(volume * 100 + 0.5)) end,
    getVolume = function()
        local volume = tonumber(exports[PMA]:getRadioVolume())
        if not volume then return nil end
        if volume > 1 then volume = volume / 100 end
        return volume
    end,
    radioTalking = function(talking, channel)
        if channel ~= radio.active then return end
        ExecuteCommand(talking and "+radiotalk" or "-radiotalk")
    end,
    isTalking = function(serverId)
        local player = GetPlayerFromServerId(serverId)
        if not player or player == -1 then return false end
        return MumbleIsPlayerTalking(player) == true
    end,
    state = function()
        if not voiceModes then
            TriggerEvent("pma-voice:settingsCallback", function(cfg)
                voiceModes = type(cfg) == "table" and type(cfg.voiceModes) == "table" and #cfg.voiceModes or nil
            end)
        end
        local proximity = LocalPlayer.state.proximity or {}
        return {
            plugin = MumbleIsConnected() and "IN_INGAME_CHANNEL" or "NOT_CONNECTED",
            meters = tonumber(proximity.distance) or 0, range = tonumber(proximity.index) or 1,
            ranges = voiceModes or 3, muted = false, megaphone = false,
            radioEnabled = radio.enabled and (tonumber(LocalPlayer.state.disableRadio) or 0) == 0,
            activeChannel = radio.active, frequency = radio.frequency(),
        }
    end,
})

if server then
    -- Joins go through pma-voice (export or its own net event); the state bag is the one place that sees all of them.
    AddStateBagChangeHandler("radioChannel", nil, function(bagName, _, value)
        if not VoiceKit.active(ID) then return end
        local src = VoiceKit.bagPlayer(bagName)
        if not src then return end
        local channel = tonumber(value) or 0
        if channel ~= 0 and not ranges.allowed(src, channel) then
            Citizen.SetTimeout(0, function() exports[PMA]:setPlayerRadio(src, 0) end)
            return
        end
        VoiceKit.emit("radioFrequency", src, 1, channel ~= 0 and tostring(value) or "0")
    end)

    AddEventHandler("playerDropped", function()
        local src = source
        ranges.drop(src)
        calls.drop(src)
        teamBefore[src] = nil
    end)
    return
end

local function own(bagName) return bagName == ownBag() end

AddEventHandler("mumbleConnected", function()
    if not VoiceKit.active(ID) then return end
    VoiceKit.emit("plugin", "IN_INGAME_CHANNEL")
    VoiceKit.emit("ready")
end)

AddEventHandler("mumbleDisconnected", function()
    if VoiceKit.active(ID) then VoiceKit.emit("plugin", "NOT_CONNECTED") end
end)

AddStateBagChangeHandler("proximity", nil, function(bagName, _, value)
    if not own(bagName) or not VoiceKit.active(ID) or type(value) ~= "table" then return end
    VoiceKit.emit("range", tonumber(value.distance) or 0, tonumber(value.index) or 1)
end)

AddStateBagChangeHandler("disableRadio", nil, function(bagName, _, value)
    if not own(bagName) or not VoiceKit.active(ID) then return end
    VoiceKit.emit("radioEnabled", radio.enabled and (tonumber(value) or 0) == 0)
end)

-- `radio` is the radio volume 0–100, not the channel
AddStateBagChangeHandler("radio", nil, function(bagName, _, value)
    if not own(bagName) or not VoiceKit.active(ID) or not tonumber(value) then return end
    local volume = tonumber(value) / 100
    VoiceKit.emit("radioVolume", radio.active, volume)
    for channel in pairs(radio.slots) do
        if channel ~= radio.active then VoiceKit.emit("radioVolume", channel, volume) end
    end
end)

AddEventHandler("pma-voice:radioActive", function(talking)
    if VoiceKit.active(ID) then VoiceKit.emit("radioTalking", talking == true, radio.active) end
end)

-- main sends it to the speaker as well
RegisterNetEvent("pma-voice:setTalkingOnRadio", function(serverId, talking)
    if not VoiceKit.active(ID) or tonumber(serverId) == GetPlayerServerId(PlayerId()) then return end
    VoiceKit.emit("radioReceiving", talking == true, radio.active, tonumber(serverId))
end)

RegisterNetEvent("pma-voice:radioChangeRejected", function()
    if VoiceKit.active(ID) then radio.lost() end
end)
