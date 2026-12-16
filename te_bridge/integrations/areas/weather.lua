-- Weather where a player is (server), for apps such as the weather app of te_phone.
--   getWeather(x, y) → { weather, temperature?, name?, forecast?, places?, wind?, heat?, minute? } | nil
--     weather      GTA weather type in capitals ("CLEAR", "RAIN", …)
--     temperature  degrees Celsius, nil when the script has none
--     name         name of the area, nil = the whole map
--     forecast     { { at = minute of the day, weather, temperature? } } (at most 12)
--     places       other areas: { { name, weather, temperature? } } (at most 8)
--     wind         wind strength 0–1, heat = a heatwave is on, minute = in-game minute of the day (0–1439)
-- A provider gets (x, y) and answers that table (only `weather` is needed); a script of your own can stand
-- in with export:<resource>:<function>. Without a weather script getWeather returns nil.
-- Only scripts that document an export to read the weather are built in: te_weather and qb-weathersync
-- (getWeatherState). cd_easytime, vSync and Renewed-Weathersync document none and need export:.

Integrations.area("weather", {
    side = "server",
    required = { "current" },
    custom = "current",
})

local function upper(value)
    return type(value) == "string" and value ~= "" and value:upper() or nil
end

--- The answer of a provider cleaned up, nil without a weather type. Global for the tests.
function Weather_clean(raw)
    if type(raw) ~= "table" then return nil end
    local weather = upper(raw.weather)
    if not weather then return nil end
    local out = {
        weather = weather,
        temperature = tonumber(raw.temperature),
        name = type(raw.name) == "string" and raw.name or nil,
        wind = tonumber(raw.wind),
        heat = raw.heat == true,
        minute = math.tointeger(tonumber(raw.minute)),
        forecast = {},
        places = {},
    }
    if out.minute and (out.minute < 0 or out.minute > 1439) then out.minute = nil end
    for _, f in ipairs(type(raw.forecast) == "table" and raw.forecast or {}) do
        local at, kind = math.tointeger(tonumber(f.at)), upper(f.weather)
        if at and kind and #out.forecast < 12 then
            out.forecast[#out.forecast + 1] = { at = at, weather = kind, temperature = tonumber(f.temperature) }
        end
    end
    for _, p in ipairs(type(raw.places) == "table" and raw.places or {}) do
        local kind = upper(p.weather)
        if type(p.name) == "string" and kind and #out.places < 8 then
            out.places[#out.places + 1] = { name = p.name, weather = kind, temperature = tonumber(p.temperature) }
        end
    end
    return out
end

-- te_weather: areas with temperature, forecast and heatwaves
Integrations.provide("weather", {
    id = "te_weather",
    resources = { "te_weather" },
    current = function(x, y)
        local res = exports.te_weather
        local area = res:GetWeatherAt(x, y)
        if type(area) ~= "table" then return nil end
        local okTime, clock = pcall(function() return res:GetTime() end)
        local minute = okTime and type(clock) == "table" and tonumber(clock.hour) and (clock.hour * 60 + (tonumber(clock.minute) or 0)) or nil
        local places, wind = {}, nil
        local okState, state = pcall(function() return res:GetState() end)
        if okState and type(state) == "table" then
            wind = type(state.settings) == "table" and tonumber(state.settings.wind) or nil
            for _, entry in ipairs(type(state.areas) == "table" and state.areas or {}) do
                if entry.kind == "city" and entry.name ~= area.name then
                    local weather, temperature = entry.weather, entry.temperature
                    if entry.dynamic and minute and type(entry.forecast) == "table" and #entry.forecast > 0 then
                        local pick = entry.forecast[#entry.forecast]
                        for _, step in ipairs(entry.forecast) do
                            if step.at <= minute then pick = step else break end
                        end
                        weather, temperature = pick.weather, pick.temperature
                    end
                    places[#places + 1] = { name = entry.name, weather = weather, temperature = temperature }
                end
            end
        end
        local okHeat, heat = pcall(function() return res:IsHeatwaveActive(x, y) end)
        return {
            weather = area.weather, temperature = area.temperature, name = area.name, forecast = area.forecast,
            places = places, wind = wind, heat = okHeat and heat == true, minute = minute,
        }
    end,
})

-- qb-weathersync: one weather for the whole map, no temperature
Integrations.provide("weather", {
    id = "qb-weathersync",
    resources = { "qb-weathersync" },
    current = function()
        return { weather = exports["qb-weathersync"]:getWeatherState() }
    end,
})

if Integrations.IS_SERVER then
    exports("getWeather", function(x, y)
        if type(x) == "table" or type(x) == "vector3" then x, y = x.x, x.y end
        x, y = tonumber(x), tonumber(y)
        if not x or not y then return nil end
        local ok, raw = Integrations.call("weather", "current", x, y)
        if not ok then return nil end
        return Weather_clean(raw)
    end)
end
