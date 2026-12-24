# Garages and fleet

Garages and the faction fleet belong to the script modules **Garages** and **Fleet** (resource `te_garage`). They appear in the menu under **FiveM config** once an administrator switches the modules on. Garages go through the same status workflow as items and shops ([Status workflow](game-content.md#workflow)); the fleet takes effect immediately.

## Garages { #garages data-rights="canManageGarages" }

Under **FiveM config → Garages** you maintain the garage locations of the garage script. They follow the [status
workflow](game-content.md#workflow); after generating, **Restart script** is enough.

| Field | Note |
|---|---|
| **Garage key** | Lower-case letters, digits, `_`. Fixed after creation, because every parked vehicle carries it. |
| **Display name** | Name in game. |
| **Vehicle type** | Car / motorbike, boat or plane / heli. Decides what may park here. |
| **Kind** | **Public** = private vehicles, **Faction** = only the fleet, **Impound** = seized vehicles. |
| **Location** | X · Y · Z · NPC heading. Blip, marker and garage NPC stand here. Required. |
| **Parking spots** | X · Y · Z · heading, at least one. If all are taken, nobody can take a vehicle out. |
| **Access** | Only for “Faction”: job · minimum grade (0 = all members), at least one job. |
| **Walk-in interior** | Only “Public” and “Faction”: choose a hall, then the NPC also offers “Enter garage”. Optionally the **Gate point** where you drive in by car. |
| **Rarely needed** | Blip (no sprite = no map entry), preview spot, raw Lua. |

!!! warning "Key and deleting"
    You cannot rename the key: create a new garage and move the vehicles. The panel refuses to delete a
    garage while fleet vehicles are still parked there or the game database cannot be reached for the check.

The faction vehicles are not maintained here but in the [fleet](#fleet).

## Fleet { #fleet data-rights="canManageFleet" }

Under **FiveM config → Fleet** you find the vehicles that belong to a faction. One entry is exactly one
vehicle with its own plate. The same table is on the **Fleet** tab of the [job page](jobs-world.md#jobs).

!!! danger "Takes effect immediately"
    Creating, editing, moving and deleting write directly to the server's vehicle table. There is no draft
    and no deploy request; a deleted vehicle cannot be restored. No restart is needed, the garages read the
    stock fresh every time they open.

- **Stock per faction** at the top shows per faction how many vehicles are parked, out or impounded. Below
  you filter by **Faction** and **Garage**; the table sorts by its column headers.
- **+ Add vehicles:** **Garage** (faction garages only), **Faction** (only jobs with access to that garage),
  **Spawn name of the model**, **Count**, **Minimum grade**, optionally **Plate prefix** (numbers then count
  up, for example `LSPD001`, otherwise 8 random letters), **Name** and **Vehicle class**.
- **Edit:** minimum grade and name.
- **Move** to another faction garage with a matching vehicle type that the faction can access.
- **Delete** removes the vehicle for good.

Moving and deleting only work for **parked** vehicles; otherwise the row says “only when parked”. Plates are
never reused. A garage shown in red as a raw value no longer exists in the configuration and the vehicle
cannot be found in game: move it.

## Fleet tab on the job page { #job-fleet data-rights="canManageFleet" }

With the fleet module a job page gets the tab **Fleet**: the job's vehicles — add, change minimum grade and name,
move, delete — exactly as under [Fleet](#fleet), just filtered to this job. Minimum grade 0 = all members. Vehicles can
only be added to garages the job is attached to. Under **Locations** the job page lists the faction garages the job has
access to (view only).

## Permissions { #rights }

| Group | Permission | Label | Explanation |
|---|---|---|---|
| Garages & fleet | `canManageGarages` | Manage garages | maintain garage definitions through draft and publishing |
| Garages & fleet | `canManageFleet` | Manage faction fleet (takes effect live immediately) | create, change, move and delete faction vehicles, **immediately** in the game database |

| Page (menu path) | Path | Permission |
|---|---|---|
| **FiveM config → Garages** | `/fivem/garages` | `canManageGarages` |
| **FiveM config → Fleet** | `/fivem/fleet` | `canManageFleet` |
