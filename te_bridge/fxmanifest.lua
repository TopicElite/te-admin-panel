fx_version 'cerulean'
game 'gta5'
lua54 'yes'

name 'te_bridge'
description 'te_bridge - connection to the TE Admin Panel and framework-neutral API (ESX, QBCore, Qbox)'
author 'TopicElite'
version '1.2.0-rc.1'

-- Not server_only: the clients need the generated item file, the settings and the integrations.
-- They never get the server scripts; secrets are convars, never settings.
files {
    'generated/*.lua',
    'config/*.lua',
    -- loaded into other resources: shared_script '@te_bridge/imports/lib.lua'
    'imports/*.lua',
    -- logo of the UI theme, referenced by file name (Config.ui.logo or the panel): nui://te_bridge/ui/logo/<name>
    'ui/logo/*',
    -- texts te_bridge shows in game itself (key prompt of the area target)
    'locales/*.json',
    -- admin hub of the area admin (command teadmin); te-ui/ is a copy made by scripts/sync-te-ui.sh
    'hub/index.html',
    'hub/hub.css',
    'hub/hub-model.js',
    'hub/hub.js',
    'hub/te-ui/*.css',
    'hub/te-ui/*.js',
    'hub/te-ui/fonts/*.woff2',
}

ui_page 'hub/index.html'

-- Integrations load on both sides, so the server knows every area; a provider only runs on its side.
shared_scripts {
    'shared/version.lua',
    'shared/framework_object.lua',
    'shared/config.lua',
    -- UI theme: defaults, validation, merge (server/panel/uitheme.lua publishes it)
    'shared/uitheme.lua',
    'shared/secrets.lua',
    'integrations/registry.lua',
    -- the area inventory uses both when it loads
    'integrations/areas/inventory/slots.lua',
    'integrations/areas/inventory/qb.lua',
    'integrations/areas/*.lua',
    -- voice providers after voice.lua (VoiceKit)
    'integrations/areas/voice/*.lua',
    'custom/*.lua',
}

dependency 'oxmysql'

client_scripts {
    'client/player.lua',
    'client/cache.lua',
    'client/commands.lua',
    'client/chatsuggestions.lua',
    'client/commandhelp.lua',
    -- TE.nui for the hub (the same helper the other resources load)
    'imports/lib.lua',
    'client/admin.lua',
    -- last: tells the server that te_bridge runs here (restart of te_bridge, server/status/dependents.lua)
    'client/started.lua',
}

server_scripts {
    -- TE.command for the console command te_bridge (the same helper the other resources load)
    'imports/lib.lua',
    'server/core/log.lua',
    'server/core/convars.lua',
    'server/core/crypto.lua',
    'server/core/http.lua',
    'server/core/discordlog.lua',
    'server/core/database.lua',
    'server/core/schema.lua',
    'server/core/actions.lua',
    'server/core/configchannel.lua',
    'server/core/panelanswer.lua',
    'server/core/eventqueue.lua',
    'server/framework/characterid.lua',
    'server/framework/jobremap.lua',
    'server/framework/init.lua',
    'server/framework/esx.lua',
    'server/framework/qb.lua',
    'server/framework/qbox.lua',
    'server/items/luadata.lua',
    'server/items/oxfiles.lua',
    'server/items/registry.lua',
    'server/items/resources.lua',
    -- addOwnedVehicle fills in the look of a new vehicle
    'imports/vehiclelook.lua',
    'server/api/players.lua',
    'server/api/vehicles.lua',
    'server/api/inventory.lua',
    'server/api/clientstate.lua',
    'server/api/external.lua',
    'server/api/replay.lua',
    'server/api/commands.lua',
    'server/api/commandhelp.lua',
    'server/api/admin.lua',
    'server/status/integrations.lua',
    'server/status/running.lua',
    'server/status/dependents.lua',
    'server/status/updates.lua',
    'server/panel/request.lua',
    'server/panel/teamlog.lua',
    'server/panel/players.lua',
    'server/panel/permissions.lua',
    'server/panel/security.lua',
    'server/panel/activity.lua',
    'server/panel/report.lua',
    'server/panel/server.lua',
    'server/panel/uitheme.lua',
    'server/routes/params.lua',
    'server/routes/bridge.lua',
    'server/routes/scripts.lua',
    'server/routes/stash.lua',
    'server/routes/players.lua',
    'server/routes/staff.lua',
    'server/routes/apps.lua',
}

-- files a one-click update in the panel never overwrites (docs/bridge-api.md#update-keep): what the panel generates.
-- custom/ (the operator's providers) is a fixed rule of the panel, because custom/README.lua is shipped and updated.
te_update_keep { 'generated/**' }
