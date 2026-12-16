-- Warns when a secret convar is set with `setr`, which sends it to every client. Only a client can tell
-- (it reads the replicated ones), so it reports the names once and the server warns; only known names
-- count, a client cannot make the server print anything else.

local SECRETS = { "te_bridge_key", "te_bridge_cheaterstats_token", "te_bridge_allowed_ips", "te_bridge_url",
    -- Discord webhooks of the area log (server/core/discordlog.lua): the general one and the team categories
    "te_bridge_log_webhook", "te_bridge_log_webhook_menu", "te_bridge_log_webhook_command", "te_bridge_log_webhook_devtools",
    "te_bridge_log_webhook_jobs", "te_bridge_log_webhook_world", "te_bridge_log_webhook_bundle" }
-- the keys of the web services in the setting `external` ("convar:<name>" headers)
for _, target in pairs(Config and type(Config.external) == "table" and Config.external or {}) do
    for _, value in pairs(type(target) == "table" and type(target.headers) == "table" and target.headers or {}) do
        local names = type(value) == "string" and value:match("^convar:(.+)$")
        for name in (names or ""):gmatch("[^|%s]+") do SECRETS[#SECRETS + 1] = name end
    end
end
local KNOWN = {}
for _, name in ipairs(SECRETS) do KNOWN[name] = true end

if IsDuplicityVersion() then
    local warned = {}
    RegisterNetEvent("te_bridge:replicatedSecrets", function(names)
        if type(names) ~= "table" then return end
        for _, name in ipairs(names) do
            if KNOWN[name] and not warned[name] then
                warned[name] = true
                print(("^1[te_bridge] %s is replicated to the clients: in server.cfg set it with `set`, not `setr`^0")
                    :format(name))
            end
        end
    end)
else
    CreateThread(function()
        local replicated = {}
        for _, name in ipairs(SECRETS) do
            if GetConvar(name, "") ~= "" then replicated[#replicated + 1] = name end
        end
        if #replicated > 0 then TriggerServerEvent("te_bridge:replicatedSecrets", replicated) end
    end)
end
