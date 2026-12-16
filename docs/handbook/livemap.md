# Live map

The **live map** shows every player currently connected to the main server on the map: who is where, who
sits in a vehicle, how long someone has been playing. `te_bridge` reports the positions every few seconds;
the **Live** badge at the top right tells you whether the connection is up.

## Using the map { #controls }

- **Zoom:** mouse wheel over the map.
- **Pan:** drag the map with the mouse button held (only needed when zoomed in).
- **Reset:** double-click the map.
- **Pick coordinates:** a single click on a spot converts it to game coordinates and copies them to the
  clipboard. Clicking the readout that appears copies them again.

## Finding players { #find }

On the left are the **map controls**. The search field finds players by name or ID. Below it you can switch
on filters; the number in the badge says how many are active, **Reset filters** clears them all.

| Filter | Shows |
|---|---|
| Recently connected | Players who joined the server in the last 15 minutes |
| In vehicle | Players currently sitting in a vehicle |
| On foot | Players outside a vehicle |
| Admins only | Team members with active panel access who are in the game right now |

The **Show places** switch shows or hides the named places on the map. An admin sets the places under
**Settings → Operations** (setting `livemap.locations`, one place per line as `Name|X|Y`); without places the switch
shows nothing.

## The player list { #player-list }

On the right is the list of all visible players with **Name**, **Playtime** and **Ping**. Clicking a column
heading sorts by it; clicking a row zooms to the player and centres them. The badge in the header shows how
many players the filters leave and how many are online in total. Use the small arrow to collapse the list
when it covers the map.

## What the markers mean { #markers }

- A **dot** is a player on foot, a **vehicle icon** a player in a vehicle.
- Players without team access stay white. Team members appear in the colour of their IC menu group.
- Hovering over a marker shows name and position.

!!! note "The Live badge is the status indicator"
    If it disappears, no new positions arrive and the map shows an old state. When you switch browser tabs,
    the stream pauses on purpose and resumes as soon as you come back.
