fx_version 'cerulean'
game 'gta5'
lua54 'yes'

name 'te_bridge'
description 'te_bridge - connection to the TE Admin Panel and framework-neutral API (ESX, QBCore, Qbox)'
author 'TopicElite'
version '1.1.0-SNAPSHOT'

-- Not server_only: the clients need the generated item file, the settings and the integrations.
-- They never get the server scripts; secrets are convars, never settings.
files {
    'generated/*.lua',
    'config/*.lua',
    -- loaded into other resources: shared_script '@te_bridge/imports/lib.lua'
    'imports/*.lua',
}

-- Integrations load on both sides, so the server knows every area; a provider only runs on its side.
shared_scripts {
    'shared/version.lua',
    'shared/framework_object.lua',
    'shared/config.lua',
    'shared/secrets.lua',
    'integrations/registry.lua',
    'integrations/areas/*.lua',
    'custom/*.lua',
}

dependency 'oxmysql'

client_scripts {
    'client/player.lua',
    'client/cache.lua',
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
    'server/api/players.lua',
    'server/api/vehicles.lua',
    'server/api/inventory.lua',
    'server/api/clientstate.lua',
    'server/api/external.lua',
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
    'server/routes/params.lua',
    'server/routes/bridge.lua',
    'server/routes/staff.lua',
}
