-- te_staff: items for the bundle item (ox_inventory only, the content is in the metadata).
-- ox_inventory (also Qbox and ESX with ox_inventory): paste the entries (without return and the outer braces)
-- into ox_inventory/data/items.lua. Skip an entry your server already has.
-- Item images are not included; put a <name>.png for each item where your inventory looks for images.

return {
    ['te_bundle'] = {
        label = 'Bundle',
        weight = 100,
        stack = false,
        server = { export = 'te_staff.bundleUse' },
    },
}
