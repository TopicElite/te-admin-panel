fx_version 'cerulean'
game 'gta5'
lua54 'yes'

name 'te_staff'
description 'te_staff - admin menu, staff actions, connect queue'
author 'TopicElite'
version '1.1.0-SNAPSHOT'

-- Framework, vehicles, inventory and every call to the panel go through te_bridge (docs/bridge.md).
dependencies {
    'te_bridge',
    'ox_lib',
}
-- oldest te_bridge with every export this resource uses (te_bridge checks it at the start, docs/bridge-api.md#versions)
te_bridge_min '1.1.0'

shared_scripts {
    -- TE.command and friends of te_bridge (commands with an English name and one per language)
    '@te_bridge/imports/lib.lua',
    '@ox_lib/init.lua',
    'shared/locale.lua',
    'locales/de.lua',
    'locales/en.lua',
    'config/shared/troll.lua',
}

server_scripts {
    -- before the config: it reads the settings through ConnectRules and StaffRules
    'server/core/connectrules.lua',
    'server/core/staffrules.lua',
    'config/server/config.lua',
    'server/core/log.lua',
    'server/core/ratelimit.lua',
    'server/core/identity.lua',
    'server/core/gametexts.lua',
    'server/access/sessions.lua',
    'server/access/principals.lua',
    'server/access/duty.lua',
    'server/connect/queue.lua',
    'server/connect/maintenance.lua',
    'server/connect/cards.lua',
    'server/connect/fallback.lua',
    'server/connect/connecting.lua',
    'server/connect/character.lua',
    'server/anticheat/waveshield_bans.lua',
    'server/anticheat/waveshield_actions.lua',
    'server/anticheat/txadmin.lua',
    'server/webpanel/players.lua',
    'server/webpanel/feeds.lua',
    'server/menu/shared.lua',
    'server/menu/plates.lua',
    'server/menu/items.lua',
    'server/menu/hidden.lua',
    'server/menu/spectate.lua',
    'server/menu/players.lua',
    'server/menu/vehicles.lua',
    'server/menu/sessions.lua',
    -- the dispatcher before every file that registers actions (actions/*.lua, features/troll.lua)
    'server/menu/actions.lua',
    'server/menu/actions/player.lua',
    'server/menu/actions/self.lua',
    'server/menu/actions/server.lua',
    'server/menu/actions/inventory.lua',
    'server/menu/actions/jobs.lua',
    'server/menu/actions/vehicles.lua',
    'server/features/teamchat.lua',
    'server/features/staffcenter.lua',
    'server/features/troll.lua',
    -- bundle.lua before itemgive.lua: handing out builds bundles with BuildBundleMetadata()
    'server/features/bundle.lua',
    'server/features/itemgive.lua',
    'server/features/jobs.lua',
    'server/features/world.lua',
    'server/features/stash.lua',
    'server/features/report.lua',
    'server/features/itemimages.lua',
    'server/features/updates.lua',
    'server/exports.lua',
}

client_scripts {
    'client/core/utils.lua',
    'client/core/state.lua',
    'client/core/locale.lua',
    'config/client/clothes.lua',
    'config/client/peds.lua',
    'config/client/vehicles_vanilla.lua',
    'config/client/vehicles.lua',
    'config/client/props.lua',
    'client/menu/events.lua',
    'client/menu/quickmenu.lua',
    'client/menu/nui_callbacks.lua',
    'client/menu/vehicles.lua',
    'client/menu/teamchat.lua',
    'client/menu/jobs.lua',
    'client/menu/world.lua',
    'client/menu/itemimages.lua',
    'client/modes/playerids.lua',
    'client/modes/noclip.lua',
    'client/modes/playermodes.lua',
    'client/modes/spectate.lua',
    'client/modes/player_effects.lua',
    'client/modes/duty.lua',
    'client/modes/troll.lua',
    'client/tools/devtools.lua',
    'client/tools/propeditor.lua',
    'client/bundle.lua',
}

ui_page 'html/index.html'

files {
    'html/index.html',
    'html/js/vue.global.js',
    'html/js/i18n.js',
    'html/js/app.js',
    -- blip picker of the tab Jobs: index and sprite sheet (the same files as in the web panel)
    'html/js/blip-sprites.js',
    'html/img/blip-sprites.png',
    'html/css/panel.css',
    -- Fonts are LOCAL, no web font service: a fetch at start would render in the fallback font first and then jump.
    -- Only the latin cuts (107 KB). A missing line here turns the cut off silently, without a log line.
    'html/fonts/fira-sans-400.woff2',
    'html/fonts/fira-sans-500.woff2',
    'html/fonts/fira-sans-600.woff2',
    'html/fonts/fira-sans-condensed-500.woff2',
    'html/fonts/fira-sans-condensed-600.woff2',
    'html/fonts/fira-mono-400.woff2',
    'html/fonts/fira-mono-500.woff2',
    -- settings for the client (customPeds in config/client/peds.lua, read through te_bridge loadConfig); plain data,
    -- secrets stay convars. Only the top folder: config/server/ never reaches the client.
    'config/*.lua',
}
