-- Look of a vehicle that its stored properties leave out. The game rolls primary, secondary, pearl and wheel colour
-- from the model's colour combinations, and the plate style, anew every time the vehicle is created, so a row without
-- them shows another vehicle in each preview and after each take-out. Pure Lua, no natives:
--   server_script '@te_bridge/imports/vehiclelook.lua'
--
--   VehicleLook.complete(props)                 fills the missing values the server can decide, returns their names
--   VehicleLook.fillFromClient(target, stored, client)
--                                               takes client values only where `stored` has none, returns their names
--   VehicleLook.valid(key, value)               is this a value the game accepts for that field?

VehicleLook = {}

VehicleLook.PAINT = 111     -- metallic white
VehicleLook.WHEEL = 156     -- the game's own rim colour
VehicleLook.PLATE = 0       -- blue on white

local function integer(value, min, max)
    value = tonumber(value)
    return value ~= nil and value == math.floor(value) and value >= min and value <= max
end

local function paint(value)
    if type(value) == "table" then
        -- a custom colour as { r, g, b }
        if #value ~= 3 then return false end
        for i = 1, 3 do
            if not integer(value[i], 0, 255) then return false end
        end
        return true
    end
    return integer(value, 0, 160)
end

local function extras(value)
    if type(value) ~= "table" then return false end
    local count = 0
    for id, state in pairs(value) do
        count = count + 1
        if count > 21 or not integer(id, 0, 20) then return false end
        if type(state) ~= "boolean" and state ~= 0 and state ~= 1 then return false end
    end
    return true
end

-- What a client may fill in: only a client knows which extras and liveries a model has, and a vehicle another script
-- spawned carries the colours that client saw.
local CHECKS = {
    color1           = paint,
    color2           = paint,
    pearlescentColor = function(v) return integer(v, 0, 160) end,
    wheelColor       = function(v) return integer(v, 0, 160) end,
    plateIndex       = function(v) return integer(v, 0, 12) end,
    modLivery        = function(v) return integer(v, 0, 64) end,
    extras           = extras,
}

function VehicleLook.valid(key, value)
    local check = CHECKS[key]
    return check ~= nil and check(value) == true
end

local function missing(stored, key)
    local value = stored[key]
    -- -1 = "no livery" in the framework's notation, which makes the game roll one
    if key == "modLivery" then return value == nil or (tonumber(value) or -1) < 0 end
    return value == nil
end

--- Fills colours, pearl, wheel colour and plate style where `props` has none. A fixed look rather than one per plate:
--- the same as te_bridge gives a new vehicle (addOwnedVehicle), and the owner repaints it like any other.
--- @return string[] names of the filled fields, sorted (empty = nothing changed)
function VehicleLook.complete(props)
    local filled = {}
    if type(props) ~= "table" then return filled end
    local function put(key, value)
        if props[key] == nil then
            props[key] = value
            filled[#filled + 1] = key
        end
    end
    -- one colour alone: the other matches it, as on a factory car
    local primary = type(props.color1) == "number" and props.color1 or nil
    local secondary = type(props.color2) == "number" and props.color2 or nil
    put("color1", secondary or VehicleLook.PAINT)
    put("color2", primary or VehicleLook.PAINT)
    put("pearlescentColor", type(props.color1) == "number" and props.color1 or 0)
    put("wheelColor", VehicleLook.WHEEL)
    put("plateIndex", VehicleLook.PLATE)
    table.sort(filled)
    return filled
end

--- Copies look values from `client` into `target` where `stored` has none and the value is valid. Never changes a
--- stored value, so nobody gets a free repaint, livery or set of extras over one the vehicle already has.
--- @return string[] names of the copied fields, sorted
function VehicleLook.fillFromClient(target, stored, client)
    local copied = {}
    if type(target) ~= "table" or type(stored) ~= "table" or type(client) ~= "table" then return copied end
    for key in pairs(CHECKS) do
        if missing(stored, key) and client[key] ~= nil and VehicleLook.valid(key, client[key]) then
            target[key] = client[key]
            copied[#copied + 1] = key
        end
    end
    table.sort(copied)
    return copied
end
