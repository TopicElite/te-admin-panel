logger = {
    debug = function(fmt, ...) print(("^5[DEBUG] [te_staff]^0 " .. fmt):format(...)) end,
    info  = function(fmt, ...) print(("^2[INFO]  [te_staff]^0 " .. fmt):format(...)) end,
    warn  = function(fmt, ...) print(("^3[WARN]  [te_staff]^0 " .. fmt):format(...)) end,
    error = function(fmt, ...) print(("^1[ERROR] [te_staff]^0 " .. fmt):format(...)) end,
}

-- What shows in the game: messages to the player go through te_bridge (hudNotify, area notify; docs/bridge.md),
-- announcements too (area announce), and so do the small permanent displays (coordinates, godmode, super jump; area
-- hud, without a HUD script te_bridge draws them as text lines). The admin menu itself (menu, quick menu, toasts in
-- the open menu) lives in html/.

--- What runs on this server and unlocks tiles in the menu; goes with every openPanel to the NUI (state.features).
--- The server checks the same condition again.
function PanelFeatures()
    return {
        -- opening or viewing a player's inventory needs ox_inventory
        oxInventory = GetResourceState('ox_inventory') == 'started',
    }
end

-- Permanent displays through te_bridge (area hud). te_bridge removes them itself when te_staff stops.
function hudRegister(id, def) return exports.te_bridge:registerHudModule(id, def) end
--- false when the HUD does not know the display (it restarted): register it again
function hudSet(id, values) return exports.te_bridge:setHudModule(id, values) end
function hudRemove(id) return exports.te_bridge:removeHudModule(id) end

--- Message to the own player. kind = success|error|warning|info (inform works too)
function hudNotify(title, text, kind, duration, id, sound)
    if type(text) ~= 'string' or text == '' then return end
    exports.te_bridge:notify({
        id       = id,
        title    = type(title) == 'string' and title ~= '' and title or nil,
        text     = text,
        kind     = kind or 'info',
        duration = tonumber(duration),
        sound    = sound,
    })
end

-- Permanent displays of the staff modes in the HUD.
local HUD_MODES = {
    godmode   = { label = 'hud.godmode_label',   icon = 'shield', text = 'hud.godmode',   color = '#d9534f' },
    superjump = { label = 'hud.superjump_label', icon = 'up',     text = 'hud.superjump', color = '#e0a33a' },
}

function setModeHud(mode, active)
    local def = HUD_MODES[mode]
    if not def then return end
    local id = 'te_staff_' .. mode
    if active then
        hudRegister(id, { label = T(def.label), kind = 'chip', icon = def.icon, text = T(def.text), color = def.color })
    else
        hudRemove(id)
    end
end

-- Staff invincibility, counted per reason: several modes (noclip, godmode, invisible, super jump, the landing after
-- noclip) want protection at the same time, and ending ONE must not end the others'. Besides SetEntityInvincible
-- a medical script with its own injury and death system has to know, or it keeps counting regardless of the native
-- flag: through te_bridge (area invincible, nothing without a setting).

local invincibleReasons = {}
local invincibleActive  = false

--- reason: one key per mode ('noclip', 'godmode', 'invisible', 'superjump', 'landing', 'troll_landing')
function setStaffInvincible(reason, enabled)
    invincibleReasons[reason] = enabled and true or nil

    local shouldBeActive = next(invincibleReasons) ~= nil
    SetEntityInvincible(PlayerPedId(), shouldBeActive)

    if shouldBeActive == invincibleActive then return end
    invincibleActive = shouldBeActive
    exports.te_bridge:setInvincible(shouldBeActive)
end

--- Full reset (character change, resource stop).
function clearStaffInvincible()
    invincibleReasons = {}
    SetEntityInvincible(PlayerPedId(), false)
    if not invincibleActive then return end
    invincibleActive = false
    exports.te_bridge:setInvincible(false)
end
