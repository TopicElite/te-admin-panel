-- Events from the server for the menu: opening, player list, feedback, announcements, character logout.

-- answer to requestOpen: opens the menu or the quick menu
RegisterNetEvent('te_staff:openPanel', function(data)
    cachedToken       = data.token
    cachedPermissions = data.permissions or {}
    cachedRank        = data.rank
    -- team chat list of the server (setting teamChats); the quick menu passes it on when it opens the full panel
    cachedTeamChats   = data.teamChats

    local mode = pendingOpenMode
    pendingOpenMode = nil

    if mode == 'quickmenu' then
        openQuickMenu(data)
        return
    end

    panelOpen = true
    qmPlayers = data.players or {}
    local perms = data.permissions or {}
    SendNUIMessage({
        action      = 'openPanel',
        token       = data.token,
        rank        = data.rank,
        groupName   = data.groupName,
        groupColor  = data.groupColor,
        permissions = data.permissions,
        players     = data.players,
        features    = PanelFeatures(),
        locale      = Locale.current(),
        teamChats   = cachedTeamChats,
        -- the design travels in the permission map (te_bridge, server/panel/)
        design      = {
            theme   = perms['_designTheme']   or 'pure_black',
            corners = perms['_designCorners'] or 'sharp',
            accent  = perms['_designAccent']  or 'crimson',
        },
    })
    SetNuiFocus(true, true)
end)

-- design change pushed from the web panel
RegisterNetEvent('te_staff:applyDesign', function(design)
    if not design then return end
    SendNUIMessage({
        action  = 'applyDesign',
        theme   = design.theme,
        corners = design.corners,
        accent  = design.accent,
    })
end)

RegisterNetEvent('te_staff:openDenied', function(reason)
    SendNUIMessage({
        action  = 'actionError',
        message = reason or T('menu.no_access'),
    })
end)

-- player list live (menu and quick menu)

RegisterNetEvent('te_staff:playerJoined', function(playerData)
    if panelOpen then
        SendNUIMessage({ action = 'playerJoined', player = playerData })
    end
    TriggerEvent('te_qm:playerJoined', playerData)
end)

RegisterNetEvent('te_staff:playerLeft', function(playerId)
    if panelOpen then
        SendNUIMessage({ action = 'playerLeft', playerId = playerId })
    end
    TriggerEvent('te_qm:playerLeft', playerId)
end)

-- feedback of actions

RegisterNetEvent('te_staff:actionSuccess', function(action, message)
    SendNUIMessage({ action = 'actionSuccess', actionType = action, message = message })
end)

RegisterNetEvent('te_staff:actionError', function(action, message)
    SendNUIMessage({ action = 'actionError', actionType = action, message = message })
end)

-- Server-wide announcement through te_bridge (area announce): a HUD script shows it large; without one it becomes a
-- message of the area notify.

RegisterNetEvent('te_staff:announcement', function(adminName, message, durationMs, title)
    if type(message) ~= 'string' or message == '' then return end
    exports.te_bridge:announce({ title = title or T('menu.announcement'), text = message, duration = tonumber(durationMs) or 20000 })
end)

-- character change: every admin state off

RegisterNetEvent('te_staff:onCharLogout', function()
    -- first drop every invincibility reason (the medical script's godmode too); the mode threads call
    -- setStaffInvincible(…, false) themselves when they end, a no-op then
    clearStaffInvincible()
    trollResetAll()
    if godmodeActive then
        godmodeActive = false
        SendNUIMessage({ action = 'godmodeState', active = false })
        setModeHud('godmode', false)
    end
    if noclipEnabled then
        stopNoclip()
        SendNUIMessage({ action = 'noclipState', active = false })
    end
    if superJumpActive then
        superJumpActive = false
        SendNUIMessage({ action = 'superJumpState', active = false })
        setModeHud('superjump', false)
    end
    if invisibleActive then
        invisibleActive = false
        ResetEntityAlpha(PlayerPedId())
        SendNUIMessage({ action = 'invisibleState', active = false })
    end
    if playerIdsActive then
        playerIdsActive = false
        SendNUIMessage({ action = 'playerIdsToggled', active = false })
    end
    -- otherwise the preview prop would stay attached to the old character
    if propEditorActive then
        stopPropEditor()
    end
    TriggerEvent('te_staff:dutyReset')
    TriggerEvent('te_staff:stopSpectate')
    cachedToken       = nil
    cachedPermissions = {}
    cachedRank        = nil
    resetQmAuthData()
    if panelOpen then
        panelOpen = false
        SendNUIMessage({ action = 'closePanel' })
        SetNuiFocus(false, false)
    end
    if quickMenuOpen then
        quickMenuOpen = false
        SendNUIMessage({ action = 'closeQuickMenu' })
        SetNuiFocus(false, false)
    end
    logger.info("[Logout] admin states reset on character change")
end)

-- messages to one player (private message, relog, sanction notice), 20 s unless given
RegisterNetEvent('te_staff:showNotification', function(title, message, notifType, durationMs)
    if type(message) ~= 'string' then return end
    hudNotify(title or 'TE', message, notifType, tonumber(durationMs) or 20000)
end)

RegisterNetEvent('te_staff:showSanctionPresenter', function(data)
    SendNUIMessage({
        action    = 'showSanctionPresenter',
        type      = data.type or 'warn',
        reason    = data.reason or '',
        adminName = data.adminName or 'Admin',
    })
end)
