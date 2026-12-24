/* generated from te_bridge/ui by scripts/sync-te-ui.sh — do not edit here, edit te_bridge/ui */
/* ============================================================================
   TE UI 5 - ICON SET (te-icons.js)
   Source of TE UI 5 lives in te_bridge/ui. Copies in other resources are made
   by scripts/sync-te-ui.sh - edit the source, never a copy.

   ONE icon set for every NUI: line icons on a 24 viewBox, currentColor,
   stroke width 1.5 to 1.9. No emojis, no icon fonts, no third-party library.

   Usage in markup:       <span data-icon="car"></span>
   Call after rendering:  TEIcons.mount();        (or TEIcons.mount(rootEl))
   As a string:           TEIcons.get("car")       ("" when unknown)
   All names:             TEIcons.names()
   Font Awesome names:    TEIcons.resolve("fa-solid fa-gear") -> "gear"
                          (strips the fa- prefixes, maps Font Awesome names
                          onto this set; unknown names give "")

   A missing icon is added HERE, in the same style, never redrawn in a
   resource.
   ============================================================================ */
(function (global) {
  "use strict";

  /* Full SVG from inner markup and an optional stroke width */
  function S(d, w) {
    return "<svg viewBox=\"0 0 24 24\" fill=\"none\" stroke=\"currentColor\" stroke-width=\"" + (w || 1.6) +
      "\" stroke-linecap=\"round\" stroke-linejoin=\"round\" aria-hidden=\"true\">" + d + "</svg>";
  }
  /* Full SVG from a single path */
  function P(d) { return S("<path d=\"" + d + "\"/>", 1.7); }

  var ICONS = {
    /* Structure */
    node: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.3" stroke-linecap="square"><path d="M2 2h8M2 2v8"/><path d="M2 13h4M13 2v4"/></svg>',
    /* Leaf (kept for existing markup) */
    leaf: S('<path d="M11 20C5 20 4 12 4 5c7 0 15 1 15 8 0 5-4 7-8 7Z"/><path d="M4 5c4 4 7 9 7 15"/>'),
    /* Navigation & controls */
    close:    S('<path d="M6 6l12 12M18 6L6 18"/>', 1.7),
    search:   S('<circle cx="11" cy="11" r="7"/><path d="M20 20l-3.5-3.5"/>', 1.7),
    chevron:  S('<path d="M6 9l6 6 6-6"/>', 1.7),
    check:    S('<path d="M5 12l5 5 9-11"/>', 1.9),
    plus:     S('<path d="M12 5v14M5 12h14"/>', 1.7),
    edit:     S('<path d="M16.5 4.5l3 3L8 19l-4 1 1-4Z"/><path d="M14.5 6.5l3 3"/>'),
    star:     '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.6" stroke-linejoin="round"><path d="M12 3.5l2.6 5.3 5.9.8-4.3 4.1 1 5.8L12 17l-5.2 2.7 1-5.8L3.5 9.6l5.9-.8Z"/></svg>',
    pin:      S('<path d="M12 21s7-6.3 7-11a7 7 0 0 0-14 0c0 4.7 7 11 7 11Z"/><circle cx="12" cy="10" r="2.5"/>'),
    lock:     S('<rect x="5" y="11" width="14" height="9" rx="1.5"/><path d="M8 11V8a4 4 0 0 1 8 0v3"/>'),
    more:     S('<circle cx="12" cy="5.5" r=".9"/><circle cx="12" cy="12" r=".9"/><circle cx="12" cy="18.5" r=".9"/>', 2),
    /* Home & documents */
    house:    S('<path d="M3.5 11L12 4l8.5 7"/><path d="M6 9.5V20h12V9.5"/><path d="M10 20v-5h4v5"/>'),
    key:      S('<circle cx="8" cy="15" r="4"/><path d="M10.8 12.2L20 3M16.5 6.5l2.5 2.5M14 9l2 2"/>'),
    mail:     S('<rect x="3" y="5.5" width="18" height="13" rx="1.5"/><path d="M3.5 7l8.5 6 8.5-6"/>'),
    file:     S('<path d="M6 3h8l4 4v14H6Z"/><path d="M14 3v4h4M9 12h6M9 16h6"/>'),
    /* Vehicles */
    car:      S('<path d="M3 13l1.8-4.5A2 2 0 0 1 6.7 7h10.6a2 2 0 0 1 1.9 1.5L21 13v4a1 1 0 0 1-1 1h-1.5a1 1 0 0 1-1-1v-1H6.5v1a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1Z"/><circle cx="7" cy="16" r="1"/><circle cx="17" cy="16" r="1"/><path d="M3 13h18"/>', 1.5),
    boat:     S('<path d="M4 14l1.5 4.5a2 2 0 0 0 1.9 1.5h9.2a2 2 0 0 0 1.9-1.5L20 14Z"/><path d="M6 14V8l6-3 6 3v6"/><path d="M12 5v9"/>', 1.5),
    steering: S('<circle cx="12" cy="12" r="8"/><circle cx="12" cy="12" r="2"/><path d="M4.4 10.5l5.7 1M19.6 10.5l-5.7 1M12 14v6"/>'),
    seat:     S('<path d="M8 4h5a2 2 0 0 1 2 2.3L14 13H8.5A2.5 2.5 0 0 1 6 10.5V6a2 2 0 0 1 2-2Z"/><path d="M6.5 13.5L5 20M14 13l3 7M8.5 13h8a1.5 1.5 0 0 1 0 3H7"/>'),
    tag:      S('<path d="M3.5 12.6V4.5a1 1 0 0 1 1-1h8.1l8 8a1.4 1.4 0 0 1 0 2l-7.1 7.1a1.4 1.4 0 0 1-2 0Z"/><circle cx="8" cy="8" r="1.4"/>'),
    /* People */
    person:   S('<circle cx="12" cy="8" r="3.5"/><path d="M5.5 20a6.5 6.5 0 0 1 13 0"/>'),
    people:   S('<circle cx="9" cy="8" r="3"/><path d="M3.5 19a5.5 5.5 0 0 1 11 0"/><path d="M16 6a3 3 0 0 1 0 6M17.5 13.5a5.5 5.5 0 0 1 3 5"/>'),
    case:     S('<rect x="3" y="7.5" width="18" height="12" rx="1.5"/><path d="M9 7.5V6a2 2 0 0 1 2-2h2a2 2 0 0 1 2 2v1.5"/><path d="M3 13h18"/>'),
    /* Finance */
    down:     S('<path d="M12 5v14M6 13l6 6 6-6"/>', 1.7),
    up:       S('<path d="M12 19V5M6 11l6-6 6 6"/>', 1.7),
    transfer: S('<path d="M4 9h13l-3-3M20 15H7l3 3"/>', 1.6),
    receipt:  S('<path d="M6 3v18l2-1.3L10 21l2-1.3L14 21l2-1.3L18 21V3l-2 1.3L14 3l-2 1.3L10 3 8 4.3Z"/><path d="M9 8h6M9 12h6"/>'),
    trend:    S('<path d="M4 15l5-5 3 3 6-7"/><path d="M21 8h-4M21 8v4"/>', 1.7),
    coin:     S('<circle cx="12" cy="12" r="8"/><path d="M12 8v8M9.5 9.5a2 2 0 0 1 4 0c0 1.5-2.5 1-2.5 2.5"/>'),
    /* Faction & crime */
    shield:   S('<path d="M12 3l7 2.5v5c0 5-3.5 8-7 10-3.5-2-7-5-7-10v-5Z"/>'),
    skull:    S('<path d="M12 3a8 8 0 0 0-5 14v2a1 1 0 0 0 1 1h8a1 1 0 0 0 1-1v-2a8 8 0 0 0-5-14Z"/><circle cx="9" cy="12" r="1.3"/><circle cx="15" cy="12" r="1.3"/>'),
    box:      S('<path d="M4 8l8-4 8 4-8 4Z"/><path d="M4 8v8l8 4 8-4V8"/><path d="M12 12v8"/>'),
    clock:    S('<circle cx="12" cy="12" r="8"/><path d="M12 8v4.5l3 2"/>'),
    /* Feedback */
    success:  S('<circle cx="12" cy="12" r="9"/><path d="M8 12.5l2.5 2.5L16 9"/>', 1.7),
    alert:    S('<path d="M12 3l9 16H3Z"/><path d="M12 10v4M12 17h.01"/>', 1.7),
    /* Vehicles: aircraft need their own class next to car and boat,
       otherwise a helicopter would show with a car icon in a list. */
    heli:     S('<path d="M3 5h14"/><path d="M10 5v3"/><rect x="5" y="8" width="10" height="6" rx="3"/><path d="M15 11h4.5l1.5-2"/><path d="M8 14l-1 4M12 14l1 4M5 18h10"/>', 1.5),
    /* Workshop: a catalogue whose subject is the work itself; box or
       case would have meant storage or order. */
    wrench:   S('<path d="M14 4a4 4 0 0 0 5 5l-9 9a2.5 2.5 0 0 1-4-4l9-9M6 16l2 2"/>'),
    /* Communication: text community and voice server told apart at a
       glance, before reading. */
    chat:     S('<path d="M20 11.5a7.5 7.5 0 0 1-11 6.6L4 19.5l1.4-4.6A7.5 7.5 0 1 1 20 11.5Z"/>'),
    headset:  S('<path d="M4 17v-5a8 8 0 0 1 16 0v5"/><path d="M20 17.5a2 2 0 0 1-2 2h-1a1.5 1.5 0 0 1-1.5-1.5v-3A1.5 1.5 0 0 1 17 13.5h3ZM4 17.5a2 2 0 0 0 2 2h1a1.5 1.5 0 0 0 1.5-1.5v-3A1.5 1.5 0 0 0 7 13.5H4Z"/>'),
    /* Nature and records: animal species (paw), licences (card), a ranger
       station (tree). minus completes plus for the quantity stepper. */
    minus:    S('<path d="M5 12h14"/>', 1.7),
    paw:      S('<ellipse cx="6.4" cy="11.2" rx="1.7" ry="2.1"/><ellipse cx="9.7" cy="6.9" rx="1.7" ry="2.2"/><ellipse cx="14.3" cy="6.9" rx="1.7" ry="2.2"/><ellipse cx="17.6" cy="11.2" rx="1.7" ry="2.1"/><path d="M8.3 16.2c0-2.4 1.7-4.4 3.7-4.4s3.7 2 3.7 4.4c0 1.8-1.2 2.8-2.4 2.8-.6 0-.9-.3-1.3-.3s-.7.3-1.3.3c-1.2 0-2.4-1-2.4-2.8Z"/>'),
    card:     S('<rect x="3" y="5.5" width="18" height="13" rx="1.5"/><circle cx="8.5" cy="11" r="2"/><path d="M5.8 15.6c.5-1.3 1.5-2 2.7-2s2.2.7 2.7 2"/><path d="M14 10h4M14 13.5h3"/>'),
    tree:     S('<path d="M12 3l5 7h-3l4 6H6l4-6H7Z"/><path d="M12 16v5"/>'),

    /* HUD and status: vitals, vehicle state, accounts, voice */
    heart: P('M12 20s-7-4.4-7-10a4 4 0 0 1 7-2.5A4 4 0 0 1 19 10c0 5.6-7 10-7 10z'),
    food: P('M7 3v8M5 3v5a2 2 0 0 0 4 0V3M7 11v10M17 3c-2 2-2.5 5-2.5 8H17zM17 11v10'),
    drop: P('M12 3s6 6.5 6 11a6 6 0 0 1-12 0c0-4.5 6-11 6-11z'),
    glass: P('M7 3h10l-1 7a4 4 0 0 1-8 0zM12 14v7M8.5 21h7'),
    bolt: P('M13 2L5 14h6l-1 8 8-12h-6z'),
    mic: P('M12 3a3 3 0 0 0-3 3v5a3 3 0 0 0 6 0V6a3 3 0 0 0-3-3zM6 11a6 6 0 0 0 12 0M12 17v4'),
    belt: P('M12 3.5a2 2 0 1 0 .01 0M7 21l2-10h6l2 10M8.5 9.5l8 9'),
    fuel: P('M5 21V5a2 2 0 0 1 2-2h6a2 2 0 0 1 2 2v16M4 21h12M7 8h6M15 10l3 2v6a1.5 1.5 0 0 0 3 0V9l-3-3'),
    engine: P('M4 10h3l2-3h6l2 3h3v6h-3l-2 2H9l-2-2H4zM10 4h4'),
    cruise: P('M4 16a8 8 0 1 1 16 0M12 16l4-5'),
    light: P('M4 12a5 5 0 0 1 5-5h2v10H9a5 5 0 0 1-5-5zM14 8h6M14 12h6M14 16h6'),
    left: P('M11 6l-6 6 6 6M5 12h14'),
    right: P('M13 6l6 6-6 6M19 12H5'),
    info: P('M12 3a9 9 0 1 0 .01 0M12 8v.01M12 11v6'),
    brake: P('M12 7a5 5 0 1 0 .01 0M5 6a9 9 0 0 0 0 12M19 6a9 9 0 0 1 0 12'),
    oil: P('M3 10h4l3 3h6l4-4 1 1-5 7H9l-2-3H3zM7 10V8h3'),
    tuv: P('M8 4h8v3H8zM6 6H5v15h14V6h-1M9 14l2 2 4-4'),
    nitro: P('M10 3h4v3l2 3v12H8V9l2-3zM8 13h8'),
    wallet: P('M4 7h14a2 2 0 0 1 2 2v9a2 2 0 0 1-2 2H4zM4 7V5a1 1 0 0 1 1-1h11v3M16 13.5h.01'),
    bank: P('M3 10l9-6 9 6M5 10v8M9.5 10v8M14.5 10v8M19 10v8M3 20h18'),
    brief: P('M4 8h16v11H4zM9 8V5h6v3M4 13h16'),
    idc: P('M4 6h16v12H4zM8 10.5a1.5 1.5 0 1 0 .01 0M6 15c.5-1.5 3.5-1.5 4 0M13 10h5M13 14h4'),
    cash: P('M12 3v18M16 7.5c-.5-1.5-2-2-4-2s-4 .8-4 3 2 2.7 4 3 4 1 4 3-2 3-4 3-3.5-.5-4-2'),
    ok: P('M5 12l5 5 9-10'),
    warn: P('M12 4l9 16H3zM12 10v4M12 17v.01'),
    err: P('M6 6l12 12M18 6L6 18'),
    air: P('M7 14a3 3 0 1 0 .01 0M16 9a2.5 2.5 0 1 0 .01 0M11 4.5a1.5 1.5 0 1 0 .01 0'),
    micoff: P('M9 9v2a3 3 0 0 0 4.6 2.5M15 10V6a3 3 0 0 0-5.7-1.3M6 11a6 6 0 0 0 9.5 4.9M18 11a6 6 0 0 1-.4 2.2M12 17v4M4 4l16 16'),
    megaphone: P('M4 10v4h3l7 4V6l-7 4zM17 9.5a3.5 3.5 0 0 1 0 5M7 14v4h2.5'),
    radio: P('M7 8h10v13H7zM9 8V3M10 12h4M10 16h4M12 19v.01'),
    tire: P('M12 3a9 9 0 1 0 .01 0M12 9a3 3 0 1 0 .01 0M12 3v6M12 15v6M3 12h6M15 12h6'),
    battery: P('M4 8h16v10H4zM7 8V6M17 8V6M7 13h3M15.5 11.5v3M14 13h3'),
    bell: P('M6 16V11a6 6 0 0 1 12 0v5l2 2H4zM10 20a2 2 0 0 0 4 0'),
    plug: P('M9 3v5M15 3v5M7 8h10v4a5 5 0 0 1-10 0zM12 17v4'),
    dot: P('M12 9a3 3 0 1 0 .01 0'),
    calendar: P('M5 6h14v14H5zM5 10h14M9 3v4M15 3v4'),
    gauge: P('M4 16a8 8 0 1 1 16 0M12 16l4-5'),
    hand: P('M8 13V6.5a1.5 1.5 0 0 1 3 0V11M11 11V4.5a1.5 1.5 0 0 1 3 0V11M14 11V6a1.5 1.5 0 0 1 3 0v8a7 7 0 0 1-7 7 6 6 0 0 1-5-3l-2-4a1.5 1.5 0 0 1 2.5-1.5L8 15'),
    'hand-holding': P('M2 15h3l4 2h5a1.8 1.8 0 0 0 0-3.6h-3.5M5 15v5H2M14 13.4l4.4-2.2a1.8 1.8 0 0 1 2 3L15 19H8M12 3.5a2.5 2.5 0 1 0 .01 0'),
    handcuffs: P('M7 12a4 4 0 1 0 .01 0M17 12a4 4 0 1 0 .01 0M7 8V5h10v3'),
    'user-lock': P('M9 4a3 3 0 1 0 .01 0M3 20c0-3.5 2.7-6 6-6 1.2 0 2.3.3 3.2.9M14 15h7v5h-7zM15.5 15v-1.5a2 2 0 0 1 4 0V15'),
    camera: P('M4 8h4l2-3h4l2 3h4v11H4zM12 10a3.5 3.5 0 1 0 .01 0'),
    desktop: P('M3 5h18v11H3zM9 20h6M12 16v4'),
    gear: P('M12 9a3 3 0 1 0 .01 0M12 3v2.5M12 18.5V21M3 12h2.5M18.5 12H21M5.6 5.6l1.8 1.8M16.6 16.6l1.8 1.8M5.6 18.4l1.8-1.8M16.6 7.4l1.8-1.8'),
    film: P('M4 5h16v14H4zM8 5v14M16 5v14M4 9h4M4 15h4M16 9h4M16 15h4'),
    'magnifying-glass': P('M10.5 4a6.5 6.5 0 1 0 .01 0M15.5 15.5L20 20'),
    'people-group': P('M8 7a2.5 2.5 0 1 0 .01 0M16 7a2.5 2.5 0 1 0 .01 0M3 18c0-3 2.2-5 5-5s5 2 5 5M11 18c0-3 2.2-5 5-5s5 2 5 5'),
    hashtag: P('M9 4L7 20M17 4l-2 16M4 9h16M3 15h16'),
    'tablet-screen-button': P('M6 3h12v18H6zM11 18h2'),
    signal: P('M5 20v-3M10 20v-7M15 20V9M20 20V4'),
    hourglass: P('M7 3h10M7 21h10M8 3c0 5 8 5 8 9s-8 4-8 9M16 3c0 5-8 5-8 9s8 4 8 9'),
    ban: P('M12 3a9 9 0 1 0 .01 0M5.6 5.6l12.8 12.8'),
    gun: P('M3 8h16v4h-6l-1 2h-3l-1 4H4l1-6H3z'),
    'baseball-bat-ball': P('M20 3L9 14l-3 1 1-3L18 1M6.5 19a2 2 0 1 0 .01 0'),
    'volume-xmark': P('M4 10v4h3l5 4V6l-5 4zM16 10l4 4M20 10l-4 4'),
    globe: P('M12 3a9 9 0 1 0 .01 0M3 12h18M12 3c3 3 3 15 0 18M12 3c-3 3-3 15 0 18'),
    flame: P('M12 3c1 3 5 5 5 10a5 5 0 0 1-10 0c0-2 1-3 2-4 0 2 1 3 2 3 0-3-1-5 1-9z'),
    snow: P('M12 3v18M4.2 7.5l15.6 9M19.8 7.5l-15.6 9'),
    eye: P('M2.5 12s3.5-6 9.5-6 9.5 6 9.5 6-3.5 6-9.5 6-9.5-6-9.5-6zM12 9.5a2.5 2.5 0 1 0 .01 0')
  };


  /* Font Awesome name -> icon of this set. Menus and HUD entries arrive through te_bridge with the names ox_lib
     expects ("fa-solid fa-sack-dollar"); a name without a fitting icon stays unmapped and shows nothing rather
     than a wrong picture. An own icon of the same name always wins over an alias. */
  var FA = {
    "shield-halved": "shield", "shield-alt": "shield",
    "gas-pump": "fuel",
    "location-dot": "pin", "location-pin": "pin", "map-marker-alt": "pin", "map-pin": "pin",
    "money-bill": "cash", "money-bill-wave": "cash", "dollar-sign": "cash", "sack-dollar": "cash",
    "hand-holding-dollar": "cash", "coins": "coin",
    "building-columns": "bank", "university": "bank", "landmark": "bank",
    "briefcase": "brief", "suitcase": "brief",
    "id-card": "idc", "id-badge": "idc", "address-card": "idc",
    "credit-card": "card",
    "circle-info": "info", "info-circle": "info",
    "triangle-exclamation": "warn", "exclamation-triangle": "warn", "circle-exclamation": "warn",
    "xmark": "close", "times": "close", "x": "close", "circle-xmark": "close",
    "circle-check": "success", "check-circle": "success",
    "fire": "flame",
    "screwdriver-wrench": "wrench", "tools": "wrench", "toolbox": "wrench", "screwdriver": "wrench",
    "hammer": "wrench",
    "car-side": "car", "car-rear": "car", "truck-pickup": "car",
    "boxes-stacked": "box", "box-open": "box", "truck-ramp-box": "box", "warehouse": "box",
    "microphone": "mic", "microphone-slash": "micoff",
    "walkie-talkie": "radio", "satellite-dish": "signal",
    "bullhorn": "megaphone",
    "car-battery": "battery",
    "snowflake": "snow",
    "utensils": "food", "burger": "food", "drumstick-bite": "food",
    "droplet": "drop", "tint": "drop",
    "glass-water": "glass", "flask": "glass",
    "arrow-left": "left", "arrow-right": "right", "right-left": "transfer", "arrow-right-arrow-left": "transfer",
    "arrow-up-long": "up", "arrow-down-long": "down",
    "gauge-high": "gauge", "tachometer-alt": "gauge",
    "user": "person", "users": "people-group", "user-group": "people-group",
    "cog": "gear", "gears": "gear", "sliders": "gear",
    "person-rifle": "gun",
    "tablet-alt": "tablet-screen-button",
    "house-chimney": "house", "home": "house", "building": "house",
    "envelope": "mail", "envelope-open": "mail",
    "file-lines": "file", "file-alt": "file", "file-contract": "file",
    "ellipsis": "more", "ellipsis-h": "more",
    "seedling": "leaf",
    "video": "camera",
    "clipboard-list": "receipt", "clipboard-check": "receipt", "file-invoice-dollar": "receipt",
    "lightbulb": "light",
    "comment": "chat", "comments": "chat",
    "calendar-days": "calendar",
    "stopwatch": "clock",
    "heart-pulse": "heart",
    "helicopter": "heli",
    "ship": "boat", "sailboat": "boat",
    "chart-line": "trend", "arrow-trend-up": "trend"
  };

  function resolve(name) {
    if (typeof name !== "string") return "";
    var parts = name.trim().split(/\s+/);
    for (var i = parts.length - 1; i >= 0; i--) {
      var n = parts[i].replace(/^fa-/, "");
      /* "light" is a style word of Font Awesome and an icon here, so only the last word may be an icon name */
      if (i < parts.length - 1 && (n === "solid" || n === "regular" || n === "light" || n === "brands" || n === "fw")) continue;
      if (Object.prototype.hasOwnProperty.call(ICONS, n)) return n;
      if (Object.prototype.hasOwnProperty.call(FA, n)) return FA[n];
    }
    return "";
  }

  global.TEIcons = {
    get: function (name) {
      return Object.prototype.hasOwnProperty.call(ICONS, name) ? ICONS[name] : "";
    },
    has: function (name) { return Object.prototype.hasOwnProperty.call(ICONS, name); },
    names: function () { return Object.keys(ICONS); },
    resolve: resolve,
    aliases: function () { return Object.assign({}, FA); },
    mount: function (root) {
      var list = (root || document).querySelectorAll("[data-icon]");
      for (var i = 0; i < list.length; i++) {
        var svg = ICONS[list[i].getAttribute("data-icon")];
        if (svg) list[i].innerHTML = svg;
      }
    }
  };
})(typeof window !== "undefined" ? window : globalThis);
