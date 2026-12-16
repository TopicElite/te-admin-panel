-- Prop editor: attach a prop to a bone of the ped, align it live, copy the values. Right `devlaser`.

propEditorActive = false

local peObj          = nil
local peModel        = ''
local peBones        = {}      -- Config.PropBones filtered for the current ped
local peBoneIdx      = 1
local peMode         = 'pos'   -- 'pos' | 'rot'
local peInput        = false   -- NUI focus on: key control paused
local peAttachedPed  = nil
local peModeFrame    = -1      -- guard against firing twice in the same frame
local peNextPush     = 0
local peHold         = {}      -- [control] = time of the next auto repeat
local peStepIdx      = { pos = 3, rot = 3 }
local peVals         = { x = 0.0, y = 0.0, z = 0.0, rx = 0.0, ry = 0.0, rz = 0.0 }

local PE_PUSH_MS     = 100     -- 10 Hz are enough for the display
local PE_HOLD_DELAY  = 250     -- ms until auto repeat starts
local PE_HOLD_RATE   = 40      -- ms zwischen zwei Wiederholungen

-- Controls the editor takes over.
-- ⚠️ 30 (INPUT_MOVE_LR) and 31 (INPUT_MOVE_UD) MUST be disabled too: the game moves the ped by these two axes, not by
-- the single keys 32-35. Without them the editor sees the keys, but the ped walks off anyway (in noclip it does not
-- show, the ped is frozen there).
local PE_CONTROLS = { 30, 31, 32, 33, 34, 35, 44, 38, 22, 21, 19, 14, 15, 24, 25 }


local function peRound(v)
    return math.floor(v * 10000 + (v >= 0 and 0.5 or -0.5)) / 10000
end

local function peClampPos(v)
    local lim = (Config.PropEditorLimits and Config.PropEditorLimits.pos) or 5.0
    if v >  lim then return  lim end
    if v < -lim then return -lim end
    return v
end

local function peWrapRot(v)
    v = (v + 180.0) % 360.0
    if v < 0 then v = v + 360.0 end
    return v - 180.0
end

local function peSteps()
    local s = Config.PropEditorSteps or {}
    return s[peMode] or { 0.001, 0.005, 0.01, 0.05, 0.1 }
end

local function peStep()
    local list = peSteps()
    return list[peStepIdx[peMode]] or list[1]
end

local function peBone()
    return peBones[peBoneIdx] or { id = 0, name = 'SKEL_ROOT' }
end

-- The bone list checked once against the current ped: a tag the ped does not know gives -1 and would park the prop
-- silently at the ped's origin.
local function peBuildBones()
    local ped = PlayerPedId()
    peBones = {}
    for _, b in ipairs(Config.PropBones or {}) do
        if b.id == 0 or GetPedBoneIndex(ped, b.id) ~= -1 then
            peBones[#peBones + 1] = b
        end
    end
    if #peBones == 0 then
        peBones[1] = { id = 0, name = 'SKEL_ROOT' }
    end
    if peBoneIdx > #peBones then peBoneIdx = 1 end
end

-- The one attach signature. The copied snippet MUST carry the same flags, rotationOrder = 1 above all: the same
-- rx/ry/rz looks different with another order, and the snippet would sit elsewhere than the preview.
local function peApply()
    if not (peObj and DoesEntityExist(peObj)) then return end
    local ped = PlayerPedId()
    AttachEntityToEntity(peObj, ped, GetPedBoneIndex(ped, peBone().id),
        peVals.x, peVals.y, peVals.z, peVals.rx, peVals.ry, peVals.rz,
        true, true, false, true, 1, true)
    peAttachedPed = ped
end

local function peSnippet(full)
    local b = peBone()
    if full then
        return string.format(
            "-- %s @ %s (%d)\nAttachEntityToEntity(obj, ped, GetPedBoneIndex(ped, %d), %.4f, %.4f, %.4f, %.2f, %.2f, %.2f, true, true, false, true, 1, true)",
            peModel, b.name, b.id, b.id,
            peVals.x, peVals.y, peVals.z, peVals.rx, peVals.ry, peVals.rz)
    end
    return string.format(
        "{ model = '%s', bone = %d, --[[ %s ]] pos = vector3(%.4f, %.4f, %.4f), rot = vector3(%.2f, %.2f, %.2f) },",
        peModel, b.id, b.name,
        peVals.x, peVals.y, peVals.z, peVals.rx, peVals.ry, peVals.rz)
end

local function boneLabel(bone)
    return T('propeditor.bone.' .. bone.name)
end

local function pePush()
    local b = peBone()
    local boneList = {}
    for i, bone in ipairs(peBones) do
        boneList[i] = { id = bone.id, name = bone.name, label = boneLabel(bone) }
    end
    SendNUIMessage({
        action = 'propEditorData',
        data = {
            model       = peModel,
            bone        = b.id,
            boneName    = b.name,
            boneLabel   = boneLabel(b),
            boneIndex   = peBoneIdx,
            bones       = boneList,
            mode        = peMode,
            step        = peStep(),
            steps       = peSteps(),
            stepIndex   = peStepIdx[peMode],
            inputMode   = peInput,
            x           = peVals.x,  y  = peVals.y,  z  = peVals.z,
            rx          = peVals.rx, ry = peVals.ry, rz = peVals.rz,
            snippet     = peSnippet(false),
            snippetFull = peSnippet(true),
        },
    })
end

local function peDeleteObj()
    if peObj and DoesEntityExist(peObj) then
        DetachEntity(peObj, true, true)
        SetEntityAsMissionEntity(peObj, true, true)
        DeleteEntity(peObj)
    end
    peObj = nil
end

-- start and stop

-- also called on character change (client/menu/events.lua) and by the loop itself
function stopPropEditor()
    propEditorActive = false
    if peInput then
        peInput = false
        SetNuiFocus(false, false)
    end
    peDeleteObj()
    peAttachedPed = nil
    peHold = {}
    SendNUIMessage({ action = 'propEditorState', active = false })
    if quickMenuOpen then sendQmUpdate() end
end

local function peLoadModel(model)
    model = tostring(model or ''):gsub('^%s+', ''):gsub('%s+$', '')
    if model == '' then
        SendNUIMessage({ action = 'actionError', message = T('propeditor.no_model') })
        return false
    end
    local hash    = tonumber(model) or GetHashKey(model)
    local inCd    = IsModelInCdimage(hash)
    local isValid = IsModelValid(hash)
    logger.info("[PropEditor] model %s (hash %s): inCdimage=%s valid=%s",
        model, tostring(hash), tostring(inCd), tostring(isValid))

    -- Only a quick refusal, NOT the safety net: streamed custom props often give false for IsModelInCdimage although
    -- they load (it only knows the original game archives), so only both saying no refuses. The real guard against
    -- CreateObject with an invalid hash is HasModelLoaded below.
    if not inCd and not isValid then
        SendNUIMessage({ action = 'actionError', message = T('propeditor.unknown_model', { model = model }) })
        return false
    end
    -- pcall: some ox_lib versions throw on timeout instead of returning nil. The proof is HasModelLoaded anyway, so
    -- no unloaded hash reaches CreateObject.
    local ok, err = pcall(lib.requestModel, hash, 5000)
    if not ok then
        logger.warn("[PropEditor] requestModel failed: %s", tostring(err))
    end
    if not HasModelLoaded(hash) then
        SendNUIMessage({ action = 'actionError',
            message = T('propeditor.model_not_loaded', { model = model }) })
        return false
    end

    peDeleteObj()
    local c = GetEntityCoords(PlayerPedId())
    -- isNetwork = false: a preview only. Other players do not see the prop, and a client crash leaves no networked
    -- object in the world.
    peObj = CreateObject(hash, c.x, c.y, c.z, false, false, false)
    SetModelAsNoLongerNeeded(hash)
    if not (peObj and DoesEntityExist(peObj)) then
        SendNUIMessage({ action = 'actionError', message = T('propeditor.create_failed') })
        return false
    end
    SetEntityCollision(peObj, false, false)
    peModel = model
    peApply()
    logger.info("[PropEditor] prop created: %s (entity %s)", model, tostring(peObj))
    return true
end

-- key input

local function peNudge(control, axis, sign)
    local now  = GetGameTimer()
    local fire = false
    if IsDisabledControlJustPressed(0, control) then
        fire = true
        peHold[control] = now + PE_HOLD_DELAY
    elseif IsDisabledControlPressed(0, control) then
        if peHold[control] and now >= peHold[control] then
            fire = true
            peHold[control] = now + PE_HOLD_RATE
        end
    else
        peHold[control] = nil
    end
    if not fire then return end

    local step = peStep()
    if GetDisabledControlNormal(0, 21) > 0.5 then step = step * 10.0 end
    if GetDisabledControlNormal(0, 19) > 0.5 then step = step * 0.1  end

    local key = (peMode == 'pos') and axis or ('r' .. axis)
    local v   = peVals[key] + step * sign
    peVals[key] = peRound((peMode == 'pos') and peClampPos(v) or peWrapRot(v))
    peApply()
end

-- loop

local function peStart(model)
    peBuildBones()
    if not peLoadModel(model) then return end

    propEditorActive = true
    peInput = false
    peHold  = {}
    if panelOpen     then closePanel()     end
    if quickMenuOpen then closeQuickMenu() end
    TriggerEvent('te_staff:stopSpectate')
    SendNUIMessage({ action = 'propEditorState', active = true })
    pePush()

    Citizen.CreateThread(function()
        while propEditorActive do
            -- noclip hides and freezes the ped, the prop would hang on an invisible shell: end cleanly instead
            if noclipEnabled then
                SendNUIMessage({ action = 'actionError', message = T('propeditor.ended_noclip') })
                stopPropEditor()
                break
            end
            if not (peObj and DoesEntityExist(peObj)) then
                stopPropEditor()
                break
            end

            -- death, respawn and giveped swap the ped handle; without attaching again the prop would stay on the old shell
            local ped = PlayerPedId()
            if ped ~= peAttachedPed then
                peBuildBones()
                peApply()
            end

            if not peInput and not panelOpen and not quickMenuOpen then
                for _, c in ipairs(PE_CONTROLS) do DisableControlAction(0, c, true) end

                local cf = GetFrameCount()
                if cf ~= peModeFrame and IsDisabledControlJustPressed(0, 22) then
                    peModeFrame = cf
                    peMode = (peMode == 'pos') and 'rot' or 'pos'
                end

                local steps = peSteps()
                if IsDisabledControlJustPressed(0, 15) then
                    peStepIdx[peMode] = math.min(#steps, peStepIdx[peMode] + 1)
                elseif IsDisabledControlJustPressed(0, 14) then
                    peStepIdx[peMode] = math.max(1, peStepIdx[peMode] - 1)
                end

                peNudge(32, 'x',  1)
                peNudge(33, 'x', -1)
                peNudge(34, 'y', -1)
                peNudge(35, 'y',  1)
                peNudge(44, 'z',  1)
                peNudge(38, 'z', -1)
            end

            if GetGameTimer() >= peNextPush then
                peNextPush = GetGameTimer() + PE_PUSH_MS
                pePush()
            end
            Citizen.Wait(0)
        end
    end)
end

-- from the server, the only way in

RegisterNetEvent('te_staff:doPropEditor', function(active, model)
    if active then
        if propEditorActive then
            -- editor running, new model
            if peLoadModel(model) then pePush() end
            return
        end
        peStart(model)
    else
        if propEditorActive then stopPropEditor() end
    end
end)

-- NUI callbacks

RegisterNUICallback('propEditorSet', function(data, cb)
    cb({})
    if not propEditorActive then return end
    for _, k in ipairs({ 'x', 'y', 'z' }) do
        local v = tonumber(data[k])
        if v then peVals[k] = peRound(peClampPos(v)) end
    end
    for _, k in ipairs({ 'rx', 'ry', 'rz' }) do
        local v = tonumber(data[k])
        if v then peVals[k] = peRound(peWrapRot(v)) end
    end
    peApply()
    pePush()
end)

RegisterNUICallback('propEditorBone', function(data, cb)
    cb({})
    if not propEditorActive then return end
    local idx = tonumber(data.index)
    if idx and peBones[idx] then
        peBoneIdx = idx
        peApply()
        pePush()
    end
end)

RegisterNUICallback('propEditorStep', function(data, cb)
    cb({})
    if not propEditorActive then return end
    local mode = (data.mode == 'rot') and 'rot' or 'pos'
    local idx  = tonumber(data.index)
    local list = (Config.PropEditorSteps or {})[mode] or {}
    if idx and list[idx] then
        peStepIdx[mode] = idx
        pePush()
    end
end)

RegisterNUICallback('propEditorMode', function(data, cb)
    cb({})
    if not propEditorActive then return end
    peMode = (data.mode == 'rot') and 'rot' or 'pos'
    pePush()
end)

RegisterNUICallback('propEditorModel', function(data, cb)
    cb({})
    if not propEditorActive then return end
    if peLoadModel(data.model) then pePush() end
end)

RegisterNUICallback('propEditorCopy', function(data, cb)
    cb({})
    if not propEditorActive then return end
    SendNUIMessage({ action = 'copyToClipboard', text = peSnippet(data.full == true), label = T('propeditor.copied') })
end)

RegisterNUICallback('propEditorReset', function(data, cb)
    cb({})
    if not propEditorActive then return end
    peVals = { x = 0.0, y = 0.0, z = 0.0, rx = 0.0, ry = 0.0, rz = 0.0 }
    peApply()
    pePush()
end)

-- Leaving the input mode MUST come from the NUI: with SetNuiFocus on, no key reaches the game, a key mapping would do
-- nothing.
RegisterNUICallback('propEditorFocus', function(data, cb)
    cb({})
    if not propEditorActive then return end
    peInput = data.active == true
    SetNuiFocus(peInput, peInput)
    peHold = {}
    pePush()
end)

RegisterNUICallback('propEditorStop', function(data, cb)
    cb({})
    if propEditorActive then
        TriggerServerEvent('te_staff:action', cachedToken, 'propeditor', nil, { active = false })
        stopPropEditor()
    end
end)

-- keys (only with the editor running)

TE.keybind('te_pe_bone_next', { description = T('keys.pe_bone_next'), key = 'PRIOR', press = function()
    if not propEditorActive or peInput then return end
    peBoneIdx = peBoneIdx + 1
    if peBoneIdx > #peBones then peBoneIdx = 1 end
    peApply()
    pePush()
end })

TE.keybind('te_pe_bone_prev', { description = T('keys.pe_bone_prev'), key = 'NEXT', press = function()
    if not propEditorActive or peInput then return end
    peBoneIdx = peBoneIdx - 1
    if peBoneIdx < 1 then peBoneIdx = #peBones end
    peApply()
    pePush()
end })

TE.keybind('te_pe_copy', { description = T('keys.pe_copy'), key = 'INSERT', press = function()
    if not propEditorActive or peInput then return end
    SendNUIMessage({ action = 'copyToClipboard', text = peSnippet(false), label = T('propeditor.copied') })
end })

TE.keybind('te_pe_focus', { description = T('keys.pe_focus'), key = 'HOME', press = function()
    if not propEditorActive or peInput then return end
    peInput = true
    SetNuiFocus(true, true)
    peHold = {}
    pePush()
end })

TE.keybind('te_pe_reset', { description = T('keys.pe_reset'), key = 'DELETE', press = function()
    if not propEditorActive or peInput then return end
    peVals = { x = 0.0, y = 0.0, z = 0.0, rx = 0.0, ry = 0.0, rz = 0.0 }
    peApply()
    pePush()
end })

TE.keybind('te_pe_stop', { description = T('keys.pe_stop'), key = 'END', press = function()
    if not propEditorActive then return end
    TriggerServerEvent('te_staff:action', cachedToken, 'propeditor', nil, { active = false })
    stopPropEditor()
end })

-- cleanup

AddEventHandler('onResourceStop', function(resource)
    if resource ~= GetCurrentResourceName() then return end
    if propEditorActive then stopPropEditor() end
end)

-- diagnosis (console command te_pe_debug)

Locale.command('te_pe_debug', function()
    local ped = PlayerPedId()
    logger.info("[PropEditor] active=%s input=%s object=%s model=%s",
        tostring(propEditorActive), tostring(peInput), tostring(peObj), tostring(peModel))
    logger.info("[PropEditor] Config.PropBones=%d filtered=%d token=%s",
        #(Config.PropBones or {}), #peBones, tostring(cachedToken ~= nil))
    logger.info("[PropEditor] right devlaser (cachedPermissions)=%s",
        tostring(cachedPermissions ~= nil and cachedPermissions['devlaser'] == true))
    logger.info("[PropEditor] bone test IK_R_Hand(28422) -> index %s",
        tostring(GetPedBoneIndex(ped, 28422)))
end)
