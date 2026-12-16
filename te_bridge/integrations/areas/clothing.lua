-- Client exports of the clothing script of the local player, both false without one. A provider gets ().
--   openClothing()   the full menu of the script (staff action "clothing menu"); with esx_skin and qb-clothing
--                    that is the whole character editor (sex, face, skin tone)
--   openOutfitMenu() clothes only, for cloakrooms: esx_skin limited to the clothing parts, qb-clothing its
--                    saved outfits (like its own job outfit points). A provider without "outfit" (export:/event:)
--                    opens its normal menu instead.

Integrations.area("clothing", {
    side = "client",
    required = { "open" },
    optional = { "outfit" },
    custom = "open",
})

-- skinchanger names of the clothing parts; everything else (sex, face, hair, skin, make-up) stays locked
local ESX_CLOTHES = {
    "tshirt_1", "tshirt_2", "torso_1", "torso_2", "decals_1", "decals_2", "arms", "arms_2",
    "pants_1", "pants_2", "shoes_1", "shoes_2", "mask_1", "mask_2", "bproof_1", "bproof_2",
    "chain_1", "chain_2", "helmet_1", "helmet_2", "glasses_1", "glasses_2", "watches_1", "watches_2",
    "bracelets_1", "bracelets_2", "bags_1", "bags_2", "ears_1", "ears_2",
}

-- id, event of the full menu, event (+ arguments) of the clothes-only menu
local KNOWN = {
    -- the store menu of crm-appearance only offers clothes already
    { "crm-appearance", "crm-appearance:show-clothing-menu", { "crm-appearance:show-clothing-menu" } },
    { "qb-clothing", "qb-clothing:client:openMenu", { "qb-clothing:client:openOutfitMenu" } },
    -- saveable: the choice is written to the character like with the full menu
    { "esx_skin", "esx_skin:openSaveableMenu", { "esx_skin:openSaveableRestrictedMenu", nil, nil, ESX_CLOTHES } },
}
for _, entry in ipairs(KNOWN) do
    local event, outfit = entry[2], entry[3]
    Integrations.provide("clothing", {
        id = entry[1],
        resources = { entry[1] },
        open = function() TriggerEvent(event) end,
        outfit = function() TriggerEvent(outfit[1], outfit[2], outfit[3], outfit[4]) end,
    })
end

if not Integrations.IS_SERVER then
    exports("openClothing", function()
        return (Integrations.call("clothing", "open"))
    end)

    exports("openOutfitMenu", function()
        local provider = Integrations.get("clothing")
        if provider and type(provider.outfit) == "function" then
            return (Integrations.call("clothing", "outfit"))
        end
        return (Integrations.call("clothing", "open"))
    end)
end
