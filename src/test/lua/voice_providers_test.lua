-- The voice providers of te_bridge (integrations/areas/voice/*.lua) against stubs of the voice scripts, both sides.
-- Start from the repository root: lua5.3 src/test/lua/voice_providers_test.lua

local PROVIDERS = { "mumble", "pma", "saltychat", "yaca" }

local side, started = "server", {}
local calls, events, toClient = {}, {}, {}
local handlers, bagHandlers, registered = {}, {}, {}
local resources = {}
local states = {}          -- [src] = state table of Player(src)
local mumbleMuted, talking = {}, {}
local connected = true

local function log(text) calls[#calls + 1] = text end

IsDuplicityVersion = function() return side == "server" end
GetResourceState = function(name) return started[name] and "started" or "missing" end
GetResourceMetadata = function() return nil end
GetCurrentResourceName = function() return "te_bridge" end
TriggerEvent = function(name, ...) events[#events + 1] = { name = name, args = { ... } } end
TriggerClientEvent = function(name, target, ...) toClient[#toClient + 1] = { name = name, target = target, args = { ... } } end
AddEventHandler = function(name, fn)
    handlers[name] = handlers[name] or {}
    table.insert(handlers[name], fn)
end
RegisterNetEvent = function(name, fn) if fn then AddEventHandler(name, fn) end end
AddStateBagChangeHandler = function(key, bag, fn) bagHandlers[#bagHandlers + 1] = { key = key, bag = bag, fn = fn } end
Citizen = { SetTimeout = function(_, fn) fn() end }
print = function() end
ExecuteCommand = function(command) log("command " .. command) end
MumbleSetPlayerMuted = function(src, muted) mumbleMuted[src] = muted; log("mumble mute " .. src .. " " .. tostring(muted)) end
MumbleIsPlayerMuted = function(src) return mumbleMuted[src] == true end
MumbleIsPlayerTalking = function(player) return talking[player] == true end
NetworkIsPlayerTalking = function(player) return talking[player] == true end
MumbleIsConnected = function() return connected end
GetPlayerFromServerId = function(id) return id == 99 and -1 or id + 100 end
PlayerId = function() return 0 end
GetPlayerServerId = function() return 1 end
GetPlayers = function() return { "7", "8" } end
LocalPlayer = { state = {} }
Player = function(src)
    states[src] = states[src] or {}
    local state = states[src]
    local bag = setmetatable({ set = function(_, key, value) state[key] = value end }, {
        __index = state, __newindex = state })
    return { state = bag }
end

local fx = dofile("src/test/lua/fx_exports.lua")   -- calls between resources lose what FiveM loses
exports = fx.exports(setmetatable({}, {
    __call = function(_, name, fn) registered[name] = fx.cross(fn) end,
    __index = function(_, resource) return resources[resource] end,
}))

--- A stub resource: every method call is logged as "<resource> <method> <args>"; `answers` gives return values.
local function stub(name, answers)
    resources[name] = setmetatable({}, { __index = function(_, method)
        return function(_, ...)
            local parts = { name, method }
            local args = table.pack(...)
            for i = 1, args.n do
                local arg = args[i]
                if type(arg) == "table" then
                    local list = {}
                    for _, v in ipairs(arg) do list[#list + 1] = tostring(v) end
                    parts[#parts + 1] = "{" .. table.concat(list, ",") .. "}"
                else
                    parts[#parts + 1] = tostring(arg)
                end
            end
            log(table.concat(parts, " "))
            local answer = answers and answers[method]
            if type(answer) == "function" then return answer(...) end
            return answer
        end
    end })
end

local function boot(newSide, running, choice)
    side, started = newSide, running or {}
    calls, events, toClient, handlers, bagHandlers, registered, states = {}, {}, {}, {}, {}, {}, {}
    mumbleMuted, talking = {}, {}
    Config = { integrations = { voice = choice or "auto" } }
    Integrations, VoiceKit, Voice_previousChannel = nil, nil, nil
    dofile("te_bridge/integrations/registry.lua")
    dofile("te_bridge/integrations/areas/voice.lua")
    for _, name in ipairs(PROVIDERS) do dofile("te_bridge/integrations/areas/voice/" .. name .. ".lua") end
end

local function reset()
    calls, events, toClient = {}, {}, {}
end

local function fire(name, ...)
    for _, fn in ipairs(handlers[name] or {}) do fn(...) end
end

local function fireBag(key, bagName, value)
    for _, h in ipairs(bagHandlers) do
        if (h.key == nil or h.key == key) and (h.bag == nil or h.bag == bagName) then h.fn(bagName, key, value) end
    end
end

local function has(entry)
    for _, c in ipairs(calls) do if c == entry then return true end end
    return false
end

local function emitted(name, ...)
    local want = { ... }
    for _, e in ipairs(events) do
        if e.name == "te_bridge:voice:" .. name then
            local same = true
            for i = 1, #want do
                if e.args[i] ~= want[i] then same = false break end
            end
            if same then return true end
        end
    end
    return false
end

local failures = 0
local function check(ok, what)
    if ok then
        io.write("ok   " .. what .. "\n")
    else
        failures = failures + 1
        io.write("FAIL " .. what .. "\n")
    end
end

for _, name in ipairs({ "pma-voice", "saltychat", "mumble-voip", "yaca-voice" }) do stub(name) end
stub("pma-voice", { getRadioVolume = 50 })
stub("saltychat", { GetPluginState = 2, GetVoiceRange = 8, GetRadioVolume = 0.8 })

-- ======================================================================
-- Choice
-- ======================================================================

boot("server", {})
local features = registered.getVoiceFeatures()
check(features.provider == nil and features.mute == false and features.listen == false and features.phone == false
    and features.pluginState == false, "no voice script: no provider, every feature false")
check(registered.setVoiceMuted(7, true) == false and registered.isVoiceMuted(7) == nil, "no voice script: mute unknown")

boot("server", { ["yaca-voice"] = true, saltychat = true, ["pma-voice"] = true })
check(registered.getVoiceFeatures().provider == "yaca-voice", "auto: yaca-voice before SaltyChat and pma-voice")
boot("server", { saltychat = true, ["pma-voice"] = true })
check(registered.getVoiceFeatures().provider == "saltychat", "auto: SaltyChat before pma-voice")
boot("server", { ["pma-voice"] = true, ["mumble-voip"] = true })
check(registered.getVoiceFeatures().provider == "pma-voice", "auto: pma-voice before mumble-voip")
boot("server", { ["pma-voice"] = true, ["mumble-voip"] = true }, "mumble-voip")
check(registered.getVoiceFeatures().provider == nil,
    "mumble-voip steps aside while pma-voice runs (pma-voice provides that name)")
boot("server", { ["mumble-voip-fivem"] = true })
check(registered.getVoiceFeatures().provider == "mumble-voip", "mumble-voip under its repository folder name")
boot("server", { ["pma-voice"] = true }, "saltychat")
check(registered.getVoiceFeatures().provider == nil, "a fixed provider that does not run: area off")

boot("server", { ["yaca-voice"] = true })
features = registered.getVoiceFeatures()
check(features.mute and features.listen == "target" and features.secureRanges == "voice" and features.channels == nil
    and features.volume == "channel" and features.channelMute and features.phoneSpeaker and features.phoneOldEffect
    and features.events.radioReceiving and features.events.radioMuted and features.pluginState == true,
    "yaca-voice: the whole contract")

-- ======================================================================
-- pma-voice (server)
-- ======================================================================

boot("server", { ["pma-voice"] = true })
features = registered.getVoiceFeatures()
check(features.provider == "pma-voice" and features.mute and features.listen == false and features.channels == 1
    and features.secureRanges == "bridge" and features.volume == "global" and not features.channelMute
    and features.phone and not features.phoneSpeaker and not features.phoneMute and not features.phoneOldEffect
    and features.events.radioReceiving and not features.events.talking and features.pluginState == false,
    "pma-voice: features (no client plugin)")
check(registered.setVoiceMuted(7, true) == true and has("mumble mute 7 true") and states[7].muted == true,
    "pma-voice: mute through the Mumble native, state bag muted mirrored")
check(registered.isVoiceMuted(7) == true, "pma-voice: isVoiceMuted reads the native")
registered.setVoiceMuted(7, false)
check(registered.isVoiceMuted(7) == false and states[7].muted == false, "pma-voice: unmute")

reset()
registered.setRadioRangeSecured(true, "911.0", "992.0")
registered.setRadioRangePermitted(8, true, "911.0", "992.0")
fireBag("radioChannel", "player:7", 950.0)
check(has("pma-voice setPlayerRadio 7 0") and not emitted("radioFrequency", 7),
    "pma-voice: a player without permit is removed from a secured frequency")
fireBag("radioChannel", "player:8", 950.0)
check(emitted("radioFrequency", 8, 1, "950.0"), "pma-voice: a permitted join is reported on the server")
fireBag("radioChannel", "player:7", 105.5)
check(emitted("radioFrequency", 7, 1, "105.5"), "pma-voice: open frequencies are free")
local ranges = registered.getRadioPermittedRanges(8)
check(#ranges == 1 and ranges[1].from == "911.0" and ranges[1].to == "992.0", "pma-voice: permits kept by te_bridge")
reset()
states[8] = { radioChannel = 950.0 }
registered.setRadioRangePermitted(8, false, "911.0", "992.0")
check(has("pma-voice setPlayerRadio 8 0"), "pma-voice: revoking the permit removes the player from the channel")
reset()
states[7], states[8] = { radioChannel = 123.4 }, { radioChannel = 123.4 }
registered.setRadioRangePermitted(8, true, "123.4", "123.4")
registered.setRadioRangeSecured(true, "123.4", "123.4")
check(has("pma-voice setPlayerRadio 7 0") and not has("pma-voice setPlayerRadio 8 0"),
    "pma-voice: a new lock takes out who is in the channel without a permit, and nobody else")
registered.setRadioRangeSecured(false, "123.4", "123.4")
registered.setRadioRangePermitted(8, false, "123.4", "123.4")

reset()
states[7] = { radioChannel = 105.5 }
registered.setRadioFrequency(7, 9, "201.1")
check(has("pma-voice setPlayerRadio 7 201.1"), "pma-voice: team radio replaces the one channel")
check(VoiceKit.number(7791.199999999255) == 7791.2 and VoiceKit.number("7791.2") == 7791.2 and VoiceKit.number("x") == nil,
    "frequency: a hair off is the same channel")
fireBag("radioChannel", "player:7", 201.1)
check(emitted("radioFrequency", 7, 1, "201.1"), "pma-voice: the team frequency is permitted for the player")
registered.setRadioFrequency(7, 9, false)
check(has("pma-voice setPlayerRadio 7 105.5"), "pma-voice: leaving the team radio restores the channel before")

reset()
registered.setPhoneCall(7, 8, true)
check(has("pma-voice setPlayerCall 7 1") and has("pma-voice setPlayerCall 8 1"), "pma-voice: a call shares one call channel")
registered.setPhoneCall(7, 9, true)
check(has("pma-voice setPlayerCall 9 1"), "pma-voice: a conference joins the same channel")
check(registered.setPhoneSpeaker(7, true) == false and registered.setPhoneMuted(7, true) == false,
    "pma-voice: speaker and mute in calls are not supported")
reset()
registered.setPhoneCall(7, 8, false)
check(not has("pma-voice setPlayerCall 7 0") and has("pma-voice setPlayerCall 8 0"),
    "pma-voice: hanging up leaves the call only without another link")
registered.setPhoneCall(7, 9, false)
check(has("pma-voice setPlayerCall 7 0") and has("pma-voice setPlayerCall 9 0"), "pma-voice: last link gone, out of the call")
reset()
registered.setPhoneCall(7, 8, true)
check(has("pma-voice setPlayerCall 7 2"), "pma-voice: a new call gets a new channel")
reset()
source = 8
fire("playerDropped")
source = nil
check(has("pma-voice setPlayerCall 7 0") and not has("pma-voice setPlayerCall 8 0"),
    "pma-voice: the partner of a player who left is out of the call, the one who left gets no call")

-- ======================================================================
-- SaltyChat (server)
-- ======================================================================

boot("server", { saltychat = true })
features = registered.getVoiceFeatures()
check(features.provider == "saltychat" and not features.mute and features.listen == false and features.channels == 2
    and features.secureRanges == "bridge" and features.events.megaphone and not features.events.radioReceiving
    and features.pluginState == true, "saltychat: features (no mute: it would make the player deaf)")
check(registered.setVoiceMuted(7, true) == false and registered.isVoiceMuted(7) == nil, "saltychat: mute not supported")
states[7] = { SaltyChat_TeamSpeakName = "ts7" }
states[8] = { SaltyChat_TeamSpeakName = "ts8" }
registered.setRadioRangeSecured(true, "911.0", "992.0")
registered.setRadioRangePermitted(8, true, "911.0", "992.0")
reset()
fireBag("SaltyChat_RadioChannelMember:te_950.0", "global", { "ts7", "ts8" })
check(has("saltychat RemovePlayerRadioChannel 7 te_950.0") and emitted("radioFrequency", 8, 1, "950.0")
    and not emitted("radioFrequency", 7), "saltychat: an unpermitted member is removed, the permitted one reported")
reset()
registered.setRadioRangePermitted(8, false, "911.0", "992.0")
check(has("saltychat RemovePlayerRadioChannel 8 te_950.0"), "saltychat: a lost permit takes the player out of the channel")
registered.setRadioRangePermitted(8, true, "911.0", "992.0")
fireBag("SaltyChat_RadioChannelMember:te_123.4", "global", { "ts7", "ts8" })
registered.setRadioRangePermitted(8, true, "123.4", "123.4")
reset()
registered.setRadioRangeSecured(true, "123.4", "123.4")
check(has("saltychat RemovePlayerRadioChannel 7 te_123.4") and not has("saltychat RemovePlayerRadioChannel 8 te_123.4"),
    "saltychat: a new lock takes out who is in the channel without a permit")
reset()
fireBag("SaltyChat_RadioChannelMember:te_950.0", "global", {})
check(emitted("radioFrequency", 8, 1, "0"), "saltychat: leaving the channel is reported")
reset()
fireBag("SaltyChat_RadioChannelMember:police", "global", { "ts7" })
check(#calls == 0 and #events == 0, "saltychat: channels of other scripts are left alone")
reset()
registered.setRadioFrequency(7, 9, "201.1")
check(toClient[1] and toClient[1].name == "te_bridge:voiceRelay:team" and toClient[1].target == 7
    and toClient[1].args[1] == "201.1", "saltychat: team radio goes to the client")
reset()
registered.setPhoneCall(7, 8, true)
check(has("saltychat AddPlayersToCall te_call_1 {7}") and has("saltychat AddPlayersToCall te_call_1 {8}"),
    "saltychat: a call is one SaltyChat call id")
registered.setPhoneCall(7, 8, false)
check(has("saltychat RemovePlayersFromCall te_call_1 {7}") and has("saltychat RemovePlayersFromCall te_call_1 {8}"),
    "saltychat: hanging up removes both")

-- ======================================================================
-- mumble-voip (server)
-- ======================================================================

boot("server", { ["mumble-voip"] = true })
features = registered.getVoiceFeatures()
check(features.provider == "mumble-voip" and not features.mute and features.listen == false and features.channels == 1
    and features.secureRanges == false and features.volume == false and not features.radioTalk and features.phone,
    "mumble-voip: features")
check(Voice_mumbleChannel("911.5") == 911500 and Voice_mumbleChannel("911.51") == 911510 and Voice_mumbleChannel("0") == 0,
    "mumble-voip: frequency × 10 keeps the decimal apart")
reset()
registered.setRadioFrequency(7, 9, "201.1")
check(toClient[1] and toClient[1].name == "te_bridge:voiceRelay:team" and toClient[1].args[1] == "201.1",
    "mumble-voip: team radio goes to the client")
reset()
registered.setPhoneCall(7, 8, true)
check(#toClient == 2 and toClient[1].name == "te_bridge:voiceRelay:call" and toClient[1].args[1] == 1,
    "mumble-voip: calls go to both clients")
check(registered.setRadioRangePermitted(8, true, "911.0", "992.0") == true and #registered.getRadioPermittedRanges(8) == 1,
    "mumble-voip: permits are kept, though not enforced")

-- ======================================================================
-- pma-voice (client)
-- ======================================================================

boot("client", { ["pma-voice"] = true })
reset()
registered.setRadioChannelFrequency(1, "911.0")
check(has("pma-voice setRadioChannel 911.0") and emitted("radioFrequency", 1, "911.0"),
    "pma-voice: the active slot is connected")
reset()
registered.setRadioChannelFrequency(2, "105.0")
check(#calls == 0 and emitted("radioFrequency", 2, "105.0"), "pma-voice: another slot is only kept")
reset()
registered.selectRadioChannel(2)
check(has("pma-voice setRadioChannel 105.0") and emitted("radioChannel", 2), "pma-voice: selecting a slot switches the channel")
reset()
registered.setRadioEnabled(false)
check(has("pma-voice setRadioChannel 0") and has("pma-voice setVoiceProperty radioEnabled false")
    and emitted("radioEnabled", false), "pma-voice: radio off leaves the channel")
reset()
registered.setRadioEnabled(true)
check(has("pma-voice setVoiceProperty radioEnabled true") and has("pma-voice setRadioChannel 105.0"),
    "pma-voice: radio on joins the channel again")
check(registered.getRadioChannelVolume(2) == 0.5, "pma-voice: volume 0–100 read as 0–1")
reset()
registered.setRadioChannelVolume(1, 0.3)
check(has("pma-voice setRadioVolume 30"), "pma-voice: one volume for the radio")
check(registered.setRadioChannelMuted(1, true) == false and registered.isRadioChannelMuted(1) == nil,
    "pma-voice: mute per channel not supported")
reset()
registered.setRadioTalking(true, 2)
registered.setRadioTalking(true, 1)
check(has("command +radiotalk") and #calls == 1, "pma-voice: talking by script only in the active slot")
check(registered.setVoiceListenTarget(7) == false and registered.getVoiceListenTarget() == nil,
    "pma-voice: listening from another player not supported")
talking[107] = true
check(registered.isPlayerTalking(7) == true and registered.isPlayerTalking(8) == false
    and registered.isPlayerTalking(99) == false, "pma-voice: talking from the Mumble native")
LocalPlayer.state = { proximity = { index = 2, distance = 7.0 }, disableRadio = 0 }
local state = registered.getVoiceState()
check(state.plugin == "IN_INGAME_CHANNEL" and state.meters == 7.0 and state.range == 2 and state.activeChannel == 2
    and state.frequency == "105.0" and state.radioEnabled == true, "pma-voice: state from te_bridge and the state bags")
reset()
fireBag("proximity", "player:1", { index = 3, distance = 15.0 })
fireBag("proximity", "player:5", { index = 1, distance = 3.0 })
check(emitted("range", 15.0, 3) and #events == 1, "pma-voice: own range change reported, others ignored")
reset()
fire("pma-voice:setTalkingOnRadio", 5, true)
fire("pma-voice:setTalkingOnRadio", 1, true)
check(emitted("radioReceiving", true, 2, 5) and #events == 1, "pma-voice: receiving from others, not from oneself")
reset()
fire("pma-voice:radioActive", true)
check(emitted("radioTalking", true, 2), "pma-voice: own radio talking")
reset()
fire("pma-voice:radioChangeRejected")
check(emitted("radioFrequency", 2, "0"), "pma-voice: a rejected channel empties the slot")
reset()
fire("mumbleConnected")
check(emitted("plugin", "IN_INGAME_CHANNEL") and emitted("ready"), "pma-voice: connected to Mumble")
check(registered.setActiveRadioChannel(9) == true, "pma-voice: the team channel needs nothing on the client")

-- ======================================================================
-- SaltyChat (client)
-- ======================================================================

boot("client", { saltychat = true })
reset()
registered.setRadioChannelFrequency(1, "911.0")
registered.setRadioChannelFrequency(5, "2001.0")
check(has("saltychat SetRadioChannel te_911.0 true") and has("saltychat SetRadioChannel te_2001.0 false"),
    "saltychat: active slot primary, the other one secondary")
reset()
registered.selectRadioChannel(5)
check(has("saltychat SetRadioChannel te_2001.0 true") and has("saltychat SetRadioChannel te_911.0 false"),
    "saltychat: selecting swaps primary and secondary")
reset()
registered.setRadioTalking(true, 1)
registered.setRadioTalking(true, 5)
registered.setRadioTalking(true, 3)
check(has("command +secondaryRadio") and has("command +primaryRadio") and #calls == 2,
    "saltychat: talking on the primary or secondary slot, nothing on others")
reset()
registered.setRadioChannelVolume(1, 0.5)
check(has("saltychat SetRadioVolume 0.8") and math.abs(registered.getRadioChannelVolume(1) - 0.5) < 0.001,
    "saltychat: volume 0–1 mapped to 0–1.6")
reset()
fire("SaltyChat_PluginStateChanged", 2)
check(emitted("plugin", "IN_INGAME_CHANNEL") and emitted("ready"), "saltychat: in game channel = ready")
reset()
fire("SaltyChat_PluginStateChanged", 1)
check(emitted("plugin", "CONNECTED") and not emitted("ready"), "saltychat: connected, wrong channel")
reset()
fire("SaltyChat_VoiceRangeChanged", 8.0, 1, 4)
check(emitted("range", 8.0, 2), "saltychat: range index counted from 1")
fire("SaltyChat_MicStateChanged", true)
fire("SaltyChat_TalkStateChanged", true)
check(emitted("micMuted", true) and emitted("talking", true), "saltychat: microphone and talking")
LocalPlayer.state = { SaltyChat_IsUsingMegaphone = true }
state = registered.getVoiceState()
check(state.plugin == "IN_INGAME_CHANNEL" and state.range == 2 and state.ranges == 4 and state.megaphone == true
    and state.muted == true and state.activeChannel == 5 and state.frequency == "2001.0", "saltychat: state")
reset()
fire("te_bridge:voiceRelay:team", "201.1")
check(has("saltychat SetRadioChannel te_201.1 true"), "saltychat: team frequency on the primary slot")
reset()
fire("te_bridge:voiceRelay:team", false)
check(has("saltychat SetRadioChannel te_2001.0 true"), "saltychat: after the team radio the slot comes back")
reset()
registered.setRadioEnabled(false)
check(has("saltychat SetRadioChannel nil true") and has("saltychat SetRadioChannel nil false"),
    "saltychat: radio off leaves both channels")
check(registered.setVoiceListenTarget(7) == false, "saltychat: listening not supported")

-- ======================================================================
-- mumble-voip (client)
-- ======================================================================

boot("client", { ["mumble-voip"] = true })
reset()
registered.setRadioChannelFrequency(1, "911.5")
check(has("mumble-voip SetRadioChannel 911500"), "mumble-voip: frequency as channel × 1000")
registered.setRadioChannelFrequency(1, "0")
check(has("mumble-voip removePlayerFromRadio"), "mumble-voip: no frequency leaves the radio")
reset()
fire("te_bridge:voiceRelay:call", 3)
fire("te_bridge:voiceRelay:call", false)
check(has("mumble-voip SetCallChannel 3") and has("mumble-voip removePlayerFromCall"), "mumble-voip: calls from the server")
reset()
fire("te_bridge:voiceRelay:team", "201.1")
check(has("mumble-voip SetRadioChannel 201100"), "mumble-voip: team frequency")
check(registered.setRadioChannelVolume(1, 0.5) == false and registered.setRadioTalking(true, 1) == false,
    "mumble-voip: volume and talking by script not supported")
reset()
fire("pma-voice:radioActive", true)
fire("mumbleConnected")
check(#events == 0, "mumble-voip: events of pma-voice are ignored")

if failures > 0 then
    io.write(failures .. " failed\n")
    os.exit(1)
end
io.write("all passed\n")
