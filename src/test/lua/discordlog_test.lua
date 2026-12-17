-- Discord webhooks of the area log (te_bridge/server/core/discordlog.lua) outside of FiveM: address check,
-- routing by category, hidden keys, batching, throttling, 429 and errors.
-- Start from the repository root: lua5.3 src/test/lua/discordlog_test.lua

local failures = 0
local function check(ok, what)
    if ok then print("ok   " .. what) else
        failures = failures + 1
        print("FAILED: " .. what)
    end
end

-- a small JSON encoder: enough for the bodies
local function encode(v)
    local t = type(v)
    if t == "table" then
        if next(v) == nil then return "[]" end
        if #v > 0 then
            local parts = {}
            for _, x in ipairs(v) do parts[#parts + 1] = encode(x) end
            return "[" .. table.concat(parts, ",") .. "]"
        end
        local keys = {}
        for k in pairs(v) do keys[#keys + 1] = tostring(k) end
        table.sort(keys)
        local parts = {}
        for _, k in ipairs(keys) do parts[#parts + 1] = encode(k) .. ":" .. encode(v[k]) end
        return "{" .. table.concat(parts, ",") .. "}"
    elseif t == "string" then
        return '"' .. v:gsub('[%c"\\]', function(c) return ("\\u%04x"):format(c:byte()) end) .. '"'
    end
    return tostring(v)
end

dofile("te_bridge/server/core/discordlog.lua")

-- addresses
check(DiscordLog.validUrl("https://discord.com/api/webhooks/123456/abc_DEF-9"), "url: discord.com webhook")
check(DiscordLog.validUrl("https://discordapp.com/api/webhooks/1/x"), "url: discordapp.com webhook")
check(DiscordLog.validUrl("https://discord.com/api/v10/webhooks/1/x"), "url: versioned api")
check(not DiscordLog.validUrl("http://discord.com/api/webhooks/1/x"), "url: plain http refused")
check(not DiscordLog.validUrl("https://evil.com/api/webhooks/1/x"), "url: other host refused")
check(not DiscordLog.validUrl("https://discord.com.evil.com/api/webhooks/1/x"), "url: look-alike host refused")
check(not DiscordLog.validUrl("https://discord.com/api/webhooks/1/x?wait=true"), "url: no query")
check(not DiscordLog.validUrl("https://discord.com/api/webhooks/1/x/../../users"), "url: no path tricks")
check(not DiscordLog.validUrl(nil), "url: nil refused")

-- routing
local convars = {
    te_bridge_log_webhook = "https://discord.com/api/webhooks/1/all",
    te_bridge_log_webhook_menu = "https://discord.com/api/webhooks/2/menu",
}
local function getConvar(name, default) return convars[name] or default end
local url, name = DiscordLog.webhookFor(DiscordLog.categoryOf({ team = { category = "menu" }, resource = "te_staff" }), getConvar)
check(url == convars.te_bridge_log_webhook_menu and name == "te_bridge_log_webhook_menu", "route: team category has its own webhook")
url = DiscordLog.webhookFor(DiscordLog.categoryOf({ resource = "te-carsteal" }), getConvar)
check(url == convars.te_bridge_log_webhook, "route: without its own webhook the general one")
check(DiscordLog.categoryOf({ category = "Haus Kauf", resource = "te_housing" }) == "haus_kauf", "route: options.category wins, cleaned")
check(DiscordLog.categoryOf({ resource = "te-carsteal" }) == "te_carsteal", "route: resource name as category")
check(DiscordLog.webhookFor("x", function(_, d) return d end) == nil, "route: nothing set, nothing sent")

-- hidden keys and values
for _, key in ipairs({ "ip", "playerIp", "ipAddress", "target_ip", "token", "accessToken", "hwid", "endpoint", "password" }) do
    check(DiscordLog.hiddenKey(key), "hidden: " .. key)
end
for _, key in ipairs({ "zip", "relationship", "item", "reason", "description" }) do
    check(not DiscordLog.hiddenKey(key), "shown: " .. key)
end
local embed = DiscordLog.embed({
    event = "ic_admin_menu_action", level = "warn", resource = "te_staff",
    actor = { name = "Admin", serverId = 3, discordId = "123" }, target = { name = "Player", serverId = 9 },
    data = { menuAction = "kick", reason = "from 10.0.0.1", playerIp = "1.2.3.4", token = "abc" }, time = 0,
}, "de", encode)
check(embed.title == "Gekickt" and embed.color == 0xf1c40f, "embed: readable title of the action and colour of the level")
check(embed.description:find("**Von:** Admin (ID 3) <@123>", 1, true) ~= nil, "embed: actor in German with a mention")
check(embed.description:find("**Ziel:** Player (ID 9)", 1, true) ~= nil, "embed: target")
check(not embed.description:find("1.2.3.4", 1, true) and not embed.description:find("abc", 1, true), "embed: no IP key, no token")
check(not embed.description:find("10.0.0.1", 1, true) and embed.description:find("[ausgeblendet]", 1, true), "embed: IP inside a value hidden")
check(embed.footer.text == "te_staff · warn" and embed.timestamp == "1970-01-01T00:00:00Z", "embed: footer and time")
local long = {}
for i = 1, 30 do long["k" .. i] = ("v"):rep(200) end
embed = DiscordLog.embed({ event = ("e"):rep(200), level = "info", data = long }, "en", encode)
check(#embed.description <= 400 and #embed.title <= 80, "embed: kept short")
check(DiscordLog.cut("aaäb", 4) == "a…" and DiscordLog.cut(("ä"):rep(10), 8) == "ää…", "cut: never inside a UTF-8 character")

-- W-2: titles, no fields twice, no raw Discord ids
embed = DiscordLog.embed({
    event = "ic_admin_menu_action", level = "info", resource = "te_staff",
    actor = { name = "Admin Char", serverId = 3, discordId = "111" }, target = { name = "Target Char", serverId = 9, discordId = "222" },
    data = { menuAction = "revive", adminName = "AdminSteam", adminCharName = "Admin Char", adminDiscordId = "111",
        targetServerId = 9, targetName = "Target Char", targetDiscordId = "222", isOnDuty = true, reason = "rp" },
    time = 0,
}, "en", encode)
check(embed.title == "Revived", "title: English name of the action")
check(DiscordLog.title({ data = { menuAction = "revive" } }, "de") == "Wiederbelebt", "title: German name of the action")
check(DiscordLog.title({ data = { menuAction = "someNewAction" } }, "de") == "someNewAction", "title: unknown action keeps its name")
check(DiscordLog.title({ data = { menuAction = "selfVehicle_spawn" } }, "de") == "Eigenes Fahrzeug (spawn)", "title: own vehicle with its mode")
check(DiscordLog.title({ event = "admin_command", data = { command = "car" } }, "de") == "Befehl: /car", "title: command")
check(DiscordLog.title({ event = "DevLaserUsed", data = {} }, "en") == "Dev laser used", "title: event without action")
check(DiscordLog.title({ event = "te_garage:ready", data = {} }, "en") == "te_garage:ready", "title: other events keep their name")
local d = embed.description
check(d:find("**By:** Admin Char (ID 3) <@111>", 1, true) and d:find("**Target:** Target Char (ID 9) <@222>", 1, true),
    "fields: By and Target as before")
for _, key in ipairs({ "adminName", "adminCharName", "adminDiscordId", "targetServerId", "targetName", "targetDiscordId", "menuAction" }) do
    check(not d:find(key .. ":", 1, true), "fields: no " .. key .. " next to By/Target")
end
check(d:find("isOnDuty: true", 1, true) and d:find("reason: rp", 1, true), "fields: the rest stays")
check(not d:find("\n111", 1, true) and not d:find(": 111", 1, true) and not d:find(": 222", 1, true), "fields: no raw Discord id as a value")
embed = DiscordLog.embed({ event = "ic_admin_bundle", level = "info", data = { menuAction = "open", bundleCreatedByDiscordId = "333",
    playerDiscordId = "444", bundleId = "b1" } }, "en", encode)
check(not embed.description:find("333", 1, true) and not embed.description:find("444", 1, true)
    and embed.description:find("bundleId: b1", 1, true), "fields: Discord ids of bundles left out")

-- W-1: the general webhook gets team actions always, other entries from discordLog.minLevel on
local hooks = { te_bridge_log_webhook = "https://discord.com/api/webhooks/1/all" }
local function hookConvar(n, default) return hooks[n] or default end
local team = { team = { category = "menu" }, category = "menu", resource = "te_staff" }
check(DiscordLog.route("info", team, hookConvar) == hooks.te_bridge_log_webhook, "filter: team action at info goes to the general webhook")
check(DiscordLog.route("debug", { team = {}, resource = "te_x" }, hookConvar) ~= nil, "filter: team action of another resource too")
check(DiscordLog.route("info", { resource = "te_garage" }, hookConvar) == nil, "filter: info of a resource stays out (default warn)")
check(DiscordLog.route("debug", { resource = "te_garage" }, hookConvar) == nil, "filter: debug stays out")
check(DiscordLog.route("warn", { resource = "te_mechanic" }, hookConvar) ~= nil, "filter: warn goes out")
check(DiscordLog.route("error", { resource = "te_mechanic" }, hookConvar) ~= nil, "filter: error goes out")
check(DiscordLog.route("info", { category = "menu", resource = "te_x" }, hookConvar) == nil, "filter: a category name alone is no team action")
check(DiscordLog.route("info", { resource = "te_garage" }, hookConvar, "info") ~= nil, "filter: minLevel info lets info through")
check(DiscordLog.route("debug", { resource = "te_garage" }, hookConvar, "info") == nil, "filter: minLevel info keeps debug out")
check(DiscordLog.route("warn", { resource = "te_garage" }, hookConvar, " ERROR ") == nil
    and DiscordLog.route("info", team, hookConvar, " ERROR ") ~= nil,
    "filter: minLevel error (any case) keeps warn out, team actions still go")
local lvl, unknown = DiscordLog.minLevel("loud")
check(lvl == "warn" and unknown == "loud", "filter: unknown minLevel → warn")
hooks.te_bridge_log_webhook_min_level = "info"
check(DiscordLog.route("info", { resource = "te_garage" }, hookConvar) == nil, "filter: the former convar no longer counts")
local legacy = DiscordLog.legacyConvarWarning(hookConvar)
check(legacy and legacy:find("te_bridge_log_webhook_min_level (info) is ignored", 1, true)
    and legacy:find("discordLog.minLevel", 1, true), "former convar set: one warning naming the setting")
hooks.te_bridge_log_webhook_min_level = nil
check(DiscordLog.legacyConvarWarning(hookConvar) == nil, "no former convar, no warning")
hooks.te_bridge_log_webhook_te_garage = "https://discord.com/api/webhooks/5/garage"
local u, n = DiscordLog.route("info", { resource = "te_garage" }, hookConvar)
check(u == hooks.te_bridge_log_webhook_te_garage and n == "te_bridge_log_webhook_te_garage", "filter: a category webhook gets info as before")
check(DiscordLog.route("debug", { resource = "te_garage" }, hookConvar) ~= nil, "filter: a category webhook gets every level")
check(DiscordLog.route("info", { resource = "min_level" }, hookConvar) == nil, "filter: the former convar is never a category webhook")
check(DiscordLog.route("info", team, function(_, default) return default end) == nil, "filter: no webhook, nothing")

-- the console line after the start
local line = DiscordLog.summary(hookConvar, { "te_garage", "te_staff", "ox_lib" }, true, "info")
check(line == "discord log (from info): team actions: menu, command, devtools, jobs, world, bundle → te_bridge_log_webhook"
    .. " | other entries → te_bridge_log_webhook from warn | own webhooks (all levels): te_garage → te_bridge_log_webhook_te_garage",
    "summary: categories, general webhook, min level, own webhooks")
hooks = { te_bridge_log_webhook_menu = "https://discord.com/api/webhooks/2/menu" }
line = DiscordLog.summary(hookConvar, {}, true, "info", "x")
check(line:find("menu → te_bridge_log_webhook_menu; command, devtools, jobs, world, bundle → nowhere", 1, true)
    and line:find("other entries → nowhere", 1, true) and line:find("discordLog.minLevel = 'x' unknown", 1, true), "summary: only a category webhook")
check(not line:find("discord.com", 1, true), "summary: never an address")
check(DiscordLog.summary(function(_, default) return default end, { "te_garage" }, true, "info") == nil, "summary: nothing set, no line")
check(DiscordLog.summary(hookConvar, {}, false, "info"):find("off", 1, true) ~= nil, "summary: webhooks set but turned off")

-- retry_after
check(DiscordLog.retryAfterMs('{"message":"rate limited","retry_after":1.5,"global":false}') == 1750, "429: retry_after of the body")
check(DiscordLog.retryAfterMs(nil, { ["Retry-After"] = "2" }) == 2250, "429: header as fallback")
check(DiscordLog.retryAfterMs(nil, nil) == DiscordLog.RETRY_MS, "429: default wait")

-- the queue
local now, posts, warnings = 0, {}, {}
local sender = DiscordLog.newSender({
    post = function(u, body, cb) posts[#posts + 1] = { url = u, body = body, cb = cb } end,
    encode = encode, now = function() return now end,
    warn = function(text) warnings[#warnings + 1] = text end,
})
local A, B = "https://discord.com/api/webhooks/1/a", "https://discord.com/api/webhooks/2/b"
local function small(i) return { title = "e" .. i, description = "d", footer = { text = "r" } } end
local function embeds(post) local n = 0 for _ in post.body:gmatch('"title"') do n = n + 1 end return n end

sender.add(A, "te_bridge_log_webhook", small(1))
sender.tick()
check(#posts == 0, "batch: a single entry waits for more")
now = DiscordLog.BATCH_MS
sender.tick()
check(#posts == 1 and embeds(posts[1]) == 1 and posts[1].body:find('"allowed_mentions":{"parse":[]}', 1, true),
    "batch: sent after the wait, nobody pinged")
posts[1].cb(204)
for i = 2, 25 do sender.add(A, "te_bridge_log_webhook", small(i)) end
sender.tick()
check(#posts == 1, "throttle: not again before the interval")
now = now + DiscordLog.MIN_INTERVAL_MS
sender.tick()
check(#posts == 2 and embeds(posts[2]) == 10, "batch: ten embeds in one message")
sender.tick()
check(#posts == 2, "throttle: one message on its way at a time")
posts[2].cb(429, '{"retry_after": 3}')
now = now + DiscordLog.MIN_INTERVAL_MS
sender.tick()
check(#posts == 2, "429: waits for retry_after")
now = now + 3000
sender.tick()
check(#posts == 3 and embeds(posts[3]) == 10 and posts[3].body:find('"e2"', 1, true), "429: the same batch again afterwards")
posts[3].cb(200)
check(sender.pending(A) == 14, "sent entries leave the queue")

local function lastTo(u) for i = #posts, 1, -1 do if posts[i].url == u then return posts[i], i end end end
local function countTo(u) local n = 0 for _, p in ipairs(posts) do if p.url == u then n = n + 1 end end return n end

sender.add(B, "te_bridge_log_webhook_menu", small(100))
now = now + DiscordLog.MIN_INTERVAL_MS
sender.tick()
check(countTo(B) == 1 and countTo(A) == 4, "throttle: each webhook on its own")

-- errors
lastTo(A).cb(500)
now = now + DiscordLog.RETRY_MS
sender.tick()
check(countTo(A) == 5 and sender.pending(A) == 14, "5xx: kept and tried again")
lastTo(A).cb(0)
now = now + DiscordLog.RETRY_MS
sender.tick()
lastTo(A).cb(503)
check(sender.pending(A) == 4 and #warnings == 1, "5xx: dropped after the third attempt, said once")
lastTo(B).cb(404)
check(sender.pending(B) == 0 and warnings[2]:find("HTTP 404", 1, true) and not warnings[2]:find("discord.com", 1, true),
    "404: dropped, the warning names the convar, never the address")

-- overflow
local C = "https://discord.com/api/webhooks/3/c"
for i = 1, DiscordLog.MAX_QUEUE + 5 do sender.add(C, "te_bridge_log_webhook_c", small(i)) end
check(sender.pending(C) == DiscordLog.MAX_QUEUE, "overflow: the oldest are dropped")
sender.tick()
local last = posts[#posts]
check(last.url == C and last.body:find('"e6"', 1, true) and warnings[#warnings]:find("5 entries", 1, true), "overflow: said with the next message")

-- embeds larger than DiscordLog.embed makes them still stay below Discord's 6000 characters
local D = "https://discord.com/api/webhooks/4/d"
for i = 1, 10 do sender.add(D, "d", { title = ("t"):rep(80), description = ("d"):rep(700) .. i, footer = { text = ("f"):rep(60) } }) end
sender.tick()
check(embeds(posts[#posts]) < 10, "size: a message stays below 6000 characters")

-- setting discordLog.alongside: on by default, off when set to false, never twice when discord is the log script
Config = nil
check(DiscordLog.alongside({ id = "other" }) == true, "alongside: on without a setting")
Config = { discordLog = { alongside = false } }
check(DiscordLog.alongside({ id = "other" }) == false, "alongside: false turns it off")
check(DiscordLog.alongside(nil) == false, "alongside: false also without a log script")
Config = { discordLog = { alongside = true } }
check(DiscordLog.alongside(nil) == true, "alongside: on without a log script")
check(DiscordLog.alongside({ id = "discord" }) == false, "alongside: not with discord as the log script")
Config = nil

if failures > 0 then
    print(("%d check(s) failed"):format(failures))
    os.exit(1)
end
print("all passed")
