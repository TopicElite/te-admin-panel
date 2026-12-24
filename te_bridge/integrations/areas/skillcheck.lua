-- A skill check for the local player (lock picking, hot-wiring …), client. Blocks the calling thread.
--   skillCheck(rounds) → true when every round was hit
--       rounds = { "easy" | "medium" | "hard", … } (one entry per round; a single string is one round)
-- Without a minigame script the fallback draws a bar with a moving marker; E inside the zone hits. The zone has the
-- accent colour of the UI theme.

Integrations.area("skillcheck", {
    side = "client",
    required = { "run" },
    fallback = "native",
})

local LEVELS = { easy = true, medium = true, hard = true }

--- The cleaned-up rounds, nil when there is none. Global for the tests.
function SkillCheck_clean(rounds)
    if type(rounds) == "string" then rounds = { rounds } end
    if type(rounds) ~= "table" then return nil end
    local list = {}
    for _, r in ipairs(rounds) do list[#list + 1] = LEVELS[r] and r or "medium" end
    return #list > 0 and list or nil
end

Integrations.provide("skillcheck", {
    id = "te_hud",
    resources = { "te_hud" },
    priority = 10,
    run = function(rounds) return exports.te_hud:SkillCheck(rounds) == true end,
})

Integrations.provide("skillcheck", {
    id = "ox_lib",
    resources = { "ox_lib" },
    run = function(rounds) return exports.ox_lib:skillCheck(rounds) == true end,
})

-- ---- fallback: bar with a marker ----

local ZONE = { easy = 0.22, medium = 0.14, hard = 0.08 }
local SPEED = { easy = 0.6, medium = 0.8, hard = 1.1 }   -- bar widths per second

--- The zone takes the accent of the UI theme (panel > Config.ui > default), read once per check, not per frame.
local function zoneColour()
    local theme = GlobalState.teUiTheme
    local accent = type(theme) == "table" and theme.accent or (Config.ui and Config.ui.accent)
    local r, g, b = UiTheme.rgb(accent)
    return { r, g, b }
end

local function round(level, zone)
    local width = ZONE[level]
    local zoneStart = 0.3 + math.random() * (0.65 - width)
    local started = GetGameTimer()
    while true do
        local position = ((GetGameTimer() - started) / 1000) * SPEED[level]
        if position > 1.0 then return false end
        DrawRect(0.5, 0.85, 0.25, 0.02, 0, 0, 0, 170)
        DrawRect(0.375 + 0.25 * (zoneStart + width / 2), 0.85, 0.25 * width, 0.02, zone[1], zone[2], zone[3], 200)
        DrawRect(0.375 + 0.25 * position, 0.85, 0.003, 0.03, 255, 255, 255, 255)
        if IsControlJustPressed(0, 38) then
            return position >= zoneStart and position <= zoneStart + width
        end
        Wait(0)
    end
end

Integrations.provide("skillcheck", {
    id = "native",
    run = function(rounds)
        local zone = zoneColour()
        local passed = true
        Prompt_claim("te_bridge", "skillcheck", nil, 100)   -- E belongs to the bar
        for _, level in ipairs(rounds) do
            passed = round(level, zone)
            if not passed then break end
            Wait(250)
        end
        Prompt_release("te_bridge", "skillcheck")
        return passed
    end,
})

if not Integrations.IS_SERVER then
    exports("skillCheck", function(rounds)
        rounds = SkillCheck_clean(rounds)
        if not rounds then return false end
        local ok, passed = Integrations.call("skillcheck", "run", rounds)
        return ok and passed == true
    end)
end
