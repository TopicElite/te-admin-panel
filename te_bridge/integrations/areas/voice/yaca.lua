-- Voice provider yaca-voice (TeamSpeak). Exports and yaca:external:* events as of yaca-voice 3.3.2, unchanged up to
-- 3.6.1. Covers the whole contract; the listening position follows the watched player.

local YACA = "yaca-voice"

Integrations.provide("voice", {
    id = "yaca-voice",
    resources = { YACA },
    priority = 10,
    features = { secureRanges = "voice", phoneOldEffect = true, pluginState = true },
    -- yaca-voice mutes through its "alive status": false = muted
    setMuted = function(src, muted) exports[YACA]:setPlayerAliveStatus(src, not muted) end,
    -- getPlayerAliveStatus returns the forced mute flag (true = muted), unlike its name
    isMuted = function(src) return exports[YACA]:getPlayerAliveStatus(src) == true end,
    setListenTarget = function(serverId) exports[YACA]:setSpectatingPlayer(serverId) end,
    getListenTarget = function() return exports[YACA]:getSpectatingPlayer() end,
    setRadio = function(src, channel, frequency, previous)
        local yaca = exports[YACA]
        if frequency then
            yaca:setSecuredRadioFrequency(true, frequency, frequency)
            yaca:setPermitRadioFrequency(src, true, frequency, frequency)
            yaca:setPlayerRadioChannel(src, channel, frequency)
        else
            yaca:setPlayerRadioChannel(src, channel, "0")
            if previous then yaca:setPermitRadioFrequency(src, false, previous, previous) end
        end
    end,
    setActiveRadio = function(channel)
        local yaca = exports[YACA]
        if channel then
            Voice_previousChannel = Voice_previousChannel or yaca:getActiveRadioChannel()
            yaca:enableRadio(true)
            yaca:setActiveRadioChannel(channel)
        else
            if Voice_previousChannel then yaca:setActiveRadioChannel(Voice_previousChannel) end
            Voice_previousChannel = nil
        end
    end,
    -- radio device (server)
    secureRange = function(secured, from, to) exports[YACA]:setSecuredRadioFrequency(secured, from, to) end,
    permitRange = function(src, permitted, from, to) exports[YACA]:setPermitRadioFrequency(src, permitted, from, to) end,
    permittedRanges = function(src)
        local list = {}
        for _, range in ipairs(exports[YACA]:getPermittedRadioFrequencies(src) or {}) do
            list[#list + 1] = { from = tostring(range.start), to = tostring(range["end"]) }
        end
        return list
    end,
    -- radio device (client)
    enableRadio = function(on) exports[YACA]:enableRadio(on) end,
    setFrequency = function(channel, frequency) exports[YACA]:changeRadioFrequencyRaw(channel, frequency) end,
    selectChannel = function(channel) exports[YACA]:setActiveRadioChannel(channel) end,
    muteChannel = function(channel, muted) exports[YACA]:muteRadioChannelRaw(channel, muted) end,
    isChannelMuted = function(channel) return exports[YACA]:isRadioChannelMuted(channel) end,
    setVolume = function(channel, volume) exports[YACA]:changeRadioChannelVolumeRaw(channel, volume) end,
    getVolume = function(channel) return exports[YACA]:getRadioChannelVolume(channel) end,
    radioTalking = function(talking, channel) exports[YACA]:radioTalkingStart(talking, channel) end,
    -- phone calls
    phoneCall = function(a, b, on, oldEffect)
        if oldEffect then exports[YACA]:callPlayerOldEffect(a, b, on) else exports[YACA]:callPlayer(a, b, on) end
    end,
    phoneSpeaker = function(src, on) exports[YACA]:enablePhoneSpeaker(src, on) end,
    phoneMute = function(src, muted) exports[YACA]:muteOnPhone(src, muted) end,
    isTalking = function(serverId) return exports[YACA]:isPlayerTalking(serverId) end,
    state = function()
        local yaca = exports[YACA]
        local ranges = yaca:getVoiceRanges() or {}
        local meters = yaca:getVoiceRange()
        local index = 1
        for i = 1, #ranges do
            if ranges[i] == meters then index = i break end
        end
        local channel = yaca:getActiveRadioChannel() or 1
        return {
            plugin = yaca:getPluginState() or "NOT_CONNECTED",
            meters = meters or 0, range = index, ranges = #ranges > 0 and #ranges or 1,
            muted = yaca:getMicrophoneMuteState() == true, megaphone = yaca:getCurrentMegaphoneState() == true,
            radioEnabled = yaca:isRadioEnabled() == true, activeChannel = channel,
            frequency = tostring(yaca:getRadioFrequency(channel) or "0"),
        }
    end,
})

-- yaca-voice events under neutral names. Only yaca-voice triggers them.
local function forward(yacaEvent, bridgeEvent, map)
    AddEventHandler("yaca:external:" .. yacaEvent, function(...)
        if map then
            VoiceKit.emit(bridgeEvent, map(...))
        else
            VoiceKit.emit(bridgeEvent, ...)
        end
    end)
end

local function flag(value) return value == true end

if Integrations.IS_SERVER then
    -- the server event names the player first
    forward("changedRadioFrequency", "radioFrequency", function(src, channel, frequency)
        return src, tonumber(channel), tostring(frequency or "0")
    end)
else
    forward("pluginInitialized", "ready", function() end)
    forward("pluginStateChanged", "plugin", function(state) return type(state) == "string" and state or "NOT_CONNECTED" end)
    -- yaca counts the range from 0
    forward("voiceRangeUpdate", "range", function(meters, index) return tonumber(meters) or 0, (tonumber(index) or 0) + 1 end)
    forward("isTalking", "talking", flag)
    -- true = muted
    forward("microphoneMuteStateChanged", "micMuted", flag)
    forward("megaphoneState", "megaphone", flag)
    forward("isRadioEnabled", "radioEnabled", flag)
    forward("changedActiveRadioChannel", "radioChannel", function(channel) return tonumber(channel) or 1 end)
    forward("setRadioFrequency", "radioFrequency", function(channel, frequency)
        return tonumber(channel) or 1, tostring(frequency or "0")
    end)
    forward("isRadioTalking", "radioTalking", function(talking, channel) return talking == true, tonumber(channel) end)
    forward("isRadioReceiving", "radioReceiving", function(receiving, channel, playerId)
        return receiving == true, tonumber(channel), tonumber(playerId)
    end)
    forward("setRadioVolume", "radioVolume", function(channel, volume) return tonumber(channel), tonumber(volume) end)
    forward("setRadioMuteState", "radioMuted", function(channel, muted) return tonumber(channel), muted == true end)
end
