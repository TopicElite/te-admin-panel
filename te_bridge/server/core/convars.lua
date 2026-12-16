-- The only convars: secrets and who may talk to the bridge. Everything else is a setting
-- (shared/config.lua). In server.cfg set them with `set`, never `setr`, which sends a convar to every
-- client (shared/secrets.lua warns).

-- The key of this server is never sent, every request is signed with it (server/core/http.lua).
Config.URL = GetConvar("te_bridge_url", "http://127.0.0.1:8080")
Config.Key = GetConvar("te_bridge_key", "")

-- The signature is checked as well; the list only keeps strangers from making the bridge compute hashes.
Config.AllowedIPs = {}
for ip in GetConvar("te_bridge_allowed_ips", "127.0.0.1"):gmatch("[^,%s]+") do
    Config.AllowedIPs[#Config.AllowedIPs + 1] = ip
end

Config.CheaterStats = {
    Url   = "https://api.cheaterstats.cc/api/checkUser.php?memberId=%s",
    Token = GetConvar("te_bridge_cheaterstats_token", ""),
}

Citizen.CreateThread(function()
    if Config.Key == "" then
        print("^3[te_bridge] WARN: no key set. In server.cfg: set te_bridge_key \"<bridge key from the panel>\"^0")
    else
        consolePrint("started | panel: %s | debug: %s", Config.URL, Config.Debug and "on" or "off")
    end
end)
