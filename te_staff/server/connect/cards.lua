-- Adaptive cards of the connect window (deferrals). Every card has the same layout, so refusal and maintenance
-- look alike: optional logo (cardLogo), upper line (category, coloured, small), title, text (reason, duration,
-- position come from the template), subtle footer, link buttons. Upper line, title, text and footer are the panel's
-- templates (CONNECT_*), the button addresses come from the settings (discordInvite, unbanUrl).
-- Built as tables + json.encode, so quotes and line breaks in a ban reason need no escaping.

local CARD_SCHEMA  = "https://adaptivecards.io/schemas/adaptive-card.json"
local CARD_VERSION = "1.6"

local function textBlock(text, opts)
    opts = opts or {}
    local block = {
        type                = "TextBlock",
        text                = text,
        wrap                = true,
        horizontalAlignment = opts.align   or "Center",
        size                = opts.size    or "Default",
        spacing             = opts.spacing or "Default",
    }
    if opts.weight   then block.weight   = opts.weight end
    if opts.color    then block.color    = opts.color end
    if opts.subtle   then block.isSubtle = true end
    if opts.style    then block.style    = opts.style end
    return block
end

local function actionSet(actions)
    if #actions == 0 then return nil end
    local items = {}
    for _, action in ipairs(actions) do
        table.insert(items, {
            type  = "Action.OpenUrl",
            title = action.title,
            url   = action.url,
            style = action.style or "default",
        })
    end
    return {
        type                = "ActionSet",
        actions             = items,
        horizontalAlignment = "Center",
        spacing             = "Large",
    }
end

--- opts = { eyebrow, eyebrowColor, title, text, footer, actions }

local function buildCard(opts)
    local body = {}

    local logoUrl = Config.deferralLogoUrl
    if logoUrl and logoUrl ~= "" then
        table.insert(body, {
            type                = "Image",
            url                 = logoUrl,
            size                = "Medium",
            horizontalAlignment = "Center",
            spacing             = "None",
        })
    end

    if opts.eyebrow then
        table.insert(body, textBlock(opts.eyebrow, {
            size    = "Small",
            weight  = "Bolder",
            color   = opts.eyebrowColor or "Attention",
            spacing = "Large",
        }))
    end

    table.insert(body, textBlock(opts.title, {
        size    = "ExtraLarge",
        weight  = "Bolder",
        color   = "Light",
        spacing = "None",
    }))

    if opts.text and opts.text ~= "" then
        -- not subtle: the client's card style turns a subtle Light text dark grey on the dark background
        table.insert(body, textBlock(opts.text, {
            size    = "Medium",
            color   = "Light",
            spacing = "Medium",
        }))
    end

    if opts.footer and opts.footer ~= "" then
        table.insert(body, textBlock(opts.footer, {
            size    = "Small",
            subtle  = true,
            spacing = "Large",
        }))
    end

    local actions = actionSet(opts.actions or {})
    if actions then table.insert(body, actions) end

    return json.encode({
        type       = "AdaptiveCard",
        body       = body,
        ["$schema"] = CARD_SCHEMA,
        version    = CARD_VERSION,
    })
end

local function linkAction(textKind, url, style)
    if not url or url == "" then return nil end
    return { title = GameTexts.text(textKind), url = url, style = style }
end

--- Discord invite, on sanction cards also the unban request. No address, no button.
local function actionsFor(withUnban)
    local actions = {}
    local discord = linkAction("CONNECT_BUTTON_DISCORD", Config.discordInviteUrl, withUnban and "default" or "positive")
    if discord then actions[#actions + 1] = discord end
    if withUnban then
        local unban = linkAction("CONNECT_BUTTON_UNBAN", Config.unbanUrl, "destructive")
        if unban then actions[#actions + 1] = unban end
    end
    return actions
end

local function cardFrom(card, eyebrowColor, withUnban)
    return buildCard({
        eyebrow      = card.upperLine ~= "" and card.upperLine or nil,
        eyebrowColor = eyebrowColor,
        title        = card.title,
        text         = card.text,
        footer       = card.footer,
        actions      = actionsFor(withUnban),
    })
end

function buildMaintenanceCard(state, queuePos, queueMax)
    local known = queuePos and queuePos > 0 and queueMax and queueMax > 0
    local card = GameTexts.card("CONNECT_MAINTENANCE", {
        ["maintenance.title"]   = state.title,
        ["maintenance.message"] = state.message,
        ["queue.position"]      = known and queuePos or "…",
        ["queue.size"]          = known and queueMax or "…",
    })
    return cardFrom(card, "Warning", false)
end

-- Refusals: the texts come as `card` with the panel's connect check. Without `card` (fallback check, no Discord ID,
-- a panel without cards) the matching template from GameTexts.

local function fallbackCard(response)
    if response.noDiscordIdFound then return GameTexts.card("CONNECT_NO_DISCORD_ID") end
    if response.securityBan then return GameTexts.card("CONNECT_SECURITY") end
    local card = GameTexts.card("CONNECT_ERROR")
    if response.message and response.message ~= "" then card.text = response.message end
    return card
end

function buildAdaptiveCard(response)
    local card = type(response.card) == "table" and response.card or fallbackCard(response)
    local sanction = response.banned == true or response.securityBan == true
    return cardFrom(card, sanction and "Attention" or "Warning", sanction)
end

--- The same card as plain text for setKickReason (no card is drawn there).
function connectRejectionText(response)
    if response.message and response.message ~= "" then return response.message end
    return GameTexts.plainText(type(response.card) == "table" and response.card or fallbackCard(response))
end
