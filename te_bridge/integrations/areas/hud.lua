-- Small permanent displays of a HUD script (client): a chip or a text line the player sees while a mode
-- runs (te_staff: coordinates, godmode, super jump).
--   registerHudModule(id, def)   def = { label, kind = "chip" | "text", icon?, text, color? ("#rrggbb") }
--   setHudModule(id, values)     changes fields of a display; false when the HUD does not know the id (it
--                                restarted), register it again then
--   removeHudModule(id)
--   setHudHidden(hidden)         hides the whole HUD (an arena, a cutscene); isHudHidden() -> true | false
-- A display belongs to the resource that registered it and goes when that resource stops. Without a HUD
-- script the fallback draws the displays as text lines at the bottom of the screen.

Integrations.area("hud", {
    side = "client",
    required = { "register", "set", "remove" },
    optional = { "hide", "isHidden" },
    fallback = "text",
})

--- The display as the provider gets it, nil when it is not one. Global for the tests.
function Hud_cleanDefinition(def)
    if type(def) ~= "table" then return nil end
    local clean = {}
    for key, value in pairs(def) do clean[key] = value end
    clean.kind = clean.kind == "text" and "text" or "chip"
    if type(clean.text) ~= "string" then clean.text = "" end
    return clean
end

-- ---- fallback: text lines drawn by the bridge ----

local LINE_HEIGHT = 0.028
local BOTTOM_Y = 0.955
local shown, order = {}, {}
local drawing = false
Hud_hidden = false   -- the whole HUD hidden by setHudHidden (text fallback and providers without `hide`)

local function rgb(color)
    local r, g, b = tostring(color or ""):match("^#(%x%x)(%x%x)(%x%x)$")
    if not r then return 255, 255, 255 end
    return tonumber(r, 16), tonumber(g, 16), tonumber(b, 16)
end

local function drawLine(def, y)
    local text = def.text ~= "" and def.text or nil
    if not text then return false end
    if def.kind == "text" and def.label then text = ("%s: %s"):format(def.label, text) end
    SetTextFont(4)
    SetTextScale(0.35, 0.35)
    SetTextColour(rgb(def.color))
    SetTextOutline()
    SetTextCentre(true)
    BeginTextCommandDisplayText("STRING")
    AddTextComponentSubstringPlayerName(text)
    EndTextCommandDisplayText(0.5, y)
    return true
end

-- Hidden or nothing to show: look again this often instead of every frame.
local IDLE_DRAW_MS = 250

local function startDrawing()
    if drawing then return end
    drawing = true
    CreateThread(function()
        while #order > 0 do
            local y, drawn = BOTTOM_Y, false
            if not Hud_hidden then
                for i = #order, 1, -1 do
                    if drawLine(shown[order[i]], y) then y, drawn = y - LINE_HEIGHT, true end
                end
            end
            Wait(drawn and 0 or IDLE_DRAW_MS)
        end
        drawing = false
    end)
end

-- The minimap belongs to the HUD script of the server (qb-hud hides it on foot, for example). te_bridge only
-- hides it for setHudHidden(true) and only shows it again when it hid it itself; never every frame.
local radarHiddenByBridge = false

--- What DisplayRadar to call for `hidden`: false (hide), true (show again) or nil (leave it). Global for the tests.
function Hud_radarChange(hidden, hiddenByBridge)
    if hidden and not hiddenByBridge then return false end
    if not hidden and hiddenByBridge then return true end
    return nil
end

local function setRadar(hidden)
    local change = Hud_radarChange(hidden, radarHiddenByBridge)
    if change == nil then return end
    radarHiddenByBridge = not change
    DisplayRadar(change)
end

-- te_hud draws the displays in its own HUD (priority before the fallback).
Integrations.provide("hud", {
    id = "te_hud",
    resources = { "te_hud" },
    priority = 10,
    register = function(id, def) return exports.te_hud:RegisterModule(id, def) end,
    set = function(id, values) return exports.te_hud:SetModule(id, values) end,
    remove = function(id) return exports.te_hud:RemoveModule(id) end,
    hide = function(hidden) exports.te_hud:HideHud(hidden) end,
    isHidden = function() return exports.te_hud:IsHudHidden() == true end,
})

Integrations.provide("hud", {
    id = "text",
    register = function(id, def)
        if not shown[id] then order[#order + 1] = id end
        shown[id] = def
        startDrawing()
        return true
    end,
    set = function(id, values)
        local def = shown[id]
        if not def then return false end
        for key, value in pairs(values) do def[key] = value end
        return true
    end,
    hide = function(hidden)
        Hud_hidden = hidden
        setRadar(hidden)
    end,
    isHidden = function() return Hud_hidden end,
    remove = function(id)
        if not shown[id] then return false end
        shown[id] = nil
        for i, existing in ipairs(order) do
            if existing == id then table.remove(order, i) break end
        end
        return true
    end,
})

-- ---- facade ----

if not Integrations.IS_SERVER then
    local owners = {}   -- id -> resource that registered it

    local function validId(id) return type(id) == "string" and id ~= "" end

    exports("registerHudModule", function(id, def)
        def = Hud_cleanDefinition(def)
        if not validId(id) or not def then return false end
        owners[id] = GetInvokingResource() or GetCurrentResourceName()
        local ok, result = Integrations.call("hud", "register", id, def)
        return ok and result ~= false
    end)

    exports("setHudModule", function(id, values)
        if not validId(id) or type(values) ~= "table" then return false end
        local ok, result = Integrations.call("hud", "set", id, values)
        if not ok then return nil end
        return result
    end)

    local function remove(id)
        owners[id] = nil
        return (Integrations.call("hud", "remove", id))
    end

    exports("removeHudModule", function(id)
        if not validId(id) then return false end
        return remove(id)
    end)

    exports("setHudHidden", function(hidden)
        hidden = hidden == true
        local ok = Integrations.call("hud", "hide", hidden)
        if not ok then
            Hud_hidden = hidden
            setRadar(hidden)
        end
        return true
    end)

    exports("isHudHidden", function()
        local ok, hidden = Integrations.call("hud", "isHidden")
        if ok then return hidden == true end
        return Hud_hidden
    end)

    -- the HUD script only sees te_bridge as the caller, so the bridge clears the displays of a stopped resource
    AddEventHandler("onClientResourceStop", function(resource)
        for id, owner in pairs(owners) do
            if owner == resource then remove(id) end
        end
    end)
end
