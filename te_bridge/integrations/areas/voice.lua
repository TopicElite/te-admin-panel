-- Voice chat, for staff tools that watch a player (spectate).
--   Server: setVoiceMuted(src, muted) mutes or frees a player, isVoiceMuted(src) → true | false | nil (unknown).
--   Client: setVoiceListenTarget(serverId | false) hears from another player's position (false = own again),
--           getVoiceListenTarget() → serverId | false | nil (unknown).
-- Radio (optional), for a team channel (an arena):
--   Server: setRadioFrequency(src, channel, frequency | false) puts a player on a secured frequency in radio
--           channel `channel` (false = takes it away again).
--   Client: setActiveRadioChannel(channel | false) makes that channel the one the player talks in (false =
--           back to the one before).
-- Radio device (optional), for a radio script (te_radio) and a voice display (te_hud). Frequencies are strings
-- ("911.0"), "0" = no frequency in that channel:
--   Server: setRadioRangeSecured(secured, from, to) locks a range of frequencies for everybody without a permit,
--           setRadioRangePermitted(src, permitted, from, to) gives or takes the permit of one player,
--           getRadioPermittedRanges(src) → { { from, to } } | nil.
--   Client: setRadioEnabled(on), setRadioChannelFrequency(channel, frequency), selectRadioChannel(channel),
--           setRadioChannelMuted(channel, muted), isRadioChannelMuted(channel), setRadioChannelVolume(channel,
--           volume 0–1), getRadioChannelVolume(channel), setRadioTalking(talking, channel),
--           getVoiceState() → { plugin, meters, range, ranges, muted, megaphone, radioEnabled, activeChannel,
--           frequency } | nil.
--   Events of the provider as local events (client): te_bridge:voice:ready(), :plugin(state),
--   :range(meters, index from 1), :talking(bool), :micMuted(bool), :megaphone(bool), :radioEnabled(bool),
--   :radioChannel(channel), :radioFrequency(channel, frequency), :radioTalking(talking, channel),
--   :radioReceiving(receiving, channel, serverId), :radioVolume(channel, volume), :radioMuted(channel, muted);
--   server: te_bridge:voice:radioFrequency(src, channel, frequency).
-- Phone calls (optional), for a phone script (te_phone):
--   Server: setPhoneCall(a, b, on, oldEffect) connects or parts two players in a call (oldEffect = the sound of
--           an old phone or a phone booth), setPhoneSpeaker(src, on) lets the players around hear the call,
--           setPhoneMuted(src, muted) mutes a player in his calls.
--   Client: isPlayerTalking(serverId) → true | false | nil (unknown). `plugin` is the state text of the voice
--   script (yaca-voice: "IN_INGAME_CHANNEL" = the player talks in the game channel, "NOT_CONNECTED" …).
-- Every export returns false or nil when no voice script handles the area; nothing happens then.

Integrations.area("voice", {
    side = "shared",
    required = { "setMuted", "isMuted" },
    optional = { "setListenTarget", "getListenTarget", "setRadio", "setActiveRadio",
        "secureRange", "permitRange", "permittedRanges",
        "enableRadio", "setFrequency", "selectChannel", "muteChannel", "isChannelMuted", "setVolume", "getVolume",
        "radioTalking", "state", "phoneCall", "phoneSpeaker", "phoneMute", "isTalking" },
})

local YACA = "yaca-voice"

Integrations.provide("voice", {
    id = "yaca-voice",
    resources = { YACA },
    -- yaca-voice mutes through its "alive status": false = muted
    setMuted = function(src, muted) exports[YACA]:setPlayerAliveStatus(src, not muted) end,
    -- getPlayerAliveStatus returns the forced mute flag (true = muted), unlike its name (yaca-voice 3.3.2)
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

-- yaca-voice events under neutral names (see the head of this file). Only yaca-voice triggers them.
local function forward(yacaEvent, bridgeEvent, map)
    AddEventHandler("yaca:external:" .. yacaEvent, function(...)
        if map then
            TriggerEvent("te_bridge:voice:" .. bridgeEvent, map(...))
        else
            TriggerEvent("te_bridge:voice:" .. bridgeEvent, ...)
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

--- A frequency as the voice script gets it: a string, "0" for none. Global for the tests.
function Voice_frequency(value)
    if value == nil or value == false then return "0" end
    local text = tostring(value)
    if text == "" or not tonumber(text) then return "0" end
    return text
end

if Integrations.IS_SERVER then
    exports("setVoiceMuted", function(src, muted)
        src = tonumber(src)
        if not src then return false end
        return (Integrations.call("voice", "setMuted", src, muted == true))
    end)

    exports("isVoiceMuted", function(src)
        src = tonumber(src)
        if not src then return nil end
        local ok, muted = Integrations.call("voice", "isMuted", src)
        if not ok then return nil end
        return muted == true
    end)

    local frequencies = {}   -- [src] = frequency set by setRadioFrequency

    exports("setRadioFrequency", function(src, channel, frequency)
        src, channel = tonumber(src), tonumber(channel)
        if not src or not channel then return false end
        frequency = frequency and tostring(frequency) or false
        local previous = frequencies[src]
        frequencies[src] = frequency or nil
        return (Integrations.call("voice", "setRadio", src, channel, frequency, previous))
    end)

    AddEventHandler("playerDropped", function() frequencies[source] = nil end)

    -- radio device
    exports("setRadioRangeSecured", function(secured, from, to)
        from, to = Voice_frequency(from), Voice_frequency(to or from)
        if from == "0" then return false end
        return (Integrations.call("voice", "secureRange", secured ~= false, from, to))
    end)

    exports("setRadioRangePermitted", function(src, permitted, from, to)
        src = tonumber(src)
        from, to = Voice_frequency(from), Voice_frequency(to or from)
        if not src or from == "0" then return false end
        return (Integrations.call("voice", "permitRange", src, permitted ~= false, from, to))
    end)

    -- phone calls
    exports("setPhoneCall", function(a, b, on, oldEffect)
        a, b = tonumber(a), tonumber(b)
        if not a or not b or a == b then return false end
        return (Integrations.call("voice", "phoneCall", a, b, on ~= false, oldEffect == true))
    end)

    exports("setPhoneSpeaker", function(src, on)
        src = tonumber(src)
        if not src then return false end
        return (Integrations.call("voice", "phoneSpeaker", src, on == true))
    end)

    exports("setPhoneMuted", function(src, muted)
        src = tonumber(src)
        if not src then return false end
        return (Integrations.call("voice", "phoneMute", src, muted == true))
    end)

    exports("getRadioPermittedRanges", function(src)
        src = tonumber(src)
        if not src then return nil end
        local ok, ranges = Integrations.call("voice", "permittedRanges", src)
        if not ok or type(ranges) ~= "table" then return nil end
        return ranges
    end)
else
    exports("setActiveRadioChannel", function(channel)
        return (Integrations.call("voice", "setActiveRadio", tonumber(channel) or false))
    end)

    exports("setVoiceListenTarget", function(serverId)
        local target = tonumber(serverId) or false
        return (Integrations.call("voice", "setListenTarget", target))
    end)

    exports("getVoiceListenTarget", function()
        local ok, target = Integrations.call("voice", "getListenTarget")
        if not ok then return nil end
        return tonumber(target) or false
    end)

    -- radio device
    local function device(name, ...)
        local ok, result = Integrations.call("voice", name, ...)
        if not ok then return nil end
        return result
    end

    exports("setRadioEnabled", function(on) return device("enableRadio", on == true) ~= nil end)
    exports("setRadioChannelFrequency", function(channel, frequency)
        channel = tonumber(channel)
        if not channel then return false end
        local ok = Integrations.call("voice", "setFrequency", channel, Voice_frequency(frequency))
        return ok
    end)
    exports("selectRadioChannel", function(channel)
        channel = tonumber(channel)
        if not channel then return false end
        return (Integrations.call("voice", "selectChannel", channel))
    end)
    exports("setRadioChannelMuted", function(channel, muted)
        channel = tonumber(channel)
        if not channel then return false end
        return (Integrations.call("voice", "muteChannel", channel, muted == true))
    end)
    exports("isRadioChannelMuted", function(channel)
        channel = tonumber(channel)
        if not channel then return nil end
        local muted = device("isChannelMuted", channel)
        if muted == nil then return nil end
        return muted == true
    end)
    exports("setRadioChannelVolume", function(channel, volume)
        channel, volume = tonumber(channel), tonumber(volume)
        if not channel or not volume then return false end
        return (Integrations.call("voice", "setVolume", channel, math.max(0.0, math.min(1.0, volume))))
    end)
    exports("getRadioChannelVolume", function(channel)
        channel = tonumber(channel)
        if not channel then return nil end
        return tonumber(device("getVolume", channel))
    end)
    exports("setRadioTalking", function(talking, channel)
        channel = tonumber(channel)
        if not channel then return false end
        return (Integrations.call("voice", "radioTalking", talking == true, channel))
    end)
    exports("isPlayerTalking", function(serverId)
        serverId = tonumber(serverId)
        if not serverId then return nil end
        local talking = device("isTalking", serverId)
        if talking == nil then return nil end
        return talking == true
    end)
    exports("getVoiceState", function()
        local state = device("state")
        return type(state) == "table" and state or nil
    end)
end
