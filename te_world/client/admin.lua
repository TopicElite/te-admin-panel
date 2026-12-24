-- Editor in the game (web/): opens the page, passes its requests to the server (server/admin.lua, which decides every
-- right and value) and does what only the client can: own position, walking to a spot, teleport.

local KEY_TAKE, KEY_BACK = 191, 194   -- ENTER, BACKSPACE: no conflict with E at an elevator stop
local WALK_GRACE_MS = 500             -- the ENTER that pressed the button in the page must not take the spot at once
local FADE_MS = 300
local COLLISION_WAIT_MS = 4000

local open = false
local placing = false
-- shown inside te_staff's menu: the page there asks by itself (embedOpen) and the focus belongs to te_staff
local embedded = false

--- The texts of the page (ui.*, error.*) in the given or configured language over the English ones.
local function texts(wanted)
    local lang = wanted or Config.locale
    local out = {}
    local function add(code)
        local ok, list = pcall(json.decode, LoadResourceFile(GetCurrentResourceName(), ('locales/%s.json'):format(code)) or '')
        for key, text in pairs(ok and type(list) == 'table' and list or {}) do
            if key:match('^ui%.') or key:match('^error%.') then out[key] = text end
        end
    end
    add('en')
    if lang ~= 'en' then add(lang) end
    return out
end

--- Position (body height: NPCs stand 1 m lower, floors are the spot where one stands) and heading of the player.
local function position()
    local ped = PlayerPedId()
    local c = GetEntityCoords(ped)
    return { x = c.x, y = c.y, z = c.z, heading = GetEntityHeading(ped) }
end

local function ask(name, ...)
    local answer = TE.callback.await(name, ...)
    return type(answer) == 'table' and answer or { ok = false, code = 'generic' }
end

--- tab: 'edit' or 'population'; place: result of walking to a spot, for the form that is still open in the page.
local function show(tab, place)
    if open and not embedded then return end
    -- a page in te_staff's menu that was closed with the menu never says so; the own window takes over
    if embedded then open, embedded = false, false end
    local answer = ask('adminData')
    if not answer.ok then return TE.notify(L('error.' .. tostring(answer.code)), 'error') end
    if open then return end
    open = true
    TE.nui.open({ action = 'open', tab = tab, place = place, data = answer.data, texts = texts(), locale = Config.locale }, {
        onTimeout = function() open = false end,
    })
end

local function close()
    if not open then return end
    open = false
    TE.nui.close({ action = 'close' })
end

-- A second command while walking ends the walk: the page comes back with the form as it was.
RegisterNetEvent('te_world:client:openEditor', function()
    if placing then placing = false else show('edit') end
end)
RegisterNetEvent('te_world:client:openPopulation', function()
    if placing then placing = false else show('population') end
end)

local function pressed(control)
    return IsControlJustReleased(0, control) or IsDisabledControlJustReleased(0, control)
end

--- Waits while the admin walks to a spot; ENTER takes it (→ position), BACKSPACE returns without one (→ false).
local function walkToSpot(label)
    placing = true
    local spot, ready = nil, GetGameTimer() + WALK_GRACE_MS
    -- claimed, so walking past a point does not open it with a key meant for the spot
    TE.prompt.show('place', L('place.hint', label), { priority = 50 })
    while placing do
        if GetGameTimer() >= ready and pressed(KEY_TAKE) then
            spot = position()
            placing = false
        elseif pressed(KEY_BACK) then
            placing = false
        end
        Wait(0)
    end
    TE.prompt.hide('place')
    return spot or false
end

--- The page is away while the admin walks; it comes back with the form as it was.
local function walk(label)
    if placing then return end
    placing = true
    close()
    CreateThread(function() show('edit', walkToSpot(label)) end)
end

local function teleport(x, y, z)
    local ped = PlayerPedId()
    local vehicle = GetVehiclePedIsIn(ped, false)
    local entity = vehicle ~= 0 and vehicle or ped
    DoScreenFadeOut(FADE_MS)
    Wait(FADE_MS + 25)
    FreezeEntityPosition(entity, true)
    SetPedCoordsKeepVehicle(ped, x, y, z)
    local giveUp = GetGameTimer() + COLLISION_WAIT_MS
    while GetGameTimer() < giveUp and not HasCollisionLoadedAroundEntity(ped) do
        RequestCollisionAtCoord(x, y, z)
        Wait(0)
    end
    FreezeEntityPosition(entity, false)
    DoScreenFadeIn(FADE_MS)
    -- for a script that moves the player itself every frame (a free camera), so it follows
    TriggerEvent('te_world:teleported', x, y, z)
end

--- A request of the page; ignored while the page is not open.
local function page(name, fn)
    RegisterNUICallback(name, function(data, cb)
        if not open or type(data) ~= 'table' then return cb({ ok = false, code = 'generic' }) end
        cb(fn(data) or { ok = true })
    end)
end

page('close', function() close() end)

--- The page inside te_staff's menu: the same data as the own window, without taking the focus. data.tool is the key
--- of the admin tool it was opened for.
RegisterNUICallback('embedOpen', function(data, cb)
    if type(data) ~= 'table' then return cb({ ok = false, code = 'generic' }) end
    local answer = ask('adminData')
    if not answer.ok then return cb(answer) end
    open, embedded = true, true
    local lang = (data.lang == 'en' or data.lang == 'de') and data.lang or Config.locale
    cb({ ok = true, data = answer.data, texts = texts(lang), locale = lang,
        tab = data.tool == GetCurrentResourceName() .. ':population' and 'population' or 'edit' })
end)

RegisterNUICallback('embedClose', function(_, cb)
    if embedded then open, embedded = false, false end
    cb({ ok = true })
end)
page('refresh', function() return ask('adminData') end)
page('save', function(data) return ask('adminSave', data.kind, data.data) end)
page('delete', function(data) return ask('adminDelete', data.kind, data.id) end)
page('population', function(data) return ask('adminPopulation', data.values) end)
page('populationControl', function(data) return ask('adminPopulationControl', data.enabled) end)
page('position', position)
page('walk', function(data)
    local label = tostring(data.label or ''):sub(1, 80)
    -- embedded, te_staff hides its window meanwhile and the answer brings the spot back to the waiting page
    if embedded then
        if placing then return { ok = false, code = 'generic' } end
        return { ok = true, place = walkToSpot(label) }
    end
    walk(label)
end)
page('teleport', function(data)
    local answer = ask('adminTeleport', data.x, data.y, data.z)
    if answer.ok then CreateThread(function() teleport(answer.x, answer.y, answer.z) end) end
    return answer
end)

AddEventHandler('onResourceStop', function(resource)
    if resource ~= GetCurrentResourceName() then return end
    if open then SetNuiFocus(false, false) end
end)
