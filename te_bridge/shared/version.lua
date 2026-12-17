-- The version of te_bridge is its API version (docs/bridge-api.md#versions): other resources ask for it with
-- exports.te_bridge:version() or TE.bridgeAtLeast('1.1.0') (imports/lib.lua). Both sides.

BridgeVersion = GetResourceMetadata(GetCurrentResourceName(), "version", 0) or "?"

exports("version", function() return BridgeVersion end)
