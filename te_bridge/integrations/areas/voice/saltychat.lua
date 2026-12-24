-- Voice provider SaltyChat (TeamSpeak, resource "saltychat"). Exports, events and state bags as of SaltyChat 1.2.4.
-- Unsupported: mute (its only way, SetPlayerAlive(false), also makes the player deaf), listening from another
-- player's position, mute per radio channel, speaker and mute in calls (SetPhoneSpeaker has no effect in 1.2.4),
-- the old-phone effect, who is receiving on the radio.
-- Radio channels are names: te_bridge uses "te_<frequency>". Two slots are connected: the active one as primary,
-- the last other slot that got a frequency as secondary. Secured ranges are kept by te_bridge; the server removes a
-- player without a permit from such a channel as soon as SaltyChat lists them as a member.

local SALTY = "saltychat"
local ID = "saltychat"
local PREFIX = "te_"
local MEMBER_KEY = "SaltyChat_RadioChannelMember:"

-- the export takes 0–1.6 (160 %); the contract has 0–1
local MAX_VOLUME = 1.6

-- SaltyChat's plugin states (-1 … 3) in the vocabulary of `plugin`
local PLUGIN_STATES = { [2] = "IN_INGAME_CHANNEL", [3] = "IN_EXCLUDED_CHANNEL", [1] = "CONNECTED" }

local server = Integrations.IS_SERVER
local ranges = server and VoiceKit.ranges() or nil

local members = {}   -- server: [channel name] = { [src] = true } as last seen

local function channelName(frequency)
    if not frequency or frequency == "0" then return nil end
    return PREFIX .. frequency
end

local function removeIntruders()
    for name, list in pairs(members) do
        for src in pairs(list) do
            if not ranges.allowed(src, name:sub(#PREFIX + 1)) then exports[SALTY]:RemovePlayerRadioChannel(src, name) end
        end
    end
end

local nextCall = 0
local calls = server and VoiceKit.calls(function()
    nextCall = nextCall + 1
    return PREFIX .. "call_" .. nextCall
end, function(src, id, old)
    if old then exports[SALTY]:RemovePlayersFromCall(old, { src }) end
    if id then exports[SALTY]:AddPlayersToCall(id, { src }) end
end) or nil

-- client radio: frequency per slot, active = primary, second = secondary
local slots, active, second, enabled, team = {}, 1, nil, true, nil
local connected = { primary = nil, secondary = nil }
local pluginText, rangeIndex, rangeCount, micMuted = "NOT_CONNECTED", 1, 1, false

local function sync()
    local primary = enabled and (channelName(team) or channelName(slots[active])) or nil
    local secondary = enabled and second and channelName(slots[second]) or nil
    if primary ~= connected.primary then
        connected.primary = primary
        exports[SALTY]:SetRadioChannel(primary, true)
    end
    if secondary ~= connected.secondary then
        connected.secondary = secondary
        exports[SALTY]:SetRadioChannel(secondary, false)
    end
end

Integrations.provide("voice", {
    id = "saltychat",
    resources = { SALTY },
    priority = 20,
    features = {
        listen = false, secureRanges = "bridge", channels = 2, volume = "global", pluginState = true,
        events = { "ready", "plugin", "range", "talking", "micMuted", "megaphone", "radioEnabled", "radioChannel",
            "radioFrequency", "radioTalking" },
    },
    -- team radio: the client puts the team frequency on the primary slot until it is taken away
    setRadio = function(src, channel, frequency, previous)
        if frequency then
            ranges.secure(true, frequency, frequency)
            ranges.permit(src, true, frequency, frequency)
        elseif previous then
            ranges.permit(src, false, previous, previous)
        end
        TriggerClientEvent("te_bridge:voiceRelay:team", src, frequency or false)
    end,
    setActiveRadio = function() end,
    -- a lock and a lost permit also count for those who are in the channel already
    secureRange = function(secured, from, to)
        ranges.secure(secured, from, to)
        if secured then removeIntruders() end
    end,
    permitRange = function(src, permitted, from, to)
        ranges.permit(src, permitted, from, to)
        if not permitted then removeIntruders() end
    end,
    permittedRanges = function(src) return ranges.permitted(src) end,
    phoneCall = function(a, b, on) calls.link(a, b, on) end,
    -- client
    enableRadio = function(on)
        enabled = on
        sync()
        VoiceKit.emit("radioEnabled", on)
    end,
    setFrequency = function(channel, frequency)
        slots[channel] = frequency ~= "0" and frequency or nil
        if channel ~= active then
            if slots[channel] then
                second = channel
            elseif second == channel then
                second = nil
            end
        end
        sync()
        VoiceKit.emit("radioFrequency", channel, frequency)
    end,
    selectChannel = function(channel)
        if channel == active then return end
        if second == channel then second = slots[active] and active or nil end
        active = channel
        sync()
        VoiceKit.emit("radioChannel", channel)
    end,
    setVolume = function(_, volume) exports[SALTY]:SetRadioVolume(volume * MAX_VOLUME) end,
    getVolume = function()
        local volume = tonumber(exports[SALTY]:GetRadioVolume())
        return volume and math.min(1.0, volume / MAX_VOLUME) or nil
    end,
    radioTalking = function(talking, channel)
        local key = (channel == active and "primaryRadio") or (channel == second and "secondaryRadio") or nil
        if key then ExecuteCommand((talking and "+" or "-") .. key) end
    end,
    -- SaltyChat drives the game's talking flag (SetPlayerTalkingOverride)
    isTalking = function(serverId)
        local player = GetPlayerFromServerId(serverId)
        if not player or player == -1 then return false end
        return NetworkIsPlayerTalking(player) == true
    end,
    state = function()
        local state = tonumber(exports[SALTY]:GetPluginState())
        return {
            plugin = state and PLUGIN_STATES[state] or pluginText,
            meters = tonumber(exports[SALTY]:GetVoiceRange()) or 0, range = rangeIndex, ranges = rangeCount,
            muted = micMuted, megaphone = LocalPlayer.state.SaltyChat_IsUsingMegaphone == true,
            radioEnabled = enabled, activeChannel = active, frequency = slots[active] or "0",
        }
    end,
})

if server then
    local function sourceOfTeamSpeakName(name)
        for _, id in ipairs(GetPlayers()) do
            local src = tonumber(id)
            local player = src and Player(src)
            if player and player.state.SaltyChat_TeamSpeakName == name then return src end
        end
        return nil
    end

    -- SaltyChat publishes the members of each radio channel (TeamSpeak names) in GlobalState
    AddStateBagChangeHandler(nil, "global", function(_, key, value)
        if type(key) ~= "string" or key:sub(1, #MEMBER_KEY) ~= MEMBER_KEY or not VoiceKit.active(ID) then return end
        local name = key:sub(#MEMBER_KEY + 1)
        if name:sub(1, #PREFIX) ~= PREFIX then return end
        local frequency = name:sub(#PREFIX + 1)
        if not tonumber(frequency) then return end
        local now = {}
        for _, teamSpeakName in ipairs(type(value) == "table" and value or {}) do
            local src = sourceOfTeamSpeakName(teamSpeakName)
            if src then
                if ranges.allowed(src, frequency) then
                    now[src] = true
                else
                    exports[SALTY]:RemovePlayerRadioChannel(src, name)
                end
            end
        end
        local before = members[name] or {}
        for src in pairs(now) do
            if not before[src] then VoiceKit.emit("radioFrequency", src, 1, frequency) end
        end
        for src in pairs(before) do
            if not now[src] then VoiceKit.emit("radioFrequency", src, 1, "0") end
        end
        members[name] = next(now) and now or nil
    end)

    AddEventHandler("playerDropped", function()
        local src = source
        ranges.drop(src)
        calls.drop(src)
        for _, list in pairs(members) do list[src] = nil end
    end)
    return
end

RegisterNetEvent("te_bridge:voiceRelay:team", function(frequency)
    if not VoiceKit.active(ID) then return end
    team = frequency or nil
    sync()
end)

AddEventHandler("SaltyChat_PluginStateChanged", function(state)
    if not VoiceKit.active(ID) then return end
    local text = PLUGIN_STATES[tonumber(state)] or "NOT_CONNECTED"
    local wasReady = pluginText == "IN_INGAME_CHANNEL"
    pluginText = text
    VoiceKit.emit("plugin", text)
    if text == "IN_INGAME_CHANNEL" and not wasReady then VoiceKit.emit("ready") end
end)

AddEventHandler("SaltyChat_TalkStateChanged", function(talking)
    if VoiceKit.active(ID) then VoiceKit.emit("talking", talking == true) end
end)

-- index counts from 0
AddEventHandler("SaltyChat_VoiceRangeChanged", function(range, index, count)
    if not VoiceKit.active(ID) then return end
    rangeIndex = (tonumber(index) or 0) + 1
    rangeCount = tonumber(count) or rangeCount
    VoiceKit.emit("range", tonumber(range) or 0, rangeIndex)
end)

AddEventHandler("SaltyChat_MicStateChanged", function(muted)
    if not VoiceKit.active(ID) then return end
    micMuted = muted == true
    VoiceKit.emit("micMuted", micMuted)
end)

-- only fired with RequestRadioTrafficStates in SaltyChat's config; carries no server id
AddEventHandler("SaltyChat_RadioTrafficStateChanged", function(primaryReceive, primaryTransmit, secondaryReceive, secondaryTransmit)
    if not VoiceKit.active(ID) then return end
    local talking = primaryTransmit == true or secondaryTransmit == true
    VoiceKit.emit("radioTalking", talking, (secondaryTransmit == true and second) or active)
end)

AddStateBagChangeHandler("SaltyChat_IsUsingMegaphone", nil, function(bagName, _, value)
    if bagName ~= "player:" .. GetPlayerServerId(PlayerId()) or not VoiceKit.active(ID) then return end
    VoiceKit.emit("megaphone", value == true)
end)
