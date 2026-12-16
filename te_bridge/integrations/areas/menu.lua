-- A small list menu for the local player (elevator floors of te_world …). Client export
--   showMenu({ id, title, options = { { title, description?, icon?, disabled?, onSelect } } })
-- → true when a menu script showed it, false without one (the caller decides what happens then).
-- A provider (also export:/event:) gets the cleaned-up table.

Integrations.area("menu", {
    side = "client",
    required = { "show" },
    custom = "show",
})

--- The cleaned-up menu, nil when it has no option. Global for the tests.
function Menu_clean(menu)
    if type(menu) ~= "table" or type(menu.options) ~= "table" then return nil end
    local options = {}
    for _, o in ipairs(menu.options) do
        if type(o) == "table" and type(o.title) == "string" and o.title ~= "" then
            options[#options + 1] = {
                title = o.title,
                description = type(o.description) == "string" and o.description ~= "" and o.description or nil,
                icon = type(o.icon) == "string" and o.icon or nil,
                disabled = o.disabled == true,
                onSelect = o.onSelect,
            }
        end
    end
    if #options == 0 then return nil end
    return {
        id = type(menu.id) == "string" and menu.id ~= "" and menu.id or "te_bridge_menu",
        title = type(menu.title) == "string" and menu.title or "",
        options = options,
    }
end

--- The menu in the form of qb-menu: a header row, then one button per option.
function Menu_toQbMenu(menu)
    local list = { { header = menu.title, isMenuHeader = true } }
    for _, o in ipairs(menu.options) do
        list[#list + 1] = {
            header = o.title, txt = o.description, icon = o.icon, disabled = o.disabled,
            params = { isAction = true, event = function() if o.onSelect then o.onSelect() end end },
        }
    end
    return list
end

Integrations.provide("menu", {
    id = "te_hud",
    resources = { "te_hud" },
    priority = 10,
    show = function(menu) return exports.te_hud:ShowMenu(menu) end,
})

Integrations.provide("menu", {
    id = "ox_lib",
    resources = { "ox_lib" },
    show = function(menu)
        exports.ox_lib:registerContext({ id = menu.id, title = menu.title, options = menu.options })
        exports.ox_lib:showContext(menu.id)
    end,
})

Integrations.provide("menu", {
    id = "qb-menu",
    resources = { "qb-menu" },
    show = function(menu) exports["qb-menu"]:openMenu(Menu_toQbMenu(menu)) end,
})

if not Integrations.IS_SERVER then
    exports("showMenu", function(menu)
        menu = Menu_clean(menu)
        if not menu then return false end
        return (Integrations.call("menu", "show", menu))
    end)
end
