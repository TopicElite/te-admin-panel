-- te_staff:action: every action of the menu and the quick menu goes through here. The handlers live in
-- server/menu/actions/*.lua and register themselves with MenuActions.register.

MenuActions = {}

local handlers = {}

--- def = { permission = 'right' | nil (the handler checks itself), target = true (needs a player online), run(ctx) }
---
--- target: actions against EXACTLY one player (also oneself). Without the check targetId = -1 would make
--- TriggerClientEvent a broadcast to ALL clients (kill, freeze, bring … for everyone) with a single right. Not for
--- actions that only go to the admin, nor where the menu sends the (maybe outdated) selection along anyway.
function MenuActions.register(name, def)
    handlers[name] = def
end

local Context = {}
Context.__index = Context

--- Error message to the admin; returns nil so a handler can `return ctx:fail(…)`.
function Context:fail(key, vars)
    TriggerClientEvent('te_staff:actionError', self.src, self.action, T(key, vars))
    return nil
end

--- Error message whose text is already finished (from te_jobs, the panel).
function Context:failText(text)
    TriggerClientEvent('te_staff:actionError', self.src, self.action, text)
    return nil
end

function Context:ok(key, vars)
    TriggerClientEvent('te_staff:actionSuccess', self.src, self.action, T(key, vars))
end

--- Whether the target's client could load the model (its answer: true, false, nil = none in time); else tells the admin.
function Context:modelLoaded(answer, model)
    if answer == true then return true end
    self:fail(answer == false and 'vehicles.model_not_found' or 'menu.no_answer', { model = model })
    return false
end

--- Record in the panel and the log script; action defaults to the one being run.
function Context:log(targetId, reason, extra, action)
    MenuShared.logAction(self.session, action or self.action, targetId, reason, extra)
end

--- The player must (still) have a character loaded.
function Context:requireCharacter(targetId)
    if Bridge:getCharacterId(targetId) then return true end
    self:fail('menu.player_not_found')
    return false
end

local function dutyMissing(action, session)
    return action ~= 'duty'
        and session.permissions['dutyRequired'] == true
        and session.permissions['dutyexempt'] ~= true
        and not IsDutyActive(tostring(session.discordId))
end

-- Noclip off is taken BEFORE rate limit, token and duty check: it only shows the sender again. Refused (another
-- action < 200 ms before, duty no longer met, token gone) they would stay hidden for everyone, while the client
-- already ended noclip by key.
local function takeNoclipOff(src, action, payload)
    if action ~= 'noclip' or not HiddenAdmins.isNoclip(src) then return end
    if type(payload) == 'table' and payload.active == true then return end
    HiddenAdmins.forgetNoclip(src)
    -- same state on the client: when the off came from the quick menu or the menu, noclip still runs there
    TriggerClientEvent('te_staff:doNoclip', src, false)
end

RegisterNetEvent('te_staff:action', function(token, action, targetId, payload)
    local src = source
    if type(token) ~= 'string' or type(action) ~= 'string' then return end
    takeNoclipOff(src, action, payload)
    local session = MenuShared.session(src, token, 'action')
    if not session then return end

    local ctx = setmetatable({
        src      = src,
        session  = session,
        action   = action,
        payload  = type(payload) == 'table' and payload or {},
        targetId = targetId ~= nil and math.tointeger(tonumber(targetId)) or nil,
    }, Context)

    if dutyMissing(action, session) then return ctx:fail('menu.duty_required') end

    -- `> 0` first: GetPlayerName(0) throws, -1 would be a broadcast
    ctx.targetOnline = ctx.targetId ~= nil and ctx.targetId > 0 and GetPlayerName(ctx.targetId) ~= nil

    local def = handlers[action]
    if not def then return end
    if def.target and not ctx.targetOnline then return ctx:fail('menu.player_not_found') end
    if def.permission and not HasPermission(session, def.permission) then return end
    def.run(ctx)
end)
