-- Progress bars (client): progress(data) waits until the bar is full or cancelled and returns true when it
-- ran through. Belongs in a thread.
--   data = { duration (ms), label, canCancel? (only true cancels), disable? = { move, car, combat },
--            anim? = { dict, clip, flag? } | { scenario } }
-- A provider (also export:/event:) gets the cleaned-up table and returns true/false. Without a script the
-- fallback `native` draws the label with the remaining seconds, blocks the disabled controls, plays the
-- animation and cancels with X.

Integrations.area("progress", {
    side = "client",
    required = { "run" },
    optional = { "cancel" },
    custom = "run",
    fallback = "native",
})

--- The cleaned-up bar, nil when it has no duration. Global for the tests.
function Progress_clean(data)
    if type(data) ~= "table" then return nil end
    local duration = math.tointeger(tonumber(data.duration))
    if not duration or duration <= 0 then return nil end
    local given = type(data.disable) == "table" and data.disable or {}
    local disable = {}
    for _, key in ipairs({ "move", "car", "combat" }) do
        if given[key] == true then disable[key] = true end
    end
    local anim = type(data.anim) == "table" and data.anim or nil
    if anim and not ((type(anim.dict) == "string" and type(anim.clip) == "string") or type(anim.scenario) == "string") then
        anim = nil
    end
    return {
        duration = duration,
        label = type(data.label) == "string" and data.label or "",
        canCancel = data.canCancel == true,
        disable = disable,
        anim = anim,
    }
end

Integrations.provide("progress", {
    id = "te_hud",
    resources = { "te_hud" },
    priority = 10,
    run = function(data) return exports.te_hud:RunProgress(data) == true end,
    cancel = function() exports.te_hud:CancelProgress() end,
})

Integrations.provide("progress", {
    id = "ox_lib",
    resources = { "ox_lib" },
    run = function(data)
        return exports.ox_lib:progressBar({
            duration = data.duration, label = data.label, useWhileDead = false, canCancel = data.canCancel,
            disable = data.disable, anim = data.anim,
        }) == true
    end,
    cancel = function() exports.ox_lib:cancelProgress() end,
})

Integrations.provide("progress", {
    id = "progressbar",
    resources = { "progressbar" },
    run = function(data)
        local result
        local anim = data.anim or {}
        exports.progressbar:Progress({
            name = "te_bridge_progress", duration = data.duration, label = data.label, useWhileDead = false,
            canCancel = data.canCancel,
            controlDisables = { disableMovement = data.disable.move, disableCarMovement = data.disable.car,
                disableMouse = false, disableCombat = data.disable.combat },
            animation = anim.dict and { animDict = anim.dict, anim = anim.clip, flags = anim.flag or 1 }
                or (anim.scenario and { task = anim.scenario }) or nil,
        }, function(cancelled) result = not cancelled end)
        while result == nil do Wait(50) end
        return result
    end,
})

if Integrations.IS_SERVER then return end

local KEY_CANCEL = 73   -- X (INPUT_VEH_DUCK)
local MOVE_CONTROLS = { 30, 31, 21, 22, 36 }
local CAR_CONTROLS = { 63, 64, 71, 72, 75 }
local COMBAT_CONTROLS = { 24, 25, 37, 140, 141, 142, 257, 263 }

local function loadDict(dict)
    RequestAnimDict(dict)
    local deadline = GetGameTimer() + 2000
    while not HasAnimDictLoaded(dict) and GetGameTimer() < deadline do Wait(10) end
    return HasAnimDictLoaded(dict)
end

local function drawLabel(text)
    SetTextFont(4)
    SetTextScale(0.0, 0.45)
    SetTextCentre(true)
    SetTextOutline()
    BeginTextCommandDisplayText("STRING")
    AddTextComponentSubstringPlayerName(text)
    EndTextCommandDisplayText(0.5, 0.88)
end

local cancelled = false

Integrations.provide("progress", {
    id = "native",
    cancel = function() cancelled = true end,
    run = function(data)
        cancelled = false
        local ped = PlayerPedId()
        local anim = data.anim
        if anim and anim.dict and loadDict(anim.dict) then
            TaskPlayAnim(ped, anim.dict, anim.clip, 8.0, -8.0, -1, anim.flag or 1, 0, false, false, false)
        elseif anim and anim.scenario then
            TaskStartScenarioInPlace(ped, anim.scenario, 0, true)
        end
        local endsAt = GetGameTimer() + data.duration
        local done = true
        while GetGameTimer() < endsAt do
            Wait(0)
            if data.disable.move then for _, c in ipairs(MOVE_CONTROLS) do DisableControlAction(0, c, true) end end
            if data.disable.car then for _, c in ipairs(CAR_CONTROLS) do DisableControlAction(0, c, true) end end
            if data.disable.combat then
                DisablePlayerFiring(PlayerId(), true)
                for _, c in ipairs(COMBAT_CONTROLS) do DisableControlAction(0, c, true) end
            end
            local left = math.ceil((endsAt - GetGameTimer()) / 1000)
            drawLabel(("%s (%ds)%s"):format(data.label, left, data.canCancel and "  ~c~[X]" or ""))
            if cancelled or (data.canCancel and IsControlJustPressed(0, KEY_CANCEL)) or IsEntityDead(ped) then
                done = false
                break
            end
        end
        if anim then
            if anim.dict then StopAnimTask(ped, anim.dict, anim.clip, 1.0) else ClearPedTasks(ped) end
        end
        return done
    end,
})

exports("progress", function(data)
    data = Progress_clean(data)
    if not data then return false end
    local ok, done = Integrations.call("progress", "run", data)
    return ok and done == true
end)

-- Ends a running bar from outside (the player walked away …); a provider without it lets the bar run.
exports("cancelProgress", function()
    Integrations.call("progress", "cancel")
end)
