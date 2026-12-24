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
--   Client: isPlayerTalking(serverId) → true | false | nil (unknown).
-- `plugin` uses a fixed vocabulary, whatever the voice script: "IN_INGAME_CHANNEL" (voice works),
-- "IN_EXCLUDED_CHANNEL" (connected, deliberately not in the game channel), "CONNECTED" (connected, wrong channel),
-- "NOT_CONNECTED", "OUTDATED_VERSION", "WRONG_TS_SERVER".
-- What the running voice script can do: getVoiceFeatures() on both sides (see VoiceKit.features below).
-- Every export returns false or nil when no voice script handles the area or the script lacks the function.
--
-- Providers live in integrations/areas/voice/: yaca-voice, saltychat, pma-voice, mumble-voip. Under "auto" the
-- first one that runs wins in that order.

Integrations.area("voice", {
    side = "shared",
    -- nothing is required: a voice script without mute (mumble-voip) still serves radio and calls
    required = {},
    optional = { "setMuted", "isMuted", "setListenTarget", "getListenTarget", "setRadio", "setActiveRadio",
        "secureRange", "permitRange", "permittedRanges",
        "enableRadio", "setFrequency", "selectChannel", "muteChannel", "isChannelMuted", "setVolume", "getVolume",
        "radioTalking", "state", "phoneCall", "phoneSpeaker", "phoneMute", "isTalking" },
})

--- A frequency as the voice script gets it: a string, "0" for none. Global for the tests.
function Voice_frequency(value)
    if value == nil or value == false then return "0" end
    local text = tostring(value)
    if text == "" or not tonumber(text) then return "0" end
    return text
end

-- Helpers shared by the providers in integrations/areas/voice/.
VoiceKit = {}

function VoiceKit.emit(name, ...)
    TriggerEvent("te_bridge:voice:" .. name, ...)
end

--- A frequency as a number for the voice scripts that take one, nil for none. Rounded: reading "7791.2" from text can
--- end up a hair off, the player then reads 7791.199999999255 on his radio.
function VoiceKit.number(value)
    value = tonumber(value)
    if not value or math.type(value) == "integer" then return value end
    return math.floor(value * 1000 + 0.5) / 1000
end

--- True when the provider `id` serves the area right now. Event handlers of a provider check it, because the
--- state bag keys and events they listen to are not unique to one voice script.
function VoiceKit.active(id)
    local provider = Integrations.get("voice")
    return provider ~= nil and provider.id == id
end

--- The resource the chosen provider runs as (mumble-voip has two common folder names).
function VoiceKit.resource()
    local choice = Integrations.choice("voice")
    return choice and choice.resource or nil
end

--- The server id in a state bag name ("player:12" → 12).
function VoiceKit.bagPlayer(bagName)
    return tonumber(tostring(bagName):match("^player:(%d+)$"))
end

--- Secured frequency ranges and permits, kept by te_bridge for voice scripts that have none of their own.
--- allowed(src, frequency) is false only inside a secured range without a matching permit.
function VoiceKit.ranges()
    local secured, permits = {}, {}
    local self = {}

    local function same(range, from, to) return range.from == from and range.to == to end
    local function inside(range, value)
        local a, b, v = VoiceKit.number(range.from), VoiceKit.number(range.to), VoiceKit.number(value)
        return a and b and v and v >= a and v <= b
    end

    function self.secure(on, from, to)
        for i = #secured, 1, -1 do
            if same(secured[i], from, to) then table.remove(secured, i) end
        end
        if on then secured[#secured + 1] = { from = from, to = to } end
    end

    function self.permit(src, on, from, to)
        local list = permits[src] or {}
        for i = #list, 1, -1 do
            if same(list[i], from, to) then table.remove(list, i) end
        end
        if on then list[#list + 1] = { from = from, to = to } end
        permits[src] = #list > 0 and list or nil
    end

    function self.permitted(src)
        local list = {}
        for _, range in ipairs(permits[src] or {}) do list[#list + 1] = { from = range.from, to = range.to } end
        return list
    end

    function self.allowed(src, frequency)
        local locked = false
        for _, range in ipairs(secured) do
            if inside(range, frequency) then locked = true break end
        end
        if not locked then return true end
        for _, range in ipairs(permits[src] or {}) do
            if inside(range, frequency) then return true end
        end
        return false
    end

    function self.drop(src) permits[src] = nil end

    return self
end

--- Call groups for voice scripts with one call channel per player (pma-voice, SaltyChat, mumble-voip). The facade
--- links pairs; a conference is several pairs that share one channel. apply(src, id | false, old) puts a player into
--- channel `id` or out of every call (old = the channel before, or nil); newId() makes a fresh channel id.
function VoiceKit.calls(newId, apply)
    local links, of, members = {}, {}, {}
    local gone = nil   -- a player who left the server gets no call into the voice script any more
    local self = {}

    local function assign(src, id)
        if of[src] == id then return end
        local old = of[src]
        if old and members[old] then
            members[old][src] = nil
            if next(members[old]) == nil then members[old] = nil end
        end
        of[src] = id or nil
        if id then
            members[id] = members[id] or {}
            members[id][src] = true
        end
        if src ~= gone then apply(src, id or false, old) end
    end

    function self.link(a, b, on)
        links[a], links[b] = links[a] or {}, links[b] or {}
        if on then
            links[a][b], links[b][a] = true, true
            local id = of[a] or of[b] or newId()
            local other = of[b]
            if other and other ~= id then
                local moved = {}
                for src in pairs(members[other] or {}) do moved[#moved + 1] = src end
                for _, src in ipairs(moved) do assign(src, id) end
            end
            assign(a, id)
            assign(b, id)
            return
        end
        links[a][b], links[b][a] = nil, nil
        for _, src in ipairs({ a, b }) do
            if next(links[src]) == nil then
                links[src] = nil
                assign(src, false)
            end
        end
    end

    function self.drop(src)
        gone = src
        local others = {}
        for other in pairs(links[src] or {}) do others[#others + 1] = other end
        for _, other in ipairs(others) do self.link(src, other, false) end
        links[src] = nil
        gone = nil
    end

    function self.channel(src) return of[src] end

    return self
end

--- Radio slots for voice scripts that connect one channel at a time (pma-voice, mumble-voip). te_bridge keeps
--- the frequency of every slot; only the active slot (or a team frequency set by the server) is connected.
--- apply(frequency) connects the voice script to that frequency, "0" = none.
function VoiceKit.singleRadio(apply)
    local self = { slots = {}, active = 1, enabled = true, team = nil }
    local connected = nil

    function self.current()
        if not self.enabled then return "0" end
        return self.team or self.slots[self.active] or "0"
    end

    function self.sync()
        local wanted = self.current()
        if wanted == connected then return end
        connected = wanted
        apply(wanted)
    end

    function self.setFrequency(channel, frequency)
        self.slots[channel] = frequency ~= "0" and frequency or nil
        self.sync()
        VoiceKit.emit("radioFrequency", channel, frequency)
    end

    function self.select(channel)
        if channel == self.active then return end
        self.active = channel
        self.sync()
        VoiceKit.emit("radioChannel", channel)
    end

    function self.enable(on)
        self.enabled = on
        self.sync()
        VoiceKit.emit("radioEnabled", on)
    end

    function self.setTeam(frequency)
        self.team = frequency or nil
        self.sync()
    end

    --- The voice script left the channel on its own (rejected, kicked): the active slot is empty now.
    function self.lost()
        connected = "0"
        if self.team then self.team = nil return end
        if self.slots[self.active] then
            self.slots[self.active] = nil
            VoiceKit.emit("radioFrequency", self.active, "0")
        end
    end

    function self.frequency() return self.slots[self.active] or "0" end

    return self
end

local ALL_EVENTS = { "ready", "plugin", "range", "talking", "micMuted", "megaphone", "radioEnabled", "radioChannel",
    "radioFrequency", "radioTalking", "radioReceiving", "radioVolume", "radioMuted" }

--- What the running voice script can do. Derived from the functions of the provider; a provider corrects the
--- flags with a table `features` where a function exists but works only in part.
---   provider       id of the provider, nil without a voice script (every other flag false)
---   mute           setVoiceMuted / isVoiceMuted
---   listen         "target" = hears from the watched player, false = cannot
---   teamRadio      setRadioFrequency / setActiveRadioChannel
---   radioDevice    setRadioEnabled / setRadioChannelFrequency / selectRadioChannel
---   secureRanges   "voice" = the voice script enforces them, "bridge" = te_bridge removes intruders afterwards,
---                  false = only kept for getRadioPermittedRanges, not enforced
---   channels       radio channels connected at the same time, nil = no limit
---   channelMute    mute per radio channel
---   volume         "channel" = per radio channel, "global" = one volume for the whole radio, false = none
---   radioTalk      setRadioTalking (talking by script, not only by key)
---   talking        isPlayerTalking
---   state          getVoiceState
---   phone, phoneSpeaker, phoneMute, phoneOldEffect   setPhoneCall, setPhoneSpeaker, setPhoneMuted, oldEffect
---   events         { [name] = true } for every te_bridge:voice:<name> event the provider fires (client)
function VoiceKit.features()
    local provider = Integrations.get("voice")
    local function has(...)
        if not provider then return false end
        for _, fn in ipairs({ ... }) do
            if type(provider[fn]) ~= "function" then return false end
        end
        return true
    end
    local features = {
        provider = provider and provider.id or nil,
        mute = has("setMuted", "isMuted"),
        listen = has("setListenTarget", "getListenTarget") and "target" or false,
        teamRadio = has("setRadio", "setActiveRadio"),
        radioDevice = has("enableRadio", "setFrequency", "selectChannel"),
        secureRanges = has("secureRange", "permitRange") and "voice" or false,
        channels = nil,
        channelMute = has("muteChannel"),
        volume = has("setVolume") and "channel" or false,
        radioTalk = has("radioTalking"),
        talking = has("isTalking"),
        state = has("state"),
        phone = has("phoneCall"),
        phoneSpeaker = has("phoneSpeaker"),
        phoneMute = has("phoneMute"),
        phoneOldEffect = false,
        -- a client plugin (TeamSpeak) whose connection the player has to fix; the providers that have one say so
        pluginState = false,
        events = {},
    }
    -- a provider without an event list (yaca-voice, one in custom/) is taken to fire all of them
    if provider and not (provider.features and provider.features.events) then
        for _, name in ipairs(ALL_EVENTS) do features.events[name] = true end
    end
    for key, value in pairs(provider and provider.features or {}) do
        if key == "events" then
            for _, name in ipairs(value) do features.events[name] = true end
        else
            features[key] = value
        end
    end
    return features
end

exports("getVoiceFeatures", VoiceKit.features)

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
