-- Built-in log provider "discord" (area log): entries go to Discord webhooks. The webhooks are secrets and
-- live in server convars (set with `set`, never `setr`):
--   te_bridge_log_webhook_<category>  one category: the team categories (menu, command, devtools, jobs, world),
--                                     options.category of a resource (te_housing), else the resource name
--                                     (te_carsteal → te_bridge_log_webhook_te_carsteal)
--   te_bridge_log_webhook             entries without a webhook of their own: team actions (options.team) always,
--                                     every other entry only from discordLog.minLevel (config) on (default warn,
--                                     so the start messages of the te_ resources stay out of the channel)
-- A category webhook gets every entry of its category; discordLog.level (config) is the lowest level
-- for all of them. Once after the start one console line says which category goes where (DiscordLog.summary).
-- Discord allows about 30 messages a minute per webhook: entries are collected per webhook and sent as up to
-- 10 embeds per message, at most one message every MIN_INTERVAL_MS; a 429 waits for its retry_after. Nobody is
-- pinged (allowed_mentions empty) and keys that look like IP addresses, tokens or hardware ids are left out.
-- The HTTP request itself goes through Http.discordWebhook (server/core/http.lua), which only sends to a
-- Discord webhook address (DiscordLog.validUrl).
--
-- The queue (DiscordLog.newSender) has no natives and is tested in src/test/lua/discordlog_test.lua.

DiscordLog = {}

DiscordLog.LEVELS = { debug = 1, info = 2, warn = 3, error = 4 }
local COLOURS = { debug = 0x95a5a6, info = 0x3498db, warn = 0xf1c40f, error = 0xe74c3c }

DiscordLog.MAX_EMBEDS      = 10     -- per message (Discord)
DiscordLog.MAX_CHARS       = 5800   -- all embeds of one message (Discord: 6000)
DiscordLog.MIN_INTERVAL_MS = 2100   -- per webhook: below 30 messages a minute
DiscordLog.BATCH_MS        = 2000   -- wait this long for more entries before sending a part batch
DiscordLog.MAX_QUEUE       = 200    -- per webhook; above it the oldest are dropped
DiscordLog.MAX_ATTEMPTS    = 3      -- for a 5xx or no answer, then the batch is dropped
DiscordLog.RETRY_MS        = 5000
DiscordLog.TICK_MS         = 250

local MAX_TITLE, MAX_DESCRIPTION, MAX_VALUE, MAX_KEYS = 80, 400, 100, 8

local TEXTS = {
    en = { by = "By", target = "Target", hidden = "[hidden]", command = "Command" },
    de = { by = "Von", target = "Ziel", hidden = "[ausgeblendet]", command = "Befehl" },
}

-- Categories of the team actions of te_staff: their own webhook, else always the general one.
DiscordLog.TEAM_CATEGORIES = { "menu", "command", "devtools", "jobs", "world", "bundle" }
DiscordLog.LEGACY_MIN_LEVEL_CONVAR = "te_bridge_log_webhook_min_level"
DiscordLog.DEFAULT_MIN_LEVEL = "warn"

-- Readable titles of the team actions (data.menuAction, else the event), per language of discordLog.language.
-- An action missing here keeps its name as the title.
DiscordLog.TITLES = {
    en = {
        announcement = "Announcement", armor = "Armour given", ban = "Banned", bring = "Brought to admin",
        bringReturn = "Sent back", changejob = "Job changed", changemoney = "Money changed", cleararea = "Area cleared",
        clearinventory = "Inventory cleared", clearprops = "Props cleared", clearvehicles = "Vehicles cleared",
        clothing = "Clothing menu", deleteitem = "Item removed", deletevehicledb = "Vehicle deleted",
        duty = "Duty", fraksperre = "Faction ban set", fraksperreremove = "Faction ban lifted", freeze = "Frozen",
        gastank = "Vehicle refuelled", gastankall = "All vehicles refuelled", giveitem = "Item given",
        giveitemself = "Item taken", giveped = "Ped set", givevehicle = "Vehicle spawned",
        givevehicledb = "Vehicle given", ["goto"] = "Teleported to player", heal = "Healed", healAll = "Everyone healed",
        invisible = "Invisible", itemgive = "Items given", kick = "Kicked", kickall = "Everyone kicked",
        kill = "Killed", markplayer = "Player marked", noclip = "Noclip", openinventory = "Inventory opened",
        propeditor = "Prop editor", qmAnnounce = "Announcement", qmAnnounceJob = "Job announcement",
        repairvehicle = "Vehicle repaired", revive = "Revived", reviveAll = "Everyone revived",
        selfvehicle = "Own vehicle", sendpm = "Private message", setdimension = "Dimension set",
        setmoney = "Money set", showinventory = "Inventory viewed", spectate = "Spectating",
        stopSpectate = "Spectating ended", storevehicledb = "Vehicle stored", teleport = "Teleported",
        troll = "Troll action", vehicleteleport = "Teleported into vehicle", warn = "Warned",
        showcoords = "Show coordinates", devlaser = "Dev laser", copyvector = "Vector copied",
        copyheading = "Heading copied", worldSave = "World saved", jobPointSave = "Job point saved",
        jobPointDelete = "Job point deleted", jobCreate = "Job created", jobSaveGrades = "Job grades saved",
        jobSaveSettings = "Job settings saved", bundle_grant_panel = "Bundle granted (panel)",
        DevLaserUsed = "Dev laser used",
    },
    de = {
        announcement = "Ankündigung", armor = "Rüstung gegeben", ban = "Gebannt", bring = "Hergeholt",
        bringReturn = "Zurückgeschickt", changejob = "Job geändert", changemoney = "Geld geändert",
        cleararea = "Bereich geräumt", clearinventory = "Inventar geleert", clearprops = "Props entfernt",
        clearvehicles = "Fahrzeuge entfernt", clothing = "Kleidungsmenü", deleteitem = "Item entfernt",
        deletevehicledb = "Fahrzeug gelöscht", duty = "Dienst", fraksperre = "Fraktionssperre gesetzt",
        fraksperreremove = "Fraktionssperre aufgehoben", freeze = "Eingefroren", gastank = "Fahrzeug betankt",
        gastankall = "Alle Fahrzeuge betankt", giveitem = "Item gegeben", giveitemself = "Item genommen",
        giveped = "Ped gesetzt", givevehicle = "Fahrzeug gespawnt", givevehicledb = "Fahrzeug vergeben",
        ["goto"] = "Zum Spieler teleportiert", heal = "Geheilt", healAll = "Alle geheilt", invisible = "Unsichtbar",
        itemgive = "Items gegeben", kick = "Gekickt", kickall = "Alle gekickt", kill = "Getötet",
        markplayer = "Spieler markiert", noclip = "Noclip", openinventory = "Inventar geöffnet",
        propeditor = "Prop-Editor", qmAnnounce = "Ankündigung", qmAnnounceJob = "Job-Ankündigung",
        repairvehicle = "Fahrzeug repariert", revive = "Wiederbelebt", reviveAll = "Alle wiederbelebt",
        selfvehicle = "Eigenes Fahrzeug", sendpm = "Private Nachricht", setdimension = "Dimension gesetzt",
        setmoney = "Geld gesetzt", showinventory = "Inventar angesehen", spectate = "Zuschauen",
        stopSpectate = "Zuschauen beendet", storevehicledb = "Fahrzeug eingeparkt", teleport = "Teleportiert",
        troll = "Troll-Aktion", vehicleteleport = "Ins Fahrzeug teleportiert", warn = "Verwarnt",
        showcoords = "Koordinaten anzeigen", devlaser = "Dev-Laser", copyvector = "Vektor kopiert",
        copyheading = "Blickrichtung kopiert", worldSave = "Welt gespeichert", jobPointSave = "Job-Punkt gespeichert",
        jobPointDelete = "Job-Punkt gelöscht", jobCreate = "Job angelegt", jobSaveGrades = "Job-Ränge gespeichert",
        jobSaveSettings = "Job-Einstellungen gespeichert", bundle_grant_panel = "Bundle erstattet (Panel)",
        DevLaserUsed = "Dev-Laser benutzt",
    },
}

-- Fields that By/Target already show (or the title): left out of the description.
local PARTY_KEYS = {
    menuAction = true, adminName = true, adminCharName = true, adminServerId = true,
    targetServerId = true, targetName = true, target_source = true, target_name = true,
    playerServerId = true, playerName = true, playerCharName = true,
}

--- A Discord webhook address and nothing else: https, a Discord host, /api[/vN]/webhooks/<id>/<token>.
function DiscordLog.validUrl(url)
    if type(url) ~= "string" or #url > 300 then return false end
    local host, rest = url:match("^https://([%w%.]+)/api/webhooks/(.+)$")
    if not host then host, rest = url:match("^https://([%w%.]+)/api/v%d+/webhooks/(.+)$") end
    if not host then return false end
    if host ~= "discord.com" and host ~= "discordapp.com" and host ~= "canary.discord.com" and host ~= "ptb.discord.com" then
        return false
    end
    return rest:match("^%d+/[%w_%-]+$") ~= nil
end

--- Part of a convar name for a category or resource: lower case, [a-z0-9_], nil when empty.
function DiscordLog.categoryKey(value)
    if type(value) ~= "string" then return nil end
    local key = value:lower():gsub("[^%w_]", "_"):sub(1, 40)
    return key ~= "" and key or nil
end

--- The category an entry is filed under: options.category, the team category, else the resource.
function DiscordLog.categoryOf(options)
    options = type(options) == "table" and options or {}
    local team = type(options.team) == "table" and options.team or {}
    return DiscordLog.categoryKey(options.category) or DiscordLog.categoryKey(team.category)
        or DiscordLog.categoryKey(options.resource)
end

--- url, convar name of the webhook for a category; nil when none is set. getConvar(name, default).
function DiscordLog.webhookFor(category, getConvar)
    local names = {}
    -- the convar of the former minimum-level setting may still be set; it is never a category webhook
    if category and category ~= "min_level" then names[#names + 1] = "te_bridge_log_webhook_" .. category end
    names[#names + 1] = "te_bridge_log_webhook"
    for _, name in ipairs(names) do
        local url = getConvar(name, "")
        if url ~= "" then return url, name end
    end
    return nil
end

--- Whether an entry is a team action (options.team, as te_staff sets it).
function DiscordLog.isTeam(options)
    return type(options) == "table" and type(options.team) == "table"
end

--- Lowest level of the general webhook for entries that are no team action: setting discordLog.minLevel.
--- Returns the level and, for an unknown value, that value (DEFAULT_MIN_LEVEL is used then).
function DiscordLog.minLevel(setting)
    local value = tostring(setting or ""):lower():gsub("^%s+", ""):gsub("%s+$", "")
    if value == "" then return DiscordLog.DEFAULT_MIN_LEVEL end
    if DiscordLog.LEVELS[value] then return value end
    return DiscordLog.DEFAULT_MIN_LEVEL, value
end

--- url, convar name of the webhook an entry goes to; nil when it goes nowhere. A category webhook takes every
--- entry of its category; the general one team actions always, everything else from minLevel (the setting) on.
function DiscordLog.route(level, options, getConvar, minLevel)
    local url, name = DiscordLog.webhookFor(DiscordLog.categoryOf(options), getConvar)
    if not url then return nil end
    if name ~= "te_bridge_log_webhook" or DiscordLog.isTeam(options) then return url, name end
    local min = DiscordLog.minLevel(minLevel)
    if (DiscordLog.LEVELS[level] or DiscordLog.LEVELS.info) < DiscordLog.LEVELS[min] then return nil end
    return url, name
end

--- The console line after the start: which category goes where, from which level. resources = names of the
--- resources (their own webhooks), active = false when discordLog.alongside is off and discord is not the log
--- script, minLevel = setting discordLog.minLevel. nil when no webhook is set at all.
function DiscordLog.summary(getConvar, resources, active, level, minLevel)
    local general = getConvar("te_bridge_log_webhook", "") ~= ""
    local own, rest = {}, {}
    for _, category in ipairs(DiscordLog.TEAM_CATEGORIES) do
        local name = "te_bridge_log_webhook_" .. category
        if getConvar(name, "") ~= "" then own[#own + 1] = category .. " → " .. name else rest[#rest + 1] = category end
    end
    local resourceHooks, seen = {}, {}
    for _, category in ipairs(DiscordLog.TEAM_CATEGORIES) do seen[category] = true end
    local sorted = {}
    for _, resource in ipairs(resources or {}) do sorted[#sorted + 1] = resource end
    table.sort(sorted)
    for _, resource in ipairs(sorted) do
        local key = DiscordLog.categoryKey(resource)
        if key and key ~= "min_level" and not seen[key] then
            seen[key] = true
            local name = "te_bridge_log_webhook_" .. key
            if getConvar(name, "") ~= "" then resourceHooks[#resourceHooks + 1] = key .. " → " .. name end
        end
    end
    if not general and #own == 0 and #resourceHooks == 0 then return nil end
    if active == false then
        return "discord log: webhooks set but off (discordLog.alongside = false and log is not discord)"
    end
    local min, unknown = DiscordLog.minLevel(minLevel)
    local parts = {}
    local team = {}
    for _, text in ipairs(own) do team[#team + 1] = text end
    if #rest > 0 then
        team[#team + 1] = table.concat(rest, ", ") .. " → " .. (general and "te_bridge_log_webhook" or "nowhere")
    end
    parts[#parts + 1] = "team actions: " .. table.concat(team, "; ")
    parts[#parts + 1] = "other entries → " .. (general and ("te_bridge_log_webhook from " .. min) or "nowhere")
    if #resourceHooks > 0 then parts[#parts + 1] = "own webhooks (all levels): " .. table.concat(resourceHooks, "; ") end
    local line = ("discord log (from %s): %s"):format(level or "info", table.concat(parts, " | "))
    if unknown then
        line = line .. (" | discordLog.minLevel = '%s' unknown (debug|info|warn|error), %s used"):format(
            DiscordLog.cut(unknown, 20), min)
    end
    return line
end

--- Convars carry only secrets and connection data; the minimum level moved into the config. A convar still set
--- is named once at the start.
function DiscordLog.legacyConvarWarning(getConvar)
    local value = getConvar(DiscordLog.LEGACY_MIN_LEVEL_CONVAR, "")
    if value == nil or value == "" then return nil end
    return ("convar %s (%s) is ignored: set discordLog.minLevel in te_bridge/config/config.lua instead and remove"
        .. " the line from server.cfg"):format(DiscordLog.LEGACY_MIN_LEVEL_CONVAR, DiscordLog.cut(value, 20))
end

--- Keys never sent to Discord: IP addresses, tokens, hardware ids, endpoints, passwords, secrets, raw Discord ids
--- (By/Target show the people as mentions).
function DiscordLog.hiddenKey(key)
    if type(key) ~= "string" then return false end
    local lower = key:lower()
    if lower == "ip" or lower:match("^ip[_%-]") or lower:match("[_%-]ip$") or key:match("%lIp$") or key:match("%lIP$")
        or key:match("^ip%u") or lower:match("ipaddress") then
        return true
    end
    for _, part in ipairs({ "token", "hwid", "endpoint", "password", "secret", "discord" }) do
        if lower:find(part, 1, true) then return true end
    end
    return false
end

--- Cuts to at most max bytes with "…" at the end, never inside a UTF-8 character (Discord refuses invalid UTF-8).
function DiscordLog.cut(text, max)
    if #text <= max then return text end
    local s = text:sub(1, max - 3):gsub("[\192-\255][\128-\191]*$", "")
    return s .. "…"
end

--- Text of a value: an IPv4 address anywhere in it is replaced, cut to MAX_VALUE characters.
local function valueText(value, encode, hidden)
    local text
    if type(value) == "table" then
        local ok, json = pcall(encode, value)
        text = ok and json or "{…}"
    else
        text = tostring(value)
    end
    text = text:gsub("%d+%.%d+%.%d+%.%d+", hidden):gsub("[\r\n]+", " ")
    return DiscordLog.cut(text, MAX_VALUE)
end

local function partyText(party)
    if type(party) ~= "table" then return nil end
    local text = party.name and tostring(party.name) or "?"
    if party.serverId then text = ("%s (ID %s)"):format(text, tostring(party.serverId)) end
    if party.discordId and tostring(party.discordId):match("^%d+$") then text = text .. " <@" .. party.discordId .. ">" end
    return text
end

--- Title of an entry: the readable name of its action (data.menuAction, else the event) in the language; a
--- command as "Command: /name"; else the name itself.
function DiscordLog.title(entry, language)
    local titles = DiscordLog.TITLES[language] or DiscordLog.TITLES.en
    local data = type(entry.data) == "table" and entry.data or {}
    local action = type(data.menuAction) == "string" and data.menuAction ~= "" and data.menuAction or nil
    if action then
        local mode = action:match("^selfVehicle_(.+)$")
        if mode then return ("%s (%s)"):format(titles.selfvehicle, mode) end
        return titles[action] or DiscordLog.TITLES.en[action] or action
    end
    if entry.event == "admin_command" and type(data.command) == "string" and data.command ~= "" then
        local texts = TEXTS[language] or TEXTS.en
        return ("%s: /%s"):format(texts.command, data.command:gsub("^/", ""))
    end
    local event = tostring(entry.event or "?")
    return titles[event] or event
end

--- The embed of one entry. entry = { event, level, resource, actor = party, target = party, data, time (os.time) }
function DiscordLog.embed(entry, language, encode)
    local texts = TEXTS[language] or TEXTS.en
    local lines = {}
    local data = type(entry.data) == "table" and entry.data or {}
    if type(data.message) == "string" and data.message ~= "" then
        lines[#lines + 1] = valueText(data.message, encode, texts.hidden)
    end
    local by, target = partyText(entry.actor), partyText(entry.target)
    if by then lines[#lines + 1] = ("**%s:** %s"):format(texts.by, by) end
    if target then lines[#lines + 1] = ("**%s:** %s"):format(texts.target, target) end

    local keys = {}
    for k, v in pairs(data) do
        if k ~= "message" and type(v) ~= "function" and not DiscordLog.hiddenKey(k) and not PARTY_KEYS[k]
            and not (k == "command" and entry.event == "admin_command") then
            keys[#keys + 1] = tostring(k)
        end
    end
    table.sort(keys)
    for i = 1, math.min(#keys, MAX_KEYS) do
        lines[#lines + 1] = ("%s: %s"):format(keys[i], valueText(data[keys[i]], encode, texts.hidden))
    end
    if #keys > MAX_KEYS then lines[#lines + 1] = ("… +%d"):format(#keys - MAX_KEYS) end

    local description = table.concat(lines, "\n")
    description = DiscordLog.cut(description, MAX_DESCRIPTION)
    local title = DiscordLog.cut(DiscordLog.title(entry, language), MAX_TITLE)
    return {
        title = title,
        description = description ~= "" and description or nil,
        color = COLOURS[entry.level] or COLOURS.info,
        footer = { text = ("%s · %s"):format(DiscordLog.cut(tostring(entry.resource or "?"), 40), tostring(entry.level or "info")) },
        timestamp = os.date("!%Y-%m-%dT%H:%M:%SZ", entry.time or os.time()),
    }
end

local function embedSize(embed)
    return #(embed.title or "") + #(embed.description or "") + #(embed.footer and embed.footer.text or "")
end

--- Wait time of a 429 in ms: retry_after of the body (seconds), else the header Retry-After, else RETRY_MS.
function DiscordLog.retryAfterMs(text, headers)
    local seconds = type(text) == "string" and tonumber(text:match('"retry_after"%s*:%s*([%d%.]+)'))
    if not seconds and type(headers) == "table" then
        seconds = tonumber(headers["Retry-After"] or headers["retry-after"])
    end
    if not seconds then return DiscordLog.RETRY_MS end
    return math.ceil(seconds * 1000) + 250
end

--- The queue per webhook. deps = { post(url, body, cb(status, text, headers)), encode(table) → string,
--- now() → ms, warn(text) }. Returns { add(url, name, embed), tick(), pending(url) }.
function DiscordLog.newSender(deps)
    local hooks = {}   -- url -> { name, queue = { { embed, at } }, nextAt, busy, inflight, attempts, dropped }

    local function hook(url, name)
        local w = hooks[url]
        if not w then
            w = { name = name, queue = {}, nextAt = 0, busy = false, inflight = 0, attempts = 0, dropped = 0, said = {} }
            hooks[url] = w
        end
        return w
    end

    local function warnOnce(w, key, text)
        if w.said[key] then return end
        w.said[key] = true
        deps.warn(text)
    end

    local function dropFront(w, count)
        for _ = 1, count do table.remove(w.queue, 1) end
    end

    local function finish(w, count, status, text, headers)
        w.busy, w.inflight = false, 0
        local now = deps.now()
        if status >= 200 and status < 300 then
            dropFront(w, count)
            w.attempts = 0
            w.said = {}
            w.nextAt = now + DiscordLog.MIN_INTERVAL_MS
        elseif status == 429 then
            w.nextAt = now + DiscordLog.retryAfterMs(text, headers)
        elseif status == 0 or status >= 500 then
            w.attempts = w.attempts + 1
            if w.attempts >= DiscordLog.MAX_ATTEMPTS then
                dropFront(w, count)
                w.attempts = 0
                deps.warn(("discord log: %s did not answer (%d), %d entries dropped"):format(w.name, status, count))
            end
            w.nextAt = now + DiscordLog.RETRY_MS
        else
            -- 400 (bad embed), 401/403/404 (webhook deleted or wrong): repeating would not help
            dropFront(w, count)
            w.attempts = 0
            warnOnce(w, "status" .. status, ("discord log: %s refused the entries (HTTP %d), check the webhook"):format(w.name, status))
            w.nextAt = now + DiscordLog.MIN_INTERVAL_MS
        end
    end

    local function send(url, w)
        local embeds, chars = {}, 0
        for _, item in ipairs(w.queue) do
            local size = embedSize(item.embed)
            if #embeds >= DiscordLog.MAX_EMBEDS or (#embeds > 0 and chars + size > DiscordLog.MAX_CHARS) then break end
            embeds[#embeds + 1] = item.embed
            chars = chars + size
        end
        local count = #embeds
        w.busy, w.inflight = true, count
        if w.dropped > 0 then
            deps.warn(("discord log: %d entries for %s dropped, more than %d were waiting"):format(w.dropped, w.name, DiscordLog.MAX_QUEUE))
            w.dropped = 0
        end
        local body = deps.encode({ allowed_mentions = { parse = {} }, embeds = embeds })
        deps.post(url, body, function(status, text, headers)
            finish(w, count, tonumber(status) or 0, text, headers)
        end)
    end

    local sender = {}

    function sender.add(url, name, embed)
        local w = hook(url, name)
        w.queue[#w.queue + 1] = { embed = embed, at = deps.now() }
        while #w.queue > DiscordLog.MAX_QUEUE do
            -- never the entries on their way: finish() removes those by count
            table.remove(w.queue, w.busy and w.inflight + 1 or 1)
            w.dropped = w.dropped + 1
        end
    end

    function sender.tick()
        local now = deps.now()
        for url, w in pairs(hooks) do
            local first = w.queue[1]
            if not w.busy and first and now >= w.nextAt
                and (#w.queue >= DiscordLog.MAX_EMBEDS or now - first.at >= DiscordLog.BATCH_MS) then
                send(url, w)
            end
        end
    end

    function sender.pending(url)
        local w = hooks[url]
        return w and #w.queue or 0
    end

    return sender
end

-- ── In FiveM ─────────────────────────────────────────────────────────────────────────────────────────

local function settings()
    local s = Config and type(Config.discordLog) == "table" and Config.discordLog or {}
    return {
        level = DiscordLog.LEVELS[s.level] and s.level or "info",
        minLevel = s.minLevel,
        language = s.language == "de" and "de" or "en",
        alongside = s.alongside ~= false,
    }
end

local sender
local warnedUrls = {}

local function startSender()
    if sender then return sender end
    sender = DiscordLog.newSender({
        post = function(url, body, cb) Http.discordWebhook(url, body, cb) end,
        encode = json.encode,
        now = GetGameTimer,
        warn = function(text) print(("^3[te_bridge] %s^0"):format(text)) end,
    })
    Citizen.CreateThread(function()
        while true do
            Citizen.Wait(DiscordLog.TICK_MS)
            sender.tick()
        end
    end)
    return sender
end

--- Whether the webhooks also get the entries while another provider is the log script of the area.
function DiscordLog.alongside(provider)
    if provider and provider.id == "discord" then return false end
    return settings().alongside
end

--- Queues an entry for its webhook. Returns true when a webhook takes it. people = { actor, target } as
--- TeamLog.party builds them (nil: the actor's server id only).
function DiscordLog.write(event, level, actor, data, options, people)
    local s = settings()
    if (DiscordLog.LEVELS[level] or DiscordLog.LEVELS.info) < DiscordLog.LEVELS[s.level] then return false end
    options = type(options) == "table" and options or {}
    local url, name = DiscordLog.route(level, options, GetConvar, s.minLevel)
    if not url then return false end
    if not DiscordLog.validUrl(url) then
        if not warnedUrls[name] then
            warnedUrls[name] = true
            print(("^1[te_bridge] %s is no Discord webhook address (https://discord.com/api/webhooks/…), not used^0"):format(name))
        end
        return false
    end
    people = type(people) == "table" and people or {}
    local actorParty = people.actor
    if not actorParty and tonumber(actor) then
        actorParty = { serverId = tonumber(actor), name = GetPlayerName(tonumber(actor)) }
    end
    startSender().add(url, name, DiscordLog.embed({
        event = event, level = level, resource = options.resource, actor = actorParty, target = people.target,
        data = data, time = os.time(),
    }, s.language, json.encode))
    return true
end

-- One console line after the start (not to Discord): which category goes where and from which level.
if Citizen and IsDuplicityVersion and IsDuplicityVersion() then
    local legacy = DiscordLog.legacyConvarWarning(GetConvar)
    if legacy then print("^3[te_bridge] WARN: " .. legacy .. "^0") end
    Citizen.SetTimeout(10000, function()
        local resources = {}
        for i = 0, GetNumResources() - 1 do
            local name = GetResourceByFindIndex(i)
            if name then resources[#resources + 1] = name end
        end
        local provider = Integrations and Integrations.get("log")
        local active = (provider and provider.id == "discord") or DiscordLog.alongside(provider)
        local s = settings()
        local line = DiscordLog.summary(GetConvar, resources, active, s.level, s.minLevel)
        if line then print(("^2[te_bridge] %s^0"):format(line)) end
    end)
end
