-- Texts te_staff shows without asking the panel (connect window, queue, kicks in the game), from the panel's
-- templates (Settings → Discord → Templates), fetched at start and every REFRESH_MS through te_bridge
-- (`fetchGameTexts`). The panel fills only the global placeholders; {reason}, {queue.position} … are filled here
-- by the panel's rule: an empty placeholder drops its line.
-- DEFAULTS apply until the panel has delivered anything (start without the panel), in the language of te_staff.
-- They are the default texts of GameTextKind.kt (discord-templates/defaults*.properties): change both together.

GameTexts = {}

local REFRESH_MS       = 5 * 60000
local STARTUP_DELAY_MS = 3000
local RETRY_MS         = 30000

local DEFAULTS = {
    de = {
        cards = {
            CONNECT_SECURITY = {
                upperLine = "SICHERHEIT", title = "Zugang gesperrt",
                text = "Bei der Sicherheitsprüfung deines Accounts gab es Auffälligkeiten.",
                footer = "Du hältst das für einen Fehler? Stelle einen Entbannungs-Antrag.",
            },
            CONNECT_ERROR = {
                upperLine = "VERBINDUNG", title = "Verbindung abgelehnt",
                text = "Fehler beim Laden der Benutzerdaten.",
                footer = "Versuch es erneut oder melde dich im Support.",
            },
            CONNECT_NO_DISCORD_ID = {
                upperLine = "VERBINDUNG", title = "Discord nicht verknüpft",
                text = "Wir konnten deine Discord-ID nicht auslesen.",
                footer = "Starte Discord, verknüpfe es in den FiveM-Einstellungen und verbinde dich erneut.",
            },
            CONNECT_MAINTENANCE = {
                upperLine = "WARTUNG", title = "{maintenance.title}",
                text = "{maintenance.message}\nWarteschlange: Platz {queue.position} von {queue.size}",
                footer = "Du kannst dieses Fenster offen lassen. Sobald der Server freigegeben ist, verbindest du automatisch.",
            },
        },
        texts = {
            CONNECT_CHECKING       = "Zugang wird geprüft …",
            CONNECT_QUEUE          = "Warteschlange: Du bist auf Platz {queue.position} von {queue.size}.",
            CONNECT_BUTTON_DISCORD = "Discord beitreten",
            CONNECT_BUTTON_UNBAN   = "Entbannungs-Antrag",
            KICK_STAFF             = "Du wurdest vom Server gekickt.\n\nGrund: {reason}\nVon: {staff.name}",
            KICK_SECURITY          = "Sicherheitsverstoß erkannt.",
        },
    },
    en = {
        cards = {
            CONNECT_SECURITY = {
                upperLine = "SECURITY", title = "Access blocked",
                text = "The security check of your account found irregularities.",
                footer = "Do you think this is a mistake? Submit an unban request.",
            },
            CONNECT_ERROR = {
                upperLine = "CONNECTION", title = "Connection refused",
                text = "Error while loading the user data.",
                footer = "Try again or contact support.",
            },
            CONNECT_NO_DISCORD_ID = {
                upperLine = "CONNECTION", title = "Discord not linked",
                text = "We could not read your Discord ID.",
                footer = "Start Discord, link it in the FiveM settings and connect again.",
            },
            CONNECT_MAINTENANCE = {
                upperLine = "MAINTENANCE", title = "{maintenance.title}",
                text = "{maintenance.message}\nQueue: position {queue.position} of {queue.size}",
                footer = "You can leave this window open. As soon as the server is open again, you connect automatically.",
            },
        },
        texts = {
            CONNECT_CHECKING       = "Checking access …",
            CONNECT_QUEUE          = "Queue: you are at position {queue.position} of {queue.size}.",
            CONNECT_BUTTON_DISCORD = "Join Discord",
            CONNECT_BUTTON_UNBAN   = "Unban request",
            KICK_STAFF             = "You were kicked from the server.\n\nReason: {reason}\nBy: {staff.name}",
            KICK_SECURITY          = "Security violation detected.",
        },
    },
}

local current = { cards = {}, texts = {} }

local function defaults()
    return DEFAULTS[Locale.current()] or DEFAULTS[Locale.FALLBACK]
end

--- Replaces {name} with values[name]. A line with a placeholder whose value is empty is dropped; unknown
--- placeholders (not in values) stay, like in the panel.
function GameTexts.fill(text, values)
    values = values or {}
    local lines = {}
    for line in (tostring(text or "") .. "\n"):gmatch("(.-)\n") do
        local dropped = false
        local filled = line:gsub("{([%w%.]+)}", function(name)
            local value = values[name]
            if value == nil then return nil end
            value = tostring(value)
            if value == "" then dropped = true end
            return value
        end)
        if not dropped then lines[#lines + 1] = filled end
    end
    return (table.concat(lines, "\n"):gsub("\n\n\n+", "\n\n"):match("^%s*(.-)%s*$"))
end

function GameTexts.card(kind, values)
    local fallback = defaults().cards
    local card = current.cards[kind] or fallback[kind] or fallback.CONNECT_ERROR
    return {
        upperLine = GameTexts.fill(card.upperLine, values),
        title     = GameTexts.fill(card.title, values),
        text      = GameTexts.fill(card.text, values),
        footer    = GameTexts.fill(card.footer, values),
    }
end

function GameTexts.text(kind, values)
    return GameTexts.fill(current.texts[kind] or defaults().texts[kind] or "", values)
end

--- The same card as one text (setKickReason, deferrals.update), like GameCard.plainText in the panel.
function GameTexts.plainText(card)
    local head = {}
    for _, part in ipairs({ card.upperLine, card.title }) do
        if part and part ~= "" then head[#head + 1] = part end
    end
    local blocks = {}
    for _, part in ipairs({ table.concat(head, "\n"), card.text, card.footer }) do
        if part and part ~= "" then blocks[#blocks + 1] = part end
    end
    return table.concat(blocks, "\n\n")
end

local function count(t)
    local n = 0
    for _ in pairs(t) do n = n + 1 end
    return n
end

local function refresh(retryOnFailure)
    Bridge:fetchGameTexts(function(data)
        if type(data) == "table" and type(data.cards) == "table" and type(data.texts) == "table" then
            current = { cards = data.cards, texts = data.texts }
            debugPrint("[GameTexts] %d cards, %d texts from the panel", count(data.cards), count(data.texts))
        elseif retryOnFailure then
            Citizen.SetTimeout(RETRY_MS, function() refresh(true) end)
        end
    end)
end

Citizen.SetTimeout(STARTUP_DELAY_MS, function() refresh(true) end)

Citizen.CreateThread(function()
    while true do
        Citizen.Wait(REFRESH_MS)
        refresh(false)
    end
end)
