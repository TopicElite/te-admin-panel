-- Helpers for scripts that build on te_bridge, loaded into the calling resource:
--   shared_script '@te_bridge/imports/lib.lua'
-- Global table TE:
--   TE.callback.register(name, fn(src, ...) → ...)      server; client: fn(...) → ...
--   TE.callback.registerCb(name, fn(src, cb, ...))       server, callback style (old ESX callbacks)
--   TE.callback.await(name, ...)                         client → server; server: await(name, src, ...)
--   TE.callback.trigger(name, cb, ...)                   client, callback style
--   TE.locale(key, ...)                                  text from locales/<lang>.json (lang: TE.setLocale)
--   TE.setLocale(code) → short code                      'de-DE', 'en_US', ' DE ' → 'de', 'en'; nothing usable → 'en'
--   TE.languageCode(code), TE.getLocale()                the same shortening alone; the language set last
--   TE.command(name, def, handler)                       command under its English name + the language name
--   TE.commandName(name), TE.keybind(name, def)          typed name in the language; key-only commands (client)
--   TE.setCommands(tbl)                                  the operator's command names (default: Config.Commands)
--   TE.bridgeVersion(), TE.bridgeAtLeast('1.1.0')        version of the running te_bridge (since 1.1.0)
--   TE.parseVersion(text), TE.compareVersions(a, b)      MAJOR.MINOR.PATCH, compare → -1/0/1 by SemVer (since 1.1.0)
-- Server: TE.getPlayer(src), TE.getPlayerByIdentifier(id), TE.getPlayers(), TE.notify(src, text, kind)
-- Client: TE.cache (ped, playerId, serverId, vehicle, seat, coords), TE.onCache(key, fn(new, old)),
--         TE.requestModel(model), TE.requestAnimDict(dict), TE.notify(text, kind), TE.getJob(),
--         TE.getCharacterId(), TE.isLoaded()  (the last three read a cache fed by te_bridge's events),
--         TE.waitForBridge(timeoutMs) → true once te_bridge runs on this client (start paths only, before its exports)
-- Callbacks are events of the calling resource (`__te_cb:<resource>:<name>`); answers only count from
-- the player that was asked.

TE = TE or {}

local RESOURCE = GetCurrentResourceName()
local IS_SERVER = IsDuplicityVersion()
local bridge = exports.te_bridge
local TIMEOUT_MS = 15000

-- ---- callbacks ----

TE.callback = {}
local pending, sequence = {}, 0

local function requestEvent(name) return ("__te_cb:%s:%s"):format(RESOURCE, name) end
local REPLY_EVENT = ("__te_cbr:%s"):format(RESOURCE)

local function reply(target, id, ...)
    if IS_SERVER then TriggerClientEvent(REPLY_EVENT, target, id, ...) else TriggerServerEvent(REPLY_EVENT, id, ...) end
end

RegisterNetEvent(REPLY_EVENT, function(id, ...)
    local entry = pending[id]
    if not entry then return end
    if IS_SERVER and entry.target ~= source then return end
    pending[id] = nil
    entry.promise:resolve(table.pack(...))
end)

function TE.callback.register(name, fn)
    RegisterNetEvent(requestEvent(name), function(id, ...)
        local src = source
        local result
        if IS_SERVER then
            result = table.pack(pcall(fn, src, ...))
        else
            result = table.pack(pcall(fn, ...))
        end
        if not result[1] then
            print(("^1[%s] callback %s failed: %s^0"):format(RESOURCE, name, tostring(result[2])))
            reply(src, id)
            return
        end
        reply(src, id, table.unpack(result, 2, result.n))
    end)
end

function TE.callback.registerCb(name, fn)
    TE.callback.register(name, function(src, ...)
        local p = promise.new()
        fn(src, function(...) p:resolve(table.pack(...)) end, ...)
        local result = Citizen.Await(p)
        return table.unpack(result, 1, result.n)
    end)
end

local function await(name, target, ...)
    sequence = sequence + 1
    local id = sequence
    local p = promise.new()
    pending[id] = { promise = p, target = target }
    if IS_SERVER then TriggerClientEvent(requestEvent(name), target, id, ...) else TriggerServerEvent(requestEvent(name), id, ...) end
    SetTimeout(TIMEOUT_MS, function()
        if pending[id] then
            pending[id] = nil
            p:resolve(table.pack())
        end
    end)
    local result = Citizen.Await(p)
    return table.unpack(result, 1, result.n)
end

if IS_SERVER then
    function TE.callback.await(name, src, ...) return await(name, tonumber(src), ...) end
else
    function TE.callback.await(name, ...) return await(name, nil, ...) end
    function TE.callback.trigger(name, cb, ...)
        local args = table.pack(...)
        CreateThread(function() cb(await(name, nil, table.unpack(args, 1, args.n))) end)
    end
end

-- ---- texts ----

local texts, fallbackTexts = nil, nil
local language = "en"
local languageSet = false

--- The two-letter code of a language code: 'de-DE', 'en_US', ' DE ' → 'de', 'en'; anything else 'en'.
function TE.languageCode(code)
    if type(code) ~= "string" then return "en" end
    return code:lower():match("^%s*(%a%a)%f[%A]") or "en"
end

local function loadTexts(lang)
    local raw = LoadResourceFile(RESOURCE, ("locales/%s.json"):format(lang))
    return raw and json.decode(raw) or nil
end

--- Loads locales/<code>.json of the calling resource; returns the short code, so a resource can store it
--- (Config.Locale = TE.setLocale(Config.Locale)) and hand the same code to its UI.
function TE.setLocale(lang)
    language = TE.languageCode(lang)
    languageSet = true
    texts = loadTexts(language)
    fallbackTexts = language ~= "en" and loadTexts("en") or texts
    return language
end

function TE.locale(key, ...)
    if not fallbackTexts then TE.setLocale(language) end
    local text = (texts and texts[key]) or (fallbackTexts and fallbackTexts[key]) or key
    if select("#", ...) > 0 then
        local ok, formatted = pcall(string.format, text, ...)
        if ok then return formatted end
    end
    return text
end

--- The language set with TE.setLocale ("en" until then).
function TE.getLocale() return language end

-- ---- commands ----
-- Every command of a te_ resource goes through TE.command: it answers to its English name (always, for
-- documentation, support and key bindings) and to the name of the configured language. The language name is
-- the text of `command.<name>` in locales/<lang>.json, or def.localized for resources with their own texts.
-- A restricted command checks the ACE `command.<English name>` for every spelling, so one ACE line covers all.
-- The operator renames commands in the resource's config, table Commands (configs with lower-case keys:
-- commands), keyed by the English name:
--   Commands = { furnish = 'moebel' }                       this name instead of the language name
--   Commands = { furnish = { de = 'moebel', en = 'decorate' } }   per language (a missing language keeps its name)
--   Commands = { furnish = false }                          the command is off ('' as well)
--   Commands = { _english = false }                         the English name only where nothing else is left
-- A value equal to the English name changes nothing. ACE and key bindings stay on the English name.

local commandNames = {}       -- English name → name in the language (false when there is none)
local commandConfig = nil     -- set by TE.setCommands; nil = Config.Commands / Config.commands
local serverSuggestions = {}  -- server: suggestions sent to every joining player
local joiningHandler = false

--- A usable command word: trimmed, without a leading slash and without spaces; nil otherwise.
local function cleanName(name)
    if type(name) ~= "string" then return nil end
    name = name:gsub("^%s+", ""):gsub("%s+$", ""):gsub("^/", "")
    if name == "" or name:find("%s") then return nil end
    return name
end

--- Sets the table of command names of the operator (see above). Without a call the table Commands of the global
--- Config counts (Config.commands for configs with lower-case keys). Call it before the first TE.command.
function TE.setCommands(tbl)
    commandConfig = type(tbl) == "table" and tbl or {}
end

local function operatorTable()
    if commandConfig then return commandConfig end
    local config = rawget(_G, "Config")
    if type(config) ~= "table" then return {} end
    local tbl = config.Commands
    if type(tbl) ~= "table" then tbl = config.commands end
    return type(tbl) == "table" and tbl or {}
end

local function commandLanguage(def)
    if type(def.lang) == "string" then return TE.languageCode(def.lang) end
    if languageSet then return language end
    local config = rawget(_G, "Config")
    if type(config) == "table" then
        local lang = config.Locale or config.locale
        if type(lang) == "string" then return TE.languageCode(lang) end
    end
    return language
end

--- The operator's name for a command: a name, false (off) or nil (none set). def.legacy is the value of an older
--- config key that named the command; it counts when the table has no entry.
local function operatorName(name, def)
    local value = operatorTable()[name]
    if value == nil then value = def.legacy end
    if type(value) == "table" then value = value[commandLanguage(def)] end
    if value == false or value == "" then return false end
    value = cleanName(value)
    if not value or value:lower() == name:lower() then return nil end
    return value
end

local function languageName(name, def)
    local localized = def.localized
    local key = def.key or ("command." .. name)
    if localized == nil then
        if not fallbackTexts then TE.setLocale(language) end
        localized = texts and texts[key]
    end
    if localized == key then return nil end
    localized = cleanName(localized)
    if not localized or localized:lower() == name:lower() then return nil end
    return localized
end

local function suggest(names, help, params)
    if not help then return end
    for _, n in ipairs(names) do
        local suggestion = { name = "/" .. n, help = help, params = params or {} }
        if IS_SERVER then
            serverSuggestions[#serverSuggestions + 1] = suggestion
            TriggerClientEvent("chat:addSuggestion", -1, suggestion.name, help, suggestion.params)
        else
            TriggerEvent("chat:addSuggestion", suggestion.name, help, suggestion.params)
        end
    end
    if IS_SERVER and not joiningHandler then
        joiningHandler = true
        AddEventHandler("playerJoining", function()
            local src = source
            for _, s in ipairs(serverSuggestions) do TriggerClientEvent("chat:addSuggestion", src, s.name, s.help, s.params) end
        end)
    end
end

--- Registers a command under its English name and the name of the language (or the operator's name).
--- def (optional): key (locale key of the language name, default "command.<name>"), localized (the language name
--- itself, for resources with their own texts), lang (language for per-language operator names, default the one of
--- TE.setLocale, else Config.Locale / Config.locale), legacy (value of an older config key naming the command),
--- restricted (server: console and ACE command.<name> only),
--- help + params ({ { name, help } }: chat suggestion for every spelling; not for restricted server commands),
--- aliases (further names), keymap ({ description, key, mapper = "keyboard" }: client, bound to the English name,
--- so a player's binding survives a change of language).
--- handler(source, args, raw, rest): like RegisterCommand; rest = the text after the command word.
--- Returns the registered names, the English one first (without it when the operator switched English off;
--- empty when the command is off).
function TE.command(name, def, handler)
    if type(def) == "function" then def, handler = nil, def end
    def = def or {}
    name = cleanName(name)
    if not name or type(handler) ~= "function" then
        print(("^1[%s] TE.command: invalid command %s^0"):format(RESOURCE, tostring(name)))
        return {}
    end
    local restricted = IS_SERVER and def.restricted == true
    local function run(src, args, raw)
        if restricted and src ~= 0 and not IsPlayerAceAllowed(tostring(src), "command." .. name) then return end
        local rest = tostring(raw or ""):match("^%s*/?%S*%s*(.-)%s*$") or ""
        return handler(src, args, raw, rest)
    end

    local own = operatorName(name, def)
    if own == false then
        commandNames[name] = false
        return {}
    end
    local localized = own or languageName(name, def)
    local english = operatorTable()._english ~= false or not localized or (def.keymap and not IS_SERVER)

    local names, seen = {}, {}
    local function add(n)
        n = cleanName(n)
        if not n or seen[n:lower()] then return end
        seen[n:lower()] = true
        names[#names + 1] = n
        RegisterCommand(n, run, false)
    end
    if english then add(name) end
    add(localized)
    for _, alias in ipairs(def.aliases or {}) do add(alias) end
    commandNames[name] = localized or false

    if def.keymap and not IS_SERVER then
        RegisterKeyMapping(name, def.keymap.description or name, def.keymap.mapper or "keyboard", def.keymap.key or "")
    end
    if not restricted then suggest(names, def.help, def.params) end
    return names
end

--- The name a player types in the configured language (the English name when the language has none). Works for
--- commands registered on the other side as well (same config and locales there).
function TE.commandName(name)
    local typed = commandNames[name]
    if typed == nil then
        local own = operatorName(name, {})
        typed = own == nil and languageName(name, {}) or own
    end
    return typed or name
end

--- A command only for a key binding (never typed, so never translated: a new name would drop the player's binding).
--- def: description, key, mapper ("keyboard"), press (fn), release (fn: registers "+name" and "-name").
function TE.keybind(name, def)
    name = cleanName(name)
    if not name or IS_SERVER then return end
    if def.release then
        name = name:gsub("^[+-]", "")
        RegisterCommand("+" .. name, def.press or function() end, false)
        RegisterCommand("-" .. name, def.release, false)
        name = "+" .. name
    else
        RegisterCommand(name, def.press, false)
    end
    RegisterKeyMapping(name, def.description or name, def.mapper or "keyboard", def.key or "")
end

-- ---- versions ----

--- "1.2.3", "v1.2.3", "1.2.3-rc.1", "1.2.3+build" → { 1, 2, 3, pre = "rc.1" }; nil when it is no MAJOR.MINOR.PATCH.
function TE.parseVersion(text)
    if type(text) ~= "string" then return nil end
    local major, minor, patch, rest = text:match("^%s*v?(%d+)%.(%d+)%.(%d+)(.-)%s*$")
    if not major then return nil end
    local pre, build = rest:match("^%-([%w%.%-]+)(.*)$")
    if not pre then build = rest end
    if build ~= "" and not build:match("^%+[%w%.%-]+$") then return nil end
    if pre and (pre:find("..", 1, true) or pre:sub(1, 1) == "." or pre:sub(-1) == ".") then return nil end
    return { tonumber(major), tonumber(minor), tonumber(patch), pre = pre }
end

-- One identifier of a pre-release: numbers below text, numbers by value, text by ASCII (SemVer 2.0 §11).
local function compareIdentifier(a, b)
    local na, nb = a:match("^%d+$") and tonumber(a), b:match("^%d+$") and tonumber(b)
    if na and nb then return na == nb and 0 or (na < nb and -1 or 1) end
    if na then return -1 end
    if nb then return 1 end
    return a == b and 0 or (a < b and -1 or 1)
end

-- No pre-release ranks above one; otherwise identifier by identifier, the shorter list below the longer.
local function comparePre(a, b)
    if a == b then return 0 end
    if not a then return 1 end
    if not b then return -1 end
    local ia, ib = {}, {}
    for part in a:gmatch("[^%.]+") do ia[#ia + 1] = part end
    for part in b:gmatch("[^%.]+") do ib[#ib + 1] = part end
    for i = 1, math.min(#ia, #ib) do
        local c = compareIdentifier(ia[i], ib[i])
        if c ~= 0 then return c end
    end
    return #ia == #ib and 0 or (#ia < #ib and -1 or 1)
end

--- -1, 0 or 1 after Semantic Versioning 2.0, as the panel orders versions: a pre-release is older than the release of
--- its number (1.2.0-SNAPSHOT < 1.2.0-rc.1 < 1.2.0 < 1.2.1-SNAPSHOT), build metadata (+…) does not count; nil when one
--- is unreadable.
function TE.compareVersions(a, b)
    local va, vb = TE.parseVersion(a), TE.parseVersion(b)
    if not va or not vb then return nil end
    for i = 1, 3 do
        if va[i] ~= vb[i] then return va[i] < vb[i] and -1 or 1 end
    end
    return comparePre(va.pre, vb.pre)
end

--- A development state, no release: the working tree between two releases says the next version with -SNAPSHOT
--- (1.2.0-SNAPSHOT), a release says what was tagged; an unreadable version is one as well. 0.x releases are releases
--- (docs/bridge-api.md#versions).
function TE.isDevelopmentVersion(text)
    local v = TE.parseVersion(text)
    if not v then return true end
    for part in (v.pre or ""):gmatch("[^%.]+") do
        if part:upper() == "SNAPSHOT" then return true end
    end
    return false
end

--- Does te_bridge `version` meet a manifest entry te_bridge_min `min`? true/false, nil when one is unreadable. A
--- pre-release of te_bridge (1.2.0-SNAPSHOT, 1.2.0-rc.1) counts as its release number here: it already carries the
--- exports of that version, and the resources of the same state name it as their minimum.
function TE.bridgeMeets(version, min)
    local vb, vm = TE.parseVersion(version), TE.parseVersion(min)
    if not vb or not vm then return nil end
    local cmp = TE.compareVersions(("%d.%d.%d"):format(vb[1], vb[2], vb[3]), min)
    return cmp >= 0
end

--- The version of the running te_bridge ("1.1.0"), nil while it does not run.
function TE.bridgeVersion()
    local ok, version = pcall(function() return bridge:version() end)
    if ok and type(version) == "string" then return version end
    version = GetResourceMetadata("te_bridge", "version", 0)
    return type(version) == "string" and version ~= "" and version or nil
end

--- True when the running te_bridge is at least `min` ("1.1.0", TE.bridgeMeets: 1.1.0-SNAPSHOT is); a te_bridge without
--- a readable version (own build) always is, an unreadable `min` never.
function TE.bridgeAtLeast(min)
    local version = TE.bridgeVersion()
    if not version then return false end
    if not TE.parseVersion(version) then return TE.parseVersion(min) ~= nil end
    return TE.bridgeMeets(version, min) == true
end

-- The manifest entry te_bridge_min of this resource against the running te_bridge. te_bridge checks every start itself
-- (one error line); this line is for a te_bridge that cannot: it runs an older state than the folder this file came
-- from (folder replaced, te_bridge not restarted), so it has no export version().
if IS_SERVER and RESOURCE ~= "te_bridge" then
    pcall(function()
        local min = GetResourceMetadata(RESOURCE, "te_bridge_min", 0)
        if type(min) ~= "string" or min == "" then return end
        if pcall(function() return bridge:version() end) then return end
        local running = GetResourceMetadata("te_bridge", "version", 0)
        if TE.bridgeMeets(running, min) ~= false then return end   -- nil: not running or unreadable, no verdict
        print(("^1[%s] needs te_bridge >= %s, this is %s — update te_bridge^0"):format(RESOURCE, min, tostring(running)))
    end)
end

-- ---- server ----

if IS_SERVER then
    local function wrapJob(job)
        job = job or { name = "unemployed", label = "", grade = 0 }
        return { name = job.name, label = job.label, grade = tonumber(job.grade) or 0,
            grade_label = job.gradeLabel, grade_name = job.gradeName or job.gradeLabel, boss = job.boss == true }
    end

    --- The character of a player as an object with the usual fields and methods, nil when none is loaded.
    function TE.getPlayer(src)
        src = tonumber(src)
        if not src then return nil end
        local c = bridge:getCharacter(src)
        if not c then return nil end
        local p = { source = src, identifier = c.id, name = c.name }
        p.job = wrapJob(bridge:getJob(src))
        function p.getJob() p.job = wrapJob(bridge:getJob(src)) return p.job end
        function p.getName() return c.name end
        function p.getAccount(account)
            local money = bridge:getMoney(src) or {}
            local key = account == "money" and "cash" or account == "black_money" and "black" or account
            return { name = account, money = tonumber(money[key]) or 0 }
        end
        function p.getMoney() return p.getAccount("cash").money end
        function p.addAccountMoney(account, amount) return bridge:addMoney(src, account, amount) end
        function p.removeAccountMoney(account, amount) return bridge:removeMoney(src, account, amount) end
        function p.addMoney(amount) return bridge:addMoney(src, "cash", amount) end
        function p.removeMoney(amount) return bridge:removeMoney(src, "cash", amount) end
        function p.getInventoryItem(item) return { name = item, count = tonumber(bridge:getItemCount(src, item)) or 0 } end
        function p.addInventoryItem(item, count, metadata) return bridge:addItem(src, item, count, metadata) end
        function p.removeInventoryItem(item, count, metadata) return bridge:removeItem(src, item, count, metadata) end
        function p.canCarryItem(item, count) return bridge:canCarryItem(src, item, count) end
        function p.setJob(name, grade) return bridge:setJob(src, name, grade) end
        return p
    end

    function TE.getPlayerByIdentifier(id)
        local src = bridge:getSourceByCharacterId(id)
        return src and TE.getPlayer(src) or nil
    end

    --- Sources of all players with a loaded character.
    function TE.getPlayers() return bridge:getCharacterSources() or {} end

    function TE.notify(src, text, kind, title)
        bridge:notify(src, { text = text, kind = kind, title = title })
    end
    return
end

-- ---- client ----

-- ped, vehicle and seat come from ONE loop in te_bridge (client/cache.lua, event te_bridge:cache) instead of a
-- loop in every resource; coords are read when asked. While te_bridge is not running, a slow loop here reads
-- them itself.
local COORDS = "coords"
TE.cache = setmetatable({ playerId = PlayerId(), serverId = GetPlayerServerId(PlayerId()) }, {
    __index = function(_, key)
        if key == COORDS then return GetEntityCoords(PlayerPedId()) end
        return nil
    end,
})
local watchers = {}
local CACHE_KEYS = { ped = true, vehicle = true, seat = true }

function TE.onCache(key, fn)
    watchers[key] = watchers[key] or {}
    table.insert(watchers[key], fn)
end

local function set(key, value)
    local old = rawget(TE.cache, key)
    if old == value then return end
    for _, fn in ipairs(watchers[key] or {}) do pcall(fn, value, old) end
    TE.cache[key] = value
end

local function refresh()
    local ped = PlayerPedId()
    set("ped", ped)
    local vehicle = GetVehiclePedIsIn(ped, false)
    if vehicle == 0 then vehicle = false end
    set("vehicle", vehicle)
    local seat = false
    if vehicle then
        for i = -1, GetVehicleMaxNumberOfPassengers(vehicle) - 1 do
            if GetPedInVehicleSeat(vehicle, i) == ped then seat = i break end
        end
    end
    set("seat", seat)
end

AddEventHandler("te_bridge:cache", function(key, value)
    if CACHE_KEYS[key] then set(key, value) end
end)

refresh()
TriggerEvent("te_bridge:cacheRequest")
CreateThread(function()
    while true do
        if GetResourceState("te_bridge") == "started" then
            Wait(1000)
        else
            refresh()
            Wait(100)
        end
    end
end)

--- Waits until te_bridge runs on this client, at most timeoutMs (default 15 s); true when it does. For start paths
--- that call exports of te_bridge: after `restart te_bridge` a client may start this resource first.
function TE.waitForBridge(timeoutMs)
    local deadline = GetGameTimer() + (timeoutMs or 15000)
    while GetResourceState("te_bridge") ~= "started" do
        if GetGameTimer() > deadline then return false end
        Wait(100)
    end
    return true
end

function TE.requestModel(model, timeout)
    model = type(model) == "string" and joaat(model) or model
    if not IsModelInCdimage(model) then return nil end
    RequestModel(model)
    local deadline = GetGameTimer() + (timeout or 10000)
    while not HasModelLoaded(model) do
        if GetGameTimer() > deadline then return nil end
        Wait(0)
    end
    return model
end

function TE.requestAnimDict(dict, timeout)
    RequestAnimDict(dict)
    local deadline = GetGameTimer() + (timeout or 10000)
    while not HasAnimDictLoaded(dict) do
        if GetGameTimer() > deadline then return nil end
        Wait(0)
    end
    return dict
end

function TE.notify(text, kind, title)
    bridge:notify({ text = text, kind = kind, title = title })
end

-- ---- own character ----
-- Job, character id and loaded flag are kept in THIS resource: an export call returns the job table across the
-- resource border (serialized every time; the profiler showed up to 2.4 ms per call from a 750 ms loop). The
-- cache is filled once from the exports and then only by the local events of te_bridge (client/player.lua):
-- te_bridge:playerLoaded(job, characterId), te_bridge:playerUnloaded(), te_bridge:jobChanged(job). Handlers of
-- this file run before the resource's own ones, so those already read the new value.
local player = { fetched = false, loaded = false, job = nil, characterId = nil }

local function fetchPlayer()
    if GetResourceState("te_bridge") ~= "started" then
        player.fetched, player.loaded, player.job, player.characterId = false, false, nil, nil
        return
    end
    local ok, loaded = pcall(function() return bridge:isPlayerLoaded() end)
    if not ok then return end
    player.loaded = loaded == true
    player.job = player.loaded and bridge:getPlayerJob() or nil
    player.characterId = player.loaded and bridge:getPlayerCharacterId() or nil
    player.fetched = true
end

AddEventHandler("te_bridge:playerLoaded", function(job, characterId)
    player.fetched, player.loaded, player.job = true, true, job
    -- older te_bridge sent only the job
    player.characterId = characterId
    if characterId == nil then fetchPlayer() end
end)

AddEventHandler("te_bridge:playerUnloaded", function()
    player.fetched, player.loaded, player.job, player.characterId = true, false, nil, nil
end)

AddEventHandler("te_bridge:jobChanged", function(job)
    player.job = job
end)

-- te_bridge restarted or stopped: its state starts empty and arrives again as te_bridge:playerLoaded.
AddEventHandler("onClientResourceStart", function(name)
    if name == "te_bridge" then player.fetched = false end
end)
AddEventHandler("onClientResourceStop", function(name)
    if name == "te_bridge" then player.fetched, player.loaded, player.job, player.characterId = false, false, nil, nil end
end)

-- Rare check against a missed te_bridge:playerLoaded / playerUnloaded / jobChanged (start order, reconnect).
CreateThread(function()
    while true do
        Wait(60000)
        if player.fetched then fetchPlayer() end
    end
end)

local function ensurePlayer()
    if not player.fetched then fetchPlayer() end
end

--- The job of the own character ({ name, label, grade, gradeLabel, gradeName, boss, onDuty }) or nil. A copy:
--- changing it does not change the cache.
function TE.getJob()
    ensurePlayer()
    local job = player.job
    if type(job) ~= "table" then return job end
    local copy = {}
    for k, v in pairs(job) do copy[k] = v end
    return copy
end

function TE.getCharacterId()
    ensurePlayer()
    return player.characterId
end

function TE.isLoaded()
    ensurePlayer()
    return player.loaded == true
end
