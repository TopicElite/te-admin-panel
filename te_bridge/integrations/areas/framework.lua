-- The providers are the framework adapters in server/framework/. No fallback: without a framework the
-- player functions answer nil.

Integrations.area("framework", {
    side = "server",
    required = {
        "getCharacter", "getSourceByCharacterId", "getLoadedSources",
        "getJob", "setJob", "jobExists", "getJobs",
        "accounts", "getMoney", "addMoney", "removeMoney", "setMoney",
        "vehicles", "vehicleOwnerValues",
    },
    optional = { "inventory", "registerItems", "registeredItems" },
})
