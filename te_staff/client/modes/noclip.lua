-- Noclip: a free camera the admin's ped (or vehicle) follows invisibly. Switched on only by the server
-- (te_staff:doNoclip), which hides the admin for everyone else too; noclipEnabled lives in client/core/state.lua.

lastPosBeforeNoclip  = nil   -- the quick menu's teleport "back"
noclipDefaultSpeed   = 1.0   -- set by the menu settings (noclipSettings)

local noclipCam             = nil
local noclipCurrentPos      = nil
local noclipVehicle         = nil
local noclipSpeedMulti      = noclipDefaultSpeed
local speedChangeFrame      = -1
local noclipHeading         = 0.0
-- farther away than this from where the loop put it: another resource teleported the admin (m)
local FOREIGN_JUMP          = 25.0

local function clamp(x, lo, hi)
    return x < lo and lo or (x > hi and hi or x)
end

local function disableRagdollWhileFalling()
    Citizen.CreateThread(function()
        local ped    = PlayerPedId()
        local height = GetEntityHeightAboveGround(ped)
        if not height or height < 4.0 then return end
        setStaffInvincible('landing', true)
        SetPlayerFallDistance(PlayerId(), 9000.0)
        local downForce = clamp(1.64 * height + 3.57, 10.0, 250.0)
        ApplyForceToEntity(ped, 3, vector3(0.0, 0.0, -downForce), vector3(0.0, 0.0, 0.0), 0, true, true, true, false, true)
        local elapsed = 0
        while not IsPedFalling(ped) do
            if elapsed > 1000 then
                setStaffInvincible('landing', false)
                SetPlayerFallDistance(PlayerId(), -1)
                return
            end
            elapsed = elapsed + 25
            Citizen.Wait(25)
        end
        repeat Citizen.Wait(50) until not IsPedFalling(ped)
        Citizen.Wait(500)
        setStaffInvincible('landing', false)
        SetPlayerFallDistance(PlayerId(), -1)
    end)
end

--- Position of the camera; the player ID tags measure distances from it in noclip.
function getNoclipPos()
    return noclipCurrentPos
end

function stopNoclip()
    noclipEnabled = false
    local ped = PlayerPedId()

    if noclipCam then
        RenderScriptCams(false, false, 0, true, true)
        DestroyCam(noclipCam, false)
        noclipCam = nil
    end

    if noclipVehicle and DoesEntityExist(noclipVehicle) then
        local coords = noclipCurrentPos or GetEntityCoords(noclipVehicle)
        SetEntityCollision(noclipVehicle, true, true)
        NetworkSetEntityInvisibleToNetwork(noclipVehicle, false)
        SetEntityCoords(noclipVehicle, coords.x, coords.y, coords.z, false, false, false, false)
        SetVehicleOnGroundProperly(noclipVehicle)
        SetEntityVisible(noclipVehicle, true)
        SetEntityAlpha(noclipVehicle, 125)
        local veh = noclipVehicle
        Citizen.CreateThread(function()
            Citizen.Wait(2000)
            if DoesEntityExist(veh) then
                ResetEntityAlpha(veh)
                SetVehicleCanBreak(veh, true)
                SetVehicleWheelsCanBreak(veh, true)
                SetEntityAsNoLongerNeeded(veh)
            end
        end)
        SetEntityVisible(ped, true)
        setStaffInvincible('noclip', false)
    else
        SetEntityVisible(ped, true, 0)
        FreezeEntityPosition(ped, false)
        if noclipCurrentPos then
            SetEntityCoords(ped, noclipCurrentPos.x, noclipCurrentPos.y, noclipCurrentPos.z, false, false, false, false)
            SetEntityHeading(ped, noclipHeading)
            SetGameplayCamRelativeHeading(0.0)
            disableRagdollWhileFalling()
        end
        -- only AFTER disableRagdollWhileFalling: the landing takes over the protection, otherwise there would be a
        -- moment without it
        setStaffInvincible('noclip', false)
    end

    noclipVehicle    = nil
    noclipCurrentPos = nil
    noclipSpeedMulti = noclipDefaultSpeed
end

local function startNoclip()
    noclipEnabled    = true
    noclipSpeedMulti = noclipDefaultSpeed
    local ped      = PlayerPedId()
    local startPos = GetEntityCoords(ped)
    lastPosBeforeNoclip = startPos

    local veh = GetVehiclePedIsIn(ped, false)
    if veh ~= 0 then
        noclipVehicle         = veh
        SetEntityAsMissionEntity(veh, true, true)
        NetworkSetEntityInvisibleToNetwork(veh, true)
        SetEntityCollision(veh, false, false)
        SetVehicleCanBreak(veh, false)
        SetVehicleWheelsCanBreak(veh, false)
        SetEntityVisible(veh, false)
        SetEntityVisible(ped, false)
    else
        noclipVehicle = nil
        FreezeEntityPosition(ped, true)
        SetEntityVisible(ped, false, 0)
    end
    setStaffInvincible('noclip', true)

    local camPos     = GetGameplayCamCoord()
    local initRot    = GetGameplayCamRot(2)
    local camPitch   = initRot.x
    local camHeading = initRot.z
    noclipCurrentPos = vector3(camPos.x, camPos.y, camPos.z)

    noclipCam = CreateCam('DEFAULT_SCRIPTED_CAMERA', true)
    SetCamCoord(noclipCam, camPos.x, camPos.y, camPos.z)
    SetCamRot(noclipCam, camPitch, 0.0, camHeading, 2)
    SetCamFov(noclipCam, GetGameplayCamFov())
    RenderScriptCams(true, false, 0, true, true)

    Citizen.CreateThread(function()
        local wasVehicleNoclip = (noclipVehicle ~= nil)
        local lastPos          = noclipCurrentPos
        while noclipEnabled do
            local cf = GetFrameCount()
            DisableControlAction(0, 14, true)
            DisableControlAction(0, 15, true)
            if cf ~= speedChangeFrame then
                if IsDisabledControlJustPressed(0, 14) then
                    speedChangeFrame = cf
                    noclipSpeedMulti = clamp(noclipSpeedMulti - 0.25, 0.25, 10.0)
                    SendNUIMessage({ action = 'noclipSpeed', speed = noclipSpeedMulti })
                elseif IsDisabledControlJustPressed(0, 15) then
                    speedChangeFrame = cf
                    noclipSpeedMulti = clamp(noclipSpeedMulti + 0.25, 0.25, 10.0)
                    SendNUIMessage({ action = 'noclipSpeed', speed = noclipSpeedMulti })
                end
            end

            local fast  = GetDisabledControlNormal(0, 21) > 0.5 and 6.0 or 1.0
            local slow  = GetDisabledControlNormal(0, 19) > 0.5 and 6.0 or 1.0
            local speed = 0.85 * noclipSpeedMulti * fast / slow * (GetFrameTime() * 60)

            local lookX = GetDisabledControlNormal(0, 1)
            local lookY = GetDisabledControlNormal(0, 2)
            camHeading = camHeading - lookX * 5.0
            camPitch   = clamp(camPitch - lookY * 5.0, -89.0, 89.0)
            noclipHeading = camHeading

            local yaw   = math.rad(camHeading)
            local pitch = math.rad(camPitch)
            local fwd   = vector3(-math.sin(yaw) * math.cos(pitch), math.cos(yaw) * math.cos(pitch), math.sin(pitch))
            local right = vector3(math.cos(yaw), math.sin(yaw), 0.0)

            local moveY    = GetDisabledControlNormal(0, 31)
            local moveX    = GetDisabledControlNormal(0, 30)
            local moveUp   = GetDisabledControlNormal(0, 152)
            local moveDown = GetDisabledControlNormal(0, 153)

            -- a teleport of another resource (te_jobs "Go to") counts instead of being undone in the next frame
            local moved = (wasVehicleNoclip and DoesEntityExist(noclipVehicle)) and noclipVehicle or PlayerPedId()
            local actual = GetEntityCoords(moved)
            if #(actual - noclipCurrentPos) > FOREIGN_JUMP then noclipCurrentPos = actual end

            noclipCurrentPos = noclipCurrentPos
                + fwd                    * (-moveY * speed)
                + right                  * ( moveX * speed)
                + vector3(0.0, 0.0, 1.0) * ((moveUp - moveDown) * speed)

            SetCamCoord(noclipCam, noclipCurrentPos.x, noclipCurrentPos.y, noclipCurrentPos.z)
            SetCamRot(noclipCam, camPitch, 0.0, camHeading, 2)

            -- Invisible every frame: a skin reload, revive or ped change (new PlayerPedId) resets it silently. For the
            -- other clients the server's broadcast (setAdminInvisible) hides the admin as well.
            local ped = PlayerPedId() -- luacheck: ignore 431 (the current ped on purpose, not the one at the start)
            if IsEntityVisible(ped) then SetEntityVisible(ped, false, false) end

            if wasVehicleNoclip and noclipVehicle and DoesEntityExist(noclipVehicle) then
                if IsEntityVisible(noclipVehicle) then SetEntityVisible(noclipVehicle, false, false) end
                SetEntityCoords(noclipVehicle, noclipCurrentPos.x, noclipCurrentPos.y, noclipCurrentPos.z, false, false, false, false)
                SetEntityVelocity(noclipVehicle, 0.0, 0.0, 0.0)
            else
                SetEntityCoords(ped, noclipCurrentPos.x, noclipCurrentPos.y, noclipCurrentPos.z, false, false, false, false)
            end

            lastPos = noclipCurrentPos
            Citizen.Wait(0)
        end
        -- only the ped mode moves the ped; with a vehicle stopNoclip() places the vehicle
        if lastPos and not wasVehicleNoclip then
            SetEntityCoords(PlayerPedId(), lastPos.x, lastPos.y, lastPos.z, false, false, false, false)
        end
    end)
end

--- Teleport while in noclip: camera, ped and vehicle together.
function noclipTeleport(x, y, z)
    if not noclipEnabled then return false end
    SetEntityCoords(PlayerPedId(), x, y, z, false, false, false, false)
    if noclipCam then
        SetCamCoord(noclipCam, x, y, z)
        noclipCurrentPos = vector3(x, y, z)
    end
    if noclipVehicle and DoesEntityExist(noclipVehicle) then
        SetEntityCoords(noclipVehicle, x, y, z, false, false, false, false)
    end
    return true
end

--- Noclip off: at once locally, the server always takes the off (server/menu/actions.lua, before every check).
function leaveNoclip()
    noclipEnabled = false
    stopNoclip()
    SendNUIMessage({ action = 'noclipState', active = false })
    TriggerServerEvent('te_staff:action', cachedToken, 'noclip', nil, { active = false })
end

Locale.command('te_noclip_toggle', { keymap = { description = T('keys.noclip'), key = '' } }, function()
    if not cachedToken then return end
    if panelOpen then return end
    if not noclipEnabled then
        if isDutyBlocked() then
            SendNUIMessage({ action = 'actionError', message = T('qm.duty_required') })
            return
        end
        -- On only with te_staff:doNoclip from the server: only then the server hides the admin for everyone. Started
        -- locally beforehand, a refused noclip (right, rate limit) would stay with only the own visibility flag,
        -- that is "sometimes visible".
        TriggerServerEvent('te_staff:action', cachedToken, 'noclip', nil, { active = true })
        return
    end
    leaveNoclip()
end)

-- Leaving noclip has its own key (Backspace, the same as leaving spectate), named in the key help: the toggle
-- above has no default key, and without one there was no way out but the quick menu.
TE.keybind('te_noclip_exit', { description = T('keys.noclip_exit'), key = 'BACK', press = function()
    if not noclipEnabled or not cachedToken or panelOpen or quickMenuOpen then return end
    leaveNoclip()
end })

RegisterNetEvent('te_staff:doNoclip', function(active)
    if active == noclipEnabled then
        SendNUIMessage({ action = 'noclipState', active = active })
        if quickMenuOpen then sendQmUpdate() end
        return
    end
    noclipEnabled = active
    if active then startNoclip() else stopNoclip() end
    SendNUIMessage({ action = 'noclipState', active = active })
    if quickMenuOpen then sendQmUpdate() end
end)

AddEventHandler('onResourceStop', function(resourceName)
    if resourceName ~= GetCurrentResourceName() then return end
    if noclipEnabled then stopNoclip() end
end)
