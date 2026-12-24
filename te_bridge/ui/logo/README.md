# Logo of the in-game UI

Put your logo file into this folder and reference it by its file name, either in the panel
(Settings → Game UI) or in `te_bridge/config/config.lua`:

```lua
return {
    ui = { logo = "logo.png" },
}
```

The name may contain letters, digits, `.`, `_` and `-` (no folders) and must end in `.png`, `.jpg`, `.jpeg`,
`.webp` or `.svg`. The UI loads it as `nui://te_bridge/ui/logo/<name>`. An `https://` address works as well,
without a file here.

Files in this folder are sent to every client when te_bridge starts: after adding or replacing one, restart
te_bridge (`refresh` first for a new file). Keep an update of te_bridge from deleting it: copy your file back
after replacing the folder.
