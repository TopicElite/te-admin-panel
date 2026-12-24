/* ============================================
   te_staff -- Vue.js App
   ============================================ */

const { createApp, reactive, computed, ref, nextTick, watch, provide, inject } = Vue;

const RESOURCE_NAME = window.GetParentResourceName ? window.GetParentResourceName() : 'te_staff';

// Item images: base address from the panel settings (Settings -> Item images), via te_bridge,
// server/features/itemimages.lua and client/menu/itemimages.lua into state.itemImageBase. ONE place for
// the inventory overlay, the item picker and the bundle window. Until the address arrives (or without a panel)
// the ox_inventory default applies.
const DEFAULT_ITEM_IMAGE_BASE = 'nui://ox_inventory/web/images/';

// Only https:// and nui:// ending in "/" -- the same rule as isAllowedBase in server/features/itemimages.lua.
const isAllowedItemImageBase = (base) =>
    typeof base === 'string' && base.length <= 300 && base.endsWith('/') &&
    (/^https:\/\/[^\s"'<>]+$/.test(base) || /^nui:\/\/[\w-]+\/[^\s"'<>]*$/.test(base));

const app = createApp({
    setup() {
        // Texts of the menu (js/i18n.js). The language comes from te_staff: message setLocale, callback getLocale and
        // the field locale of openPanel/openQuickMenu. t() reads the reactive language, so a change re-renders.
        const locale = ref(TE_I18N.DEFAULT);
        const t = (key, vars) => TE_I18N.t(locale.value, key, vars);
        const numberLocale = () => (locale.value === 'de' ? 'de-DE' : 'en-GB');
        const setLocale = (code) => {
            const lang = TE_I18N.normalize(code);
            if (!lang) return;
            locale.value = lang;
            document.documentElement.lang = lang;
        };
        // Empty catch: without an answer English stays, the message setLocale follows.
        fetch('https://' + RESOURCE_NAME + '/getLocale', { method: 'POST', body: '{}' })
            .then((r) => r.json())
            .then((d) => setLocale(d && d.locale))
            .catch(() => {});

        const _storedPLS = JSON.parse(localStorage.getItem('te_staff.playerListSettings') || 'null') || {};

        const state = reactive({
            // Auth
            token:       null,
            rank:        null,
            groupName:   null,
            groupColor:  null,
            permissions: {},
            features:    {},   // what the server offers (PanelFeatures in client/core/utils.lua)

            // UI
            panelOpen:        false,
            activePage:       'players',

            // Players
            players:          [],
            playerSearch:     '',
            playerJobFilter:  '',
            selectedPlayerId: null,
            selectedTab:      'actions',  // 'actions' | 'inventory' | 'money' | 'vehicles' | 'troll'

            // Inventory (ox_inventory) — shown only, not edited
            inventory:        [],

            // Troll
            troll: { groups: [], effects: [], error: null, durations: {}, active: [], now: 0 },

            // Money
            moneyBalances:    { cash: null, bank: null, black_money: null },
            moneyInputs:      { cash: '', bank: '', black_money: '' },
            moneyLoading:     false,
            moneyError:       null,

            // Vehicles
            playerVehicles:   [],
            vehicleLoading:   false,
            vehicleError:     null,
            vehicleSearch:    '',

            // DevTools
            noclipActive:      false,
            godmodeActive:     false,
            superJumpActive:   false,
            invisActive:       false,
            showCoordsActive:  false,
            devLaserActive:    false,
            devLaserData:      null,
            propEditor: {
                active: false, model: '', modelInput: '',
                bone: 0, boneName: '', boneLabel: '', boneIndex: 1, bones: [],
                mode: 'pos', step: 0.01, steps: [], stepIndex: 3, inputMode: false,
                x: 0, y: 0, z: 0, rx: 0, ry: 0, rz: 0,
                snippet: '', snippetFull: '',
                // true while the cursor is in a number field: the 10 Hz push
                // from Lua must not overwrite the value being typed
                editing: false,
            },

            // Read-only inventory
            roInventory:       null,
            roInventoryLoading: false,
            roInventoryError:  null,

            // Duty
            dutyActive:       false,

            // Marker
            markedPlayerId:   null,

            // Quick Menu
            quickMenuOpen:     false,
            qmPositionMode:    false,
            qmBreadcrumb:      'TE ADMIN',
            qmItems:           [],
            qmSelectedIndex:   0,
            qmSelectedPlayer:  null,
            qmIsActionsPage:   false,

            // Quick Menu Modal
            qmModal: {
                visible:     false,
                type:        '',
                title:       '',
                placeholder: '',
                value:       '',
            },

            // Staff Center
            staffCenter:      null,
            staffCenterError: null,

            // Admin tools of other resources (te_bridge area admin): the list the server sent, the page shown in the
            // menu, and how many tabs of the bottom bar fit (the rest goes behind "More")
            adminTools:   [],
            toolFrame:    { key: '', src: '', origin: '', title: '', state: 'idle', error: '' },
            navFit:       Infinity,
            navMoreOpen:  false,
            toolHidden:   false,   // the tool's page asked to step aside (walk to a spot), its frame keeps running

            // Ped list (loaded from Lua)
            pedList:        [],
            pedListError:   null,
            pedSearch:      '',
            pedPickerOpen:  false,

            // Vehicle Spawner
            vspVehicles:    [],
            vspLoading:     false,
            vspError:       null,
            vspCategories:  [],
            vspSearch:      '',
            vspCategory:    'all',
            vspSelected:    null,
            vspFavorites:   [],
            vspColorPicker: { visible: false, primary: '#ff0000', secondary: '#000000' },

            // Player list display options (persisted in localStorage)
            playerListSettings: {
                viewMode:      _storedPLS.viewMode      ?? 'list',
                showFivemName: _storedPLS.showFivemName ?? false,
                showJob:       _storedPLS.showJob       ?? false,
                showHealth:    _storedPLS.showHealth    ?? false,
                showArmor:     _storedPLS.showArmor     ?? false,
                showVehicle:   _storedPLS.showVehicle   ?? false,
                showDistance:  _storedPLS.showDistance  ?? false,
            },

            // Player IDs (Quick Menu) display options (persisted in localStorage)
            playerIdsSettings: JSON.parse(localStorage.getItem('te_staff.playerIdsSettings') || 'null') || {
                showCharName:  true,
                showFivemName: false,
                showHealth:    false,
                showArmor:     false,
                showJob:       false,
            },

            // Auto settings on duty start (persisted in localStorage)
            dutyAutoSettings: JSON.parse(localStorage.getItem('te_staff.dutyAutoSettings') || 'null') || {
                noclip:    false,
                godmode:   false,
                superjump: false,
                invisible: false,
                playerids: false,
            },

            // UI scale in % (70–130, persisted in localStorage)
            uiScale: JSON.parse(localStorage.getItem('te_staff.uiScale') || '100'),
            // Operator logo from the UI theme ('' = none); bound in the header
            uiLogo: '',

            // NoClip settings (persisted in localStorage)
            noclipSettings: JSON.parse(localStorage.getItem('te_staff.noclipSettings') || 'null') || {
                startSpeed:       1.0,
                showKeysHud:      true,
                showSpeedTooltip: true,
            },

            // Feedback
            toasts: [],

            // Noclip Speed HUD

            // Custom Prompt Modal
            prompt: {
                visible:     false,
                title:       '',
                placeholder: '',
                value:       '',
                resolve:     null,
            },

            // Item catalog from ox_inventory -- loaded once per menu session
            // (`openPanel`/`openQuickMenu` clear it so new items show up without a relog)
            itemCatalog:       [],
            itemCatalogLoaded: false,
            // Names whose image failed to load -> placeholder instead of a gap
            itemImgFailed:     {},
            itemImageBase:     DEFAULT_ITEM_IMAGE_BASE,
            itemImageFromPanel: false,   // true once the panel sends an image source
            itemImages:        {},       // name -> image address of the inventory (catalog, inventory view)

            // Item picker (giveitem / deleteitem / giveitemself)
            itemPicker: {
                visible:   false,
                mode:      'give',   // 'give' | 'remove' | 'self'
                targetId:  null,
                search:    '',
                selected:  null,
                count:     '1',
                owned:     null,     // { itemName: amount } -- only for 'remove'
                onlyOwned: true,
                loading:   false,
                error:     null,
            },

            // Job picker (changejob): jobs + grades from the framework (te_bridge)
            jobPicker: {
                visible:    false,
                targetId:   null,
                search:     '',
                jobs:       [],      // [{ name, label, grades: [{ grade, name, label, salary }] }]
                employed:   [],      // [{ name, grade }] -- employments of the player
                maxJobs:    2,
                defaultJob: null,    // defaultJob of te_jobs (from the server), "unemployed"
                active:     null,    // { name, grade } -- active job
                selected:   null,    // job object from `jobs`
                grade:      null,
                loading:    false,
                error:      null,
            },


            // Tab "Items": bulk give, single or as bundle (server/features/itemgive.lua)
            itemGive: {
                search:         '',
                page:           0,
                selected:       [],        // [{ name, label, count }]
                recipients:     'self',    // 'self' | 'players' | 'all' | 'radius'
                radius:         '25',
                mode:           'single',  // 'single' | 'bundle'
                catalogLoading: false,
                catalogError:   null,
                players:        [],        // separate request, see loadItemGiveTargets
                playersLoaded:  false,
                targetsLoading: false,
                targetsError:   null,
                targetSearch:   '',
                targets:        [],        // selected server IDs
                running:        false,
                runId:          null,
                total:          0,
                progress:       [],        // [{ id, name, status, detail }]
                summary:        null,
                runError:       null,
            },

            // Bundle window (te_bundle) -- for EVERY player, independent of the admin panel
            bundle: {
                visible:        false,
                slot:           null,
                bundleId:       '',
                ownerName:      '',
                createdBy:      '',
                createdAt:      null,
                contents:       [],        // [{ name, label, count, missing }]
                amounts:        {},        // { itemName: '3' } -- amount per row
                pending:        false,
                notice:         null,      // { text, type }
                confirmDestroy: false,
            },

            // Sanction Modal (warn / ban)
            sanctionModal: {
                visible:    false,
                action:     '',
                reason:     '',
                duration:   '',
                verbal:     false,
                notifyUser: true,
                resolve:    null,
            },

            // Announce Modal (announcement / sendpm / jobAnnounce)
            announceModal: {
                visible:  false,
                type:     '',
                title:    '',
                message:  '',
                job:      '',
                duration: 20,
                resolve:  null,
            },

            // Add Car to DB Modal
            addCarModal: {
                visible:       false,
                ownerOrJob:    '',
                model:         '',
                vehType:       'car',
                plate:         '',
                nickname:      '',
                garageId:      '',
                garages:       [],
                garageSource:  'list',   // list = garage script (te_bridge, area garage), free = free field + suggestions, none = no garage column
                garageNames:   [],
                loadingOpts:   false,
                optsError:     null,
            },

            // Sanction Presenter
            sanctionPresenter: {
                visible:   false,
                type:      '',
                reason:    '',
                adminName: '',
                countdown: 20,
                _timer:    null,
            },

            // Team Chat
            teamchat: {
                activeType:     'team',
                // Chats from the te_staff setting teamChats (id, label, permission), sent with openPanel
                chats:          [],
                retentionDays:  7,
                messages:       {},
                loadedTypes:    {},
                historyLoading: false,
                historyError:   null,
                sendError:      null,
                input:        '',
                replyTo:      null,
                notifEnabled: JSON.parse(localStorage.getItem('te_staff.teamchatNotif') ?? 'true'),
                mention: {
                    active:        false,
                    results:       [],
                    selectedIndex: 0,
                    cursorStart:   -1,
                },
            },
        });

        // --- Computed ---

        const selectedPlayer = computed(() =>
            state.players.find(p => p.id === state.selectedPlayerId) || null
        );


        const filteredPlayers = computed(() => {
            const q = state.playerSearch.trim().toLowerCase();
            let list = q ? state.players.filter(p => {
                if (q.startsWith('#')) return String(p.id) === q.slice(1);
                if (String(p.id).includes(q))                                    return true;
                if (p.name     && p.name.toLowerCase().includes(q))             return true;
                if (p.charName && p.charName.toLowerCase().includes(q))         return true;
                if (p.discord  && p.discord.toLowerCase().includes(q))          return true;
                if (p.license  && p.license.toLowerCase().includes(q))          return true;
                if (p.license2 && p.license2.toLowerCase().includes(q))         return true;
                if (p.steam    && p.steam.toLowerCase().includes(q))            return true;
                if (p.xbl      && p.xbl.toLowerCase().includes(q))             return true;
                if (p.live     && p.live.toLowerCase().includes(q))             return true;
                return false;
            }) : [...state.players];
            if (state.playerJobFilter) {
                list = list.filter(p => p.jobName === state.playerJobFilter);
            }
            return list.sort((a, b) => a.id - b.id);
        });

        const VSP_COLOR_PRESETS = [
            '#ffffff','#d0d0d0','#808080','#404040','#1a1a1a','#000000',
            '#ff0000','#cc2200','#ff6600','#ff9900','#ffcc00','#ffff00',
            '#aadd00','#00cc00','#006600','#00cc88','#00cccc','#0099ff',
            '#0044cc','#000099','#6600cc','#9900cc','#cc00cc','#ff00cc',
            '#8B4513','#D2691E','#F4A460','#cd853f','#4169E1','#1E90FF',
            '#00CED1','#20B2AA',
        ];

        // classic→muscle, sedan→coupe, utility→commercial (no filter button of their own)
        const VSP_CAT_GROUPS = {
            muscle:     ['muscle', 'classic'],
            coupe:      ['coupe', 'sedan'],
            commercial: ['commercial', 'utility'],
        };

        const filteredVspVehicles = computed(() => {
            let list = state.vspVehicles;
            if (state.vspCategory === 'favorites') {
                list = list.filter(v => state.vspFavorites.includes(v.model));
            } else if (state.vspCategory === 'import') {
                // Extra filter, not a class: the vehicle keeps its class category
                list = list.filter(v => v.import === true);
            } else if (state.vspCategory !== 'all') {
                const cats = VSP_CAT_GROUPS[state.vspCategory] || [state.vspCategory];
                list = list.filter(v => cats.includes(v.category));
            }
            const q = state.vspSearch.trim().toLowerCase();
            if (q) list = list.filter(v =>
                v.model.toLowerCase().includes(q) || (v.label && v.label.toLowerCase().includes(q))
            );
            return list;
        });

        const filteredPlayerVehicles = computed(() => {
            const q = state.vehicleSearch.trim().toLowerCase();
            if (!q) return state.playerVehicles;
            return state.playerVehicles.filter(v =>
                (v.plate  || '').toLowerCase().includes(q) ||
                (v.model  || '').toLowerCase().includes(q)
            );
        });

        // Item picker: when removing, by default only what the player has; without the filter
        // their items come first. At most ITEM_PICKER_LIMIT tiles are rendered -- the catalog
        // easily has a thousand entries with one image each, and the search narrows it anyway.
        const ITEM_PICKER_LIMIT = 240;

        const itemPickerOwned = (name) => {
            const o = state.itemPicker.owned;
            return o && o[name] > 0 ? o[name] : 0;
        };

        const itemPickerAll = computed(() => {
            const p = state.itemPicker;
            let list = state.itemCatalog;
            if (p.mode === 'remove') {
                if (p.onlyOwned) list = list.filter(i => itemPickerOwned(i.name) > 0);
                else list = [...list].sort((a, b) => (itemPickerOwned(b.name) > 0) - (itemPickerOwned(a.name) > 0));
            }
            const q = p.search.trim().toLowerCase();
            if (q) list = list.filter(i =>
                i.name.toLowerCase().includes(q) || (i.label && i.label.toLowerCase().includes(q))
            );
            return list;
        });

        const itemPickerItems = computed(() => itemPickerAll.value.slice(0, ITEM_PICKER_LIMIT));

        // Job picker: the player's employments first (active job on top), the rest alphabetically
        // by label (sorted by the server). Search covers label and name.
        const jobPickerEmployedGrade = (name) => {
            const e = state.jobPicker.employed.find(j => j.name === name);
            return e ? e.grade : null;
        };
        const jobPickerJobs = computed(() => {
            const p = state.jobPicker;
            const rank = (j) => (p.active && p.active.name === j.name) ? 0
                : (jobPickerEmployedGrade(j.name) !== null ? 1 : 2);
            let list = [...p.jobs].sort((a, b) => rank(a) - rank(b));
            const q = p.search.trim().toLowerCase();
            if (q) list = list.filter(j =>
                j.name.toLowerCase().includes(q) || (j.label && j.label.toLowerCase().includes(q))
            );
            return list;
        });
        // No multijob here: the server sends employed = [] and maxJobs = null, so it is never "full".
        const jobPickerFull = computed(() => {
            const p = state.jobPicker;
            return !!p.selected && p.selected.name !== p.defaultJob && p.maxJobs != null
                && jobPickerEmployedGrade(p.selected.name) === null
                && p.employed.length >= p.maxJobs;
        });
        const jobPickerReady = computed(() => {
            const p = state.jobPicker;
            return !p.loading && !p.error && !!p.selected && p.grade !== null && !jobPickerFull.value;
        });
        const jobPickerChoice = computed(() => {
            const p = state.jobPicker;
            if (!p.selected) return t('js.no_job_chosen');
            const g = p.selected.grades.find(x => x.grade === p.grade);
            return g ? t('js.job_choice', { job: p.selected.label, grade: g.label, nr: g.grade }) : p.selected.label + ' · ' + t('js.no_grade_chosen');
        });
        const formatAmount = (n) => Number(n).toLocaleString(numberLocale());

        // The image source is set in the panel (Settings -> Item images). If it is the inventory on the
        // game server (nui://…) or the panel sends nothing, the file name the inventory knows per item
        // applies (te_bridge getItems; qb-inventory has its own names like advancedkit.png). For the panel or
        // an own web server (https://) only their address + name.png counts.
        const itemImageUrl = (name) =>
            ((!state.itemImageFromPanel || state.itemImageBase.startsWith('nui://')) && state.itemImages[name])
            || (state.itemImageBase + encodeURIComponent(name) + '.png');
        const rememberItemImages = (list) => {
            for (const it of list || []) {
                if (it && it.name && typeof it.image === 'string' && isAllowedItemImageBase(it.image.replace(/[^/]*$/, ''))) {
                    state.itemImages[it.name] = it.image;
                }
            }
        };

        // Tab "Items": the catalog pages instead of being capped -- people browse there without a
        // search term. Both limits must match server/features/itemgive.lua; the server checks
        // them itself anyway.
        const ITEM_GIVE_PAGE_SIZE  = 60;
        const ITEM_GIVE_MAX_ITEMS  = 20;   // = MAX_GIVE_ITEMS
        const ITEM_GIVE_MAX_RADIUS = 300;  // = MAX_GIVE_RADIUS
        const ITEM_GIVE_RECIPIENTS = computed(() => ['self', 'players', 'all', 'radius']
            .map(value => ({ value, label: t('js.recipients.' + value) })));
        const ITEM_GIVE_MODES = computed(() => ['single', 'bundle']
            .map(value => ({ value, label: t('js.give_mode.' + value) })));
        // Status uses warn/danger, never green or the accent (green is rationed)
        const ITEM_GIVE_STATUS = {
            given:    { tone: 'plain',  get label() { return t('js.give_status.given'); } },
            offline:  { tone: 'warn',   get label() { return t('js.give_status.offline'); } },
            noslot:   { tone: 'warn',   get label() { return t('js.give_status.noslot'); } },
            tooheavy: { tone: 'warn',   get label() { return t('js.give_status.tooheavy'); } },
            error:    { tone: 'danger', get label() { return t('js.give_status.error'); } },
        };

        const itemGiveFiltered = computed(() => {
            const q = state.itemGive.search.trim().toLowerCase();
            if (!q) return state.itemCatalog;
            return state.itemCatalog.filter(i =>
                i.name.toLowerCase().includes(q) || (i.label && i.label.toLowerCase().includes(q))
            );
        });
        const itemGivePageCount = computed(() =>
            Math.max(1, Math.ceil(itemGiveFiltered.value.length / ITEM_GIVE_PAGE_SIZE))
        );
        const itemGivePageItems = computed(() => {
            const page  = Math.min(state.itemGive.page, itemGivePageCount.value - 1);
            const start = page * ITEM_GIVE_PAGE_SIZE;
            return itemGiveFiltered.value.slice(start, start + ITEM_GIVE_PAGE_SIZE);
        });
        const itemGiveFilteredPlayers = computed(() => {
            const q = state.itemGive.targetSearch.trim().toLowerCase();
            const list = state.itemGive.players;
            if (!q) return list;
            if (q.startsWith('#')) return list.filter(p => String(p.id) === q.slice(1));
            return list.filter(p => String(p.id).includes(q)
                || (p.name     && p.name.toLowerCase().includes(q))
                || (p.charName && p.charName.toLowerCase().includes(q)));
        });
        const itemGiveRadiusValue = () => {
            const r = parseInt(state.itemGive.radius);
            return r >= 1 && r <= ITEM_GIVE_MAX_RADIUS ? r : null;
        };
        const canStartItemGive = computed(() => {
            const g = state.itemGive;
            if (g.running || g.selected.length === 0) return false;
            if (g.selected.some(i => !(parseInt(i.count) >= 1))) return false;
            if (g.recipients === 'players' && g.targets.length === 0) return false;
            if (g.recipients === 'radius' && itemGiveRadiusValue() === null) return false;
            return true;
        });

        const filteredPeds = computed(() => {
            if (!state.pedSearch) return state.pedList;
            const q = state.pedSearch.toLowerCase();
            return state.pedList.filter(p =>
                p.model.toLowerCase().includes(q) || (p.label && p.label.toLowerCase().includes(q))
            );
        });

        // Scroll the selected Quick Menu item into view
        watch(() => state.qmSelectedIndex, (newIndex) => {
            nextTick(() => {
                const list = document.querySelector('.qm-list');
                if (!list) return;
                const items = list.querySelectorAll('.qm-item');
                if (items[newIndex]) {
                    items[newIndex].scrollIntoView({ block: 'nearest', behavior: 'auto' });
                }
            });
        });

        watch(() => ({ ...state.playerListSettings }), (val) => {
            localStorage.setItem('te_staff.playerListSettings', JSON.stringify(val));
        }, { deep: true });

        // The three settings watchers send the same value to Lua on EVERY change
        // and have stored it in localStorage before. An empty catch is therefore
        // correct and not an oversight: the setting is not lost, the next click (and
        // the next panel open, which repeats `setDutyAutoSettings`) pushes it again.
        // A message per checkbox would be louder than the failure matters.
        watch(() => ({ ...state.playerIdsSettings }), (val) => {
            localStorage.setItem('te_staff.playerIdsSettings', JSON.stringify(val));
            fetch('https://' + RESOURCE_NAME + '/playerIdsSettings', { method: 'POST', body: JSON.stringify(val) }).catch(() => {});
        }, { deep: true, immediate: true });

        watch(() => ({ ...state.dutyAutoSettings }), (val) => {
            localStorage.setItem('te_staff.dutyAutoSettings', JSON.stringify(val));
            fetch('https://' + RESOURCE_NAME + '/setDutyAutoSettings', { method: 'POST', body: JSON.stringify(val) }).catch(() => {});
        }, { deep: true, immediate: true });

        watch(() => ({ ...state.noclipSettings }), (val) => {
            localStorage.setItem('te_staff.noclipSettings', JSON.stringify(val));
            fetch('https://' + RESOURCE_NAME + '/noclipSettings', { method: 'POST', body: JSON.stringify(val) }).catch(() => {});
        }, { deep: true, immediate: true });

        // The menu is laid out in px, so the player value and the operator scale both go into one zoom.
        let operatorScale = 1;
        const applyUiZoom = () => {
            document.documentElement.style.setProperty('--ui-zoom', (state.uiScale / 100) * operatorScale);
        };
        watch(() => state.uiScale, (val) => {
            localStorage.setItem('te_staff.uiScale', JSON.stringify(val));
            applyUiZoom();
        }, { immediate: true });

        // Periodic health/armour/down-state refresh (every 4 s while the panel is open and the display is on)
        let _healthRefreshInterval = null;
        const _doHealthRefresh = () => {
            // Harmless: the next run comes in 4 seconds and overwrites the same
            // fields. An error state would be wrong here -- the list keeps showing the
            // last known values, and a message every 4 seconds would flicker.
            fetch('https://' + RESOURCE_NAME + '/requestAllHealthData', { method: 'POST', body: JSON.stringify({}) }).catch(() => {});
        };
        const _startHealthRefresh = () => {
            if (_healthRefreshInterval) return;
            _doHealthRefresh();
            _healthRefreshInterval = setInterval(_doHealthRefresh, 4000);
        };
        const _stopHealthRefresh = () => {
            if (_healthRefreshInterval) { clearInterval(_healthRefreshInterval); _healthRefreshInterval = null; }
        };
        watch(
            // Distance rides on the same poll as health and armour — it comes from
            // the same record. Without it in this condition the distance would freeze
            // as soon as someone turns off both health AND armour.
            () => state.panelOpen && (state.playerListSettings.showHealth
                                   || state.playerListSettings.showArmor
                                   || state.playerListSettings.showDistance),
            (active) => { if (active) _startHealthRefresh(); else _stopHealthRefresh(); }
        );

        /**
         * Distance for display. Metres up to 999, above that kilometres with one
         * decimal — `1247 m` does not read well, `1.2 km` does, and more precision is
         * pointless: the value is fetched every four seconds and already stale when read.
         * Decimal separator follows the menu language.
         * `0 m` for yourself rather than an empty string: a gap in the column would be
         * ambiguous, `0 m` makes your own row easy to find.
         */
        /**
         * Health bar and percentage. GTA ped health runs from 100 (dead) to
         * 200 (full); the server sends the RAW value of GetEntityHealth, it is
         * normalised only here. Clamped to 0..1 because a maximum raised with
         * SetEntityMaxHealth would otherwise paint beyond the tile.
         * `null` = unknown (ped not streamed, no OneSync) -- then no fill, rather
         * than a full bar for a value nobody knows.
         * Levels: below 30 % critical, below 60 % low.
         */
        const healthFraction = (p) => {
            if (!p || p.health == null) return null;
            return Math.min(1, Math.max(0, (p.health - 100) / 100));
        };
        const healthPercent = (p) => {
            const f = healthFraction(p);
            return f == null ? null : Math.round(f * 100);
        };
        // down state of the medical script (te_bridge getDownState, server/menu/players.lua → deathStage)
        const DEATH_STAGES = ['downed', 'unconscious', 'cardiac_arrest', 'dead'];
        const deathLabel = (p) => (p && p.deathStage)
            ? t('js.death.' + (DEATH_STAGES.includes(p.deathStage) ? p.deathStage : 'downed')) : '';
        const healthLevel = (p) => {
            const f = healthFraction(p);
            if (f == null) return 'unknown';
            if (f < 0.3)   return 'danger';
            if (f < 0.6)   return 'low';
            return 'ok';
        };

        const formatDistance = (m) => {
            if (m == null) return '';
            if (m < 1000) return m + ' m';
            return (m / 1000).toLocaleString(numberLocale(), { minimumFractionDigits: 1, maximumFractionDigits: 1 }) + ' km';
        };

        const can = (perm) => {
            // every IC right: te_staff sets _allRights (panel setting "FiveM group with all IC rights")
            if (state.permissions._allRights === true) return true;
            // 'duty' is a normal right, no special case
            return state.permissions[perm] === true;
        };

        // --- Loading states: loading, empty and error exclude each other ---

        // A load path here has TWO steps: the fetch only acknowledges that Lua
        // accepted the call -- the data comes back afterwards as a separate
        // SendNUIMessage. A failure therefore has two faces:
        //   1. the fetch rejects (callback unreachable, resource restarted)
        //   2. the answer simply never arrives (missing right, Lua error, timeout)
        // Case 2 is the common one: the loading flag stayed true and the panel showed
        // "Loading..." forever. The watchdog below turns both into the same error state.
        const LOAD_TIMEOUT_MS = 10000;
        const _loadTimers = {};
        // Loads the server refused only for missing duty (answer with noDuty): run again once duty is on.
        const _dutyRetry = new Set();

        const beginLoad = (key, onFail) => {
            clearTimeout(_loadTimers[key]);
            _loadTimers[key] = setTimeout(() => { delete _loadTimers[key]; onFail(); }, LOAD_TIMEOUT_MS);
        };
        const endLoad = (key) => {
            clearTimeout(_loadTimers[key]);
            delete _loadTimers[key];
        };
        // On close clear all watchdogs -- otherwise one fires while the panel is
        // closed, and the next open shows an error for a load nobody started any more.
        const endAllLoads = () => {
            Object.keys(_loadTimers).forEach(endLoad);
        };

        // --- Navigation ---

        const setPage = (page) => {
            if (TEStaffTools.isToolPage(page)) {
                const tab = toolById(page);
                if (!tab) return;
                // Without a page the tool opens its own UI (and the menu closes for it), as from the hub
                if (!tab.page) { openAdminTool(tab); return; }
                state.activePage = page;
                localStorage.setItem('te_staff.lastPage', page);
                startToolFrame(tab);
                return;
            }
            stopToolFrame();
            state.activePage = page;
            localStorage.setItem('te_staff.lastPage', page);
            if (page === 'staffcenter')    loadStaffCenter();
            if (page === 'vehiclespawner') loadVspData();
            if (page === 'teamchat')       loadTeamChatHistory(state.teamchat.activeType);
            if (page === 'items')          loadItemGive();
        };

        const filterPlayersByJob = (jobName) => {
            state.playerJobFilter = jobName;
            state.selectedPlayerId = null;
            setPage('players');
        };

        // --- Tab pattern (keyboard) ---

        // The visible tabs of the bottom bar, in DOM order. The list depends on
        // the rights and therefore has to be computed: the arrow keys may only
        // reach what is actually there.
        const navTabs = computed(() => {
            const t = [];
            if (can('givevehicle')) t.push('vehiclespawner');
            t.push('players');
            if (can('giveitem')) t.push('items');
            t.push('staffcenter');
            if (tcTabs.value.length > 0) t.push('teamchat');
            if (can('showcoords') || can('devlaser') || can('copyvector') || can('copyheading')) t.push('devtools');
            for (const tab of TEStaffTools.inBar(toolTabs.value)) t.push(tab.id);
            t.push('settings');
            return t;
        });

        // --- Admin tools of other resources in the bottom bar (te_bridge area admin, js/admin-tools.js) ---

        const toolTabs = computed(() => TEStaffTools.tabs(state.adminTools, locale.value, window.TEIcons));
        const toolById = (id) => toolTabs.value.find((tab) => tab.id === id) || null;
        const isToolPage = TEStaffTools.isToolPage;
        // Markup of an icon of the TE UI set; the name was resolved against the set, so nothing foreign is inserted
        const toolIcon = (name) => (window.TEIcons ? TEIcons.get(TEStaffTools.icon(name, TEIcons)) : '');

        const navShown = (id) => navTabs.value.indexOf(id) > -1 && navTabs.value.indexOf(id) < state.navFit;
        const navOverflow = computed(() => (state.navFit >= navTabs.value.length ? [] : navTabs.value.slice(state.navFit)));
        const shownToolTabs = computed(() => toolTabs.value.filter((tab) => navShown(tab.id)));
        const placedTools = (place) => TEStaffTools.placed(toolTabs.value, place);
        const NAV_BUILTIN = {
            vehiclespawner: ['ui.app.fahrzeuge', 'car'], players: ['ui.app.spieler', 'people'], items: [null, 'box', 'Items'],
            staffcenter: [null, 'receipt', 'Staff Center'], teamchat: [null, 'chat', 'Team Chat'],
            devtools: [null, 'wrench', 'Dev Tools'],
            settings: ['ui.app.einstellungen', 'gear'],
        };
        const navTitle = (id) => {
            const tab = toolById(id);
            if (tab) return tab.title;
            const b = NAV_BUILTIN[id];
            return b ? (b[0] ? t(b[0]) : b[2]) : id;
        };
        const navIcon = (id) => {
            const tab = toolById(id);
            return tab ? tab.icon : (NAV_BUILTIN[id] ? NAV_BUILTIN[id][1] : TEStaffTools.FALLBACK_ICON);
        };

        // The bar never wraps: render every tab once, measure, keep as many as fit next to "More"
        const NAV_MORE_WIDTH = 96;
        function measureNav() {
            state.navFit = Infinity;
            nextTick(() => {
                const bar = document.querySelector('.bottom-nav-bar');
                const nav = bar && bar.querySelector('.bottom-nav');
                if (!nav) return;
                const widths = Array.from(nav.children).filter((el) => el.classList.contains('nav-tab')).map((el) => el.offsetWidth);
                const style = getComputedStyle(nav);
                const gap = parseFloat(style.columnGap) || 0;
                const room = bar.clientWidth - (parseFloat(style.paddingLeft) || 0) - (parseFloat(style.paddingRight) || 0) - 24;
                const n = TEStaffTools.fit(widths, room, NAV_MORE_WIDTH, gap);
                state.navFit = n >= widths.length ? Infinity : Math.max(1, n);
            });
        }
        window.addEventListener('resize', () => { if (state.panelOpen) measureNav(); });
        document.addEventListener('mousedown', (e) => {
            if (state.navMoreOpen && !(e.target.closest && e.target.closest('.nav-more'))) state.navMoreOpen = false;
        });

        // The page of a tool lives in a frame of its own resource; it talks to the menu only by postMessage, and only
        // messages from that frame and that origin count (TEStaffTools.accept). Contract: docs/bridge-api.md#admin-tools
        const TOOL_READY_MS = 10000;
        let toolTimer = null, toolReloads = 0;
        function stopToolFrame() {
            if (toolTimer) { clearTimeout(toolTimer); toolTimer = null; }
            state.toolFrame = { key: '', src: '', origin: '', title: '', state: 'idle', error: '' };
        }
        function startToolFrame(tab) {
            stopToolFrame();
            toolReloads += 1;
            state.toolFrame = {
                key: tab.key, origin: tab.origin, title: tab.title, state: 'loading', error: '',
                src: TEStaffTools.frameUrl(tab.page, locale.value, tab.key) + '&r=' + toolReloads,
            };
            toolTimer = setTimeout(() => {
                toolTimer = null;
                if (state.toolFrame.state === 'loading') {
                    state.toolFrame.state = 'error';
                    state.toolFrame.error = t('js.admin_tool_timeout');
                }
            }, TOOL_READY_MS);
        }
        const reloadToolFrame = () => {
            const tab = toolById(state.activePage);
            if (tab && tab.page) startToolFrame(tab);
        };
        function toolFrameWindow() {
            const frame = document.querySelector('.admin-tool-frame');
            return frame ? frame.contentWindow : null;
        }
        function postToTool(message) {
            const win = toolFrameWindow();
            if (win && state.toolFrame.origin) win.postMessage(message, state.toolFrame.origin);
        }
        function onToolMessage(event) {
            if (!TEStaffTools.accept(event, toolFrameWindow(), state.toolFrame.origin)) return;
            const kind = event.data.teAdmin;
            if (kind === 'ready') {
                if (toolTimer) { clearTimeout(toolTimer); toolTimer = null; }
                state.toolFrame.state = 'ready';
                postToTool({ teAdmin: 'init', host: 'te_staff', lang: locale.value, theme: embedTheme.theme, scheme: embedTheme.scheme, tokens: embedTheme.tokens });
                const frame = document.querySelector('.admin-tool-frame');
                if (frame) frame.focus();
            } else if (kind === 'close') {
                closePanel();
            } else if (kind === 'hide' && !state.toolHidden) {
                state.toolHidden = true;
                fetch('https://' + RESOURCE_NAME + '/toolHide', { method: 'POST', body: JSON.stringify({}) }).catch(() => {});
            } else if (kind === 'show' && state.toolHidden) {
                state.toolHidden = false;
                fetch('https://' + RESOURCE_NAME + '/toolShow', { method: 'POST', body: JSON.stringify({}) }).catch(() => {});
                const frame = document.querySelector('.admin-tool-frame');
                if (frame) frame.focus();
            }
        }
        watch(locale, (lang) => {
            if (state.toolFrame.state === 'ready') postToTool({ teAdmin: 'locale', lang });
            if (state.panelOpen) measureNav();
        });
        // A new list from the server (open, adminToolsChanged, resource stop): a shown tool that is gone closes
        function applyAdminTools(list) {
            state.adminTools = Array.isArray(list) ? list : [];
            if (TEStaffTools.isToolPage(state.activePage) && !toolById(state.activePage)) {
                stopToolFrame();
                state.activePage = 'staffcenter';
                loadStaffCenter();
                if (state.panelOpen) showToast(t('js.admin_tool_gone'), 'error');
            } else if (TEStaffTools.isToolPage(state.activePage) && state.toolFrame.state === 'ready') {
                // rights or duty changed: the page asks again for what it may show
                postToTool({ teAdmin: 'refresh' });
            }
            if (state.panelOpen) measureNav();
        }

        // IDs of the chats this admin may use, in the configured order
        const tcTabs = computed(() =>
            state.teamchat.chats.filter((c) => can(c.permission)).map((c) => c.id));

        const tcLabel = (id) => {
            const chat = state.teamchat.chats.find((c) => c.id === id);
            return chat ? chat.label : id;
        };

        const tcMessages = (id) => state.teamchat.messages[id] || [];

        // Tab pattern per WAI-ARIA: only the active tab is in the tab order,
        // arrow keys switch (Home/End to the edges). Focus moves along -- otherwise
        // it would sit on an element that got `tabindex="-1"` and the next key press
        // would go nowhere.
        const moveTabFocus = (e, items, current, apply, containerSelector) => {
            const dir = { ArrowRight: 1, ArrowDown: 1, ArrowLeft: -1, ArrowUp: -1 };
            let next = null;
            if (Object.prototype.hasOwnProperty.call(dir, e.key)) {
                const i = items.indexOf(current);
                if (i === -1) return;
                next = items[(i + dir[e.key] + items.length) % items.length];
            } else if (e.key === 'Home') {
                next = items[0];
            } else if (e.key === 'End') {
                next = items[items.length - 1];
            }
            if (next == null || next === current) return;
            e.preventDefault();
            apply(next);
            nextTick(() => {
                const el = document.querySelector(containerSelector + ' [role="tab"][aria-selected="true"]');
                if (el) el.focus();
            });
        };

        const onNavTabKey = (e) => moveTabFocus(e, navTabs.value.filter(navShown), state.activePage, setPage, '.bottom-nav');
        const onTcTabKey  = (e) => moveTabFocus(e, tcTabs.value, state.teamchat.activeType, setTeamChatType, '.tc-type-tabs');

        // --- Panel ---

        const closePanel = () => {
            state.pedPickerOpen = false;
            fetch('https://' + RESOURCE_NAME + '/closePanel', { method: 'POST', body: JSON.stringify({}) });
        };

        // --- Custom Prompt ---

        const showPrompt = (title, placeholder = '', defaultValue = '') => {
            return new Promise((resolve) => {
                state.prompt.title       = title;
                state.prompt.placeholder = placeholder;
                state.prompt.value       = defaultValue;
                state.prompt.resolve     = resolve;
                state.prompt.visible     = true;
                nextTick(() => {
                    const input = document.getElementById('prompt-input');
                    if (input) input.focus();
                });
            });
        };

        const confirmPrompt = () => {
            const val = state.prompt.value.trim();
            state.prompt.visible = false;
            if (state.prompt.resolve) state.prompt.resolve(val || null);
            state.prompt.resolve = null;
        };

        const cancelPrompt = () => {
            state.prompt.visible = false;
            if (state.prompt.resolve) state.prompt.resolve(null);
            state.prompt.resolve = null;
        };

        const onPromptKey = (e) => {
            if (e.key === 'Enter')  confirmPrompt();
            if (e.key === 'Escape') cancelPrompt();
        };

        // ---- Quick Menu Modal ----

        const qmModalConfirm = () => {
            const val = state.qmModal.value.trim();
            if (!val) return;
            fetch('https://' + RESOURCE_NAME + '/qmModalSubmit', {
                method: 'POST',
                body: JSON.stringify({ type: state.qmModal.type, value: val })
            });
            state.qmModal.visible = false;
            state.qmModal.value   = '';
        };

        const qmModalCancel = () => {
            fetch('https://' + RESOURCE_NAME + '/qmModalCancel', {
                method: 'POST',
                body: JSON.stringify({})
            });
            state.qmModal.visible = false;
            state.qmModal.value   = '';
        };

        const onQmModalKey = (e) => {
            if (e.key === 'Enter')  qmModalConfirm();
            if (e.key === 'Escape') qmModalCancel();
        };

        // --- Player selection ---

        const selectPlayer = (id) => {
            if (state.selectedPlayerId === id) {
                state.selectedPlayerId = null;
            } else {
                state.selectedPlayerId = id;
                state.selectedTab      = 'actions';
                state.playerVehicles   = [];
                state.moneyBalances    = { cash: null, bank: null, black_money: null };
                state.moneyInputs      = { cash: '', bank: '', black_money: '' };
                state.moneyLoading     = false;
                state.moneyError       = null;
                state.vehicleLoading   = false;
                state.vehicleError     = null;
                endLoad('money');
                endLoad('vehicles');
                // Harmless: the row already shows name, ID and ping from the player
                // list; this call only adds job, health and armour and nobody visibly waits
                // for it. The next health poll (4 s) fetches the same values anyway.
                fetch('https://' + RESOURCE_NAME + '/requestPlayerDetail', {
                    method: 'POST',
                    body: JSON.stringify({ token: state.token, targetId: id })
                }).catch(() => {});
            }
        };

        const loadTrollCatalog = () => {
            state.troll.error = null;
            fetch('https://' + RESOURCE_NAME + '/trollCatalog', { method: 'POST', body: '{}' })
                .then(r => r.json())
                .then(data => {
                    state.troll.groups  = data.groups  || [];
                    state.troll.effects = data.effects || [];
                })
                .catch(() => { state.troll.error = t('js.troll_load_failed'); });
        };

        const TROLL_TONES = { visual: 'tool', physical: 'move', control: 'control' };

        const trollGroups = computed(() => state.troll.groups
            .filter(g => can(g.right))
            .map(g => ({
                ...g,
                tone:    TROLL_TONES[g.id],
                effects: state.troll.effects.filter(e => e.group === g.id),
            })));

        const trollActive = computed(() => state.troll.active
            .filter(a => a.target === state.selectedPlayerId)
            .map(a => {
                const fx = state.troll.effects.find(e => e.id === a.effect);
                return {
                    effect:  a.effect,
                    label:   fx ? fx.label : a.effect,
                    seconds: Math.max(0, Math.ceil((a.endsAt - state.troll.now) / 1000)),
                };
            }));

        let trollTimer = null;
        const applyTrollState = (active) => {
            const now = Date.now();
            state.troll.now    = now;
            state.troll.active = (active || []).map(a => ({ ...a, endsAt: now + a.remaining * 1000 }));
            clearInterval(trollTimer);
            if (state.troll.active.length) {
                trollTimer = setInterval(() => { state.troll.now = Date.now(); }, 1000);
            }
        };

        const trollStart = (fx) => {
            doAction('troll', { effect: fx.id, duration: Number(state.troll.durations[fx.id]) || fx.default });
        };

        const setPlayerTab = (tab) => {
            state.selectedTab = tab;
            if (tab === 'vehicles' && state.playerVehicles.length === 0) {
                loadPlayerVehicles();
            }
            if (tab === 'money') {
                loadMoneyData();
            }
            if (tab === 'troll' && !state.troll.effects.length) {
                loadTrollCatalog();
            }
        };

        // --- Player actions ---

        const SELF_ACTIONS = ['announcement', 'qmAnnounceJob', 'reviveAll', 'reviveArea', 'healAll', 'healArea', 'armorArea', 'noclip', 'godmode', 'invisible',
                              'showcoords', 'devlaser', 'copyvector', 'copyheading', 'propeditor',
                              'armor', 'gastankall', 'cleararea', 'clearvehicles', 'kickall', 'duty', 'qmAnnounce'];

        const doAction = (action, payload = {}) => {
            if (!state.selectedPlayerId && !SELF_ACTIONS.includes(action)) return;
            fetch('https://' + RESOURCE_NAME + '/doAction', {
                method: 'POST',
                body: JSON.stringify({
                    token:    state.token,
                    action:   action,
                    targetId: state.selectedPlayerId,
                    payload:  payload,
                })
            });
        };

        const promptAndAction = async (action, label) => {
            const reason = await showPrompt(t('js.reason_for', { action: label }), t('js.reason_hint'));
            if (reason === null) return;
            doAction(action, { reason });
        };

        const openSanctionModal = (action) => {
            return new Promise((resolve) => {
                state.sanctionModal.action     = action;
                state.sanctionModal.reason     = '';
                state.sanctionModal.duration   = '';
                state.sanctionModal.verbal     = false;
                state.sanctionModal.notifyUser = true;
                state.sanctionModal.resolve    = resolve;
                state.sanctionModal.visible    = true;
                nextTick(() => {
                    const el = document.getElementById('sanction-reason-input');
                    if (el) el.focus();
                });
            });
        };

        const confirmSanctionModal = () => {
            const m = state.sanctionModal;
            if (!m.reason.trim()) return;
            m.visible = false;
            if (m.resolve) m.resolve({
                reason:     m.reason.trim(),
                duration:   m.duration ? parseInt(m.duration) : null,
                verbal:     m.verbal,
                notifyUser: m.notifyUser,
            });
            m.resolve = null;
        };

        const cancelSanctionModal = () => {
            state.sanctionModal.visible = false;
            if (state.sanctionModal.resolve) state.sanctionModal.resolve(null);
            state.sanctionModal.resolve = null;
        };

        const onSanctionModalKey = (e) => {
            if (e.key === 'Escape') cancelSanctionModal();
        };

        const openAnnounceModal = (type, title) => {
            return new Promise((resolve) => {
                state.announceModal.type     = type;
                state.announceModal.title    = title;
                state.announceModal.message  = '';
                state.announceModal.job      = '';
                state.announceModal.duration = 20;
                state.announceModal.resolve  = resolve;
                state.announceModal.visible  = true;
                nextTick(() => {
                    const el = document.getElementById('announce-message-input');
                    if (el) el.focus();
                });
            });
        };

        const confirmAnnounceModal = () => {
            const m = state.announceModal;
            if (!m.message.trim()) return;
            if (m.type === 'jobAnnounce' && !m.job.trim()) return;
            m.visible = false;
            if (m.resolve) m.resolve({ message: m.message.trim(), job: m.job.trim(), duration: m.duration });
            m.resolve = null;
        };

        const cancelAnnounceModal = () => {
            state.announceModal.visible = false;
            if (state.announceModal.resolve) state.announceModal.resolve(null);
            state.announceModal.resolve = null;
        };

        const onAnnounceModalKey = (e) => {
            if (e.key === 'Escape') cancelAnnounceModal();
        };

        const promptWarn = async () => {
            const result = await openSanctionModal('warn');
            if (!result) return;
            doAction('warn', { reason: result.reason, verbal: result.verbal, notifyUser: result.notifyUser });
        };

        const promptBan = async () => {
            const result = await openSanctionModal('ban');
            if (!result) return;
            doAction('ban', { reason: result.reason, duration: result.duration, notifyUser: result.notifyUser });
        };

        const promptSendPm = async () => {
            const result = await openAnnounceModal('sendpm', t('js.send_pm'));
            if (!result) return;
            doAction('sendpm', { message: result.message, duration: result.duration });
        };

        // Dimension = routing bucket. Checked here only so a typo gets a message right away --
        // the binding check (right, range) is in server/menu/actions/player.lua.
        const MAX_DIMENSION = 65535;
        const promptSetDimension = async () => {
            const p = state.players.find(p => p.id === state.selectedPlayerId);
            const current = p && Number.isInteger(p.dimension) ? p.dimension : null;
            const title = current === null ? t('js.dimension_set') : t('js.dimension_set_current', { current });
            const raw = await showPrompt(title, t('js.dimension_hint', { max: MAX_DIMENSION }));
            if (raw === null) return;
            const bucket = /^\d{1,5}$/.test(raw) ? parseInt(raw, 10) : NaN;
            if (isNaN(bucket) || bucket > MAX_DIMENSION) {
                showToast(t('js.dimension_invalid', { max: MAX_DIMENSION }), 'error');
                return;
            }
            doAction('setdimension', { bucket });
        };

        const promptReviveArea = async () => {
            const input = await showPrompt(t('js.revive_area'), t('js.radius_hint'));
            if (input === null) return;
            const radius = parseFloat(input);
            if (isNaN(radius) || radius <= 0) return;
            doAction('reviveArea', { radius });
        };

        const promptHealArea = async () => {
            const input = await showPrompt(t('js.heal_area'), t('js.radius_hint'));
            if (input === null) return;
            const radius = parseFloat(input);
            if (isNaN(radius) || radius <= 0) return;
            doAction('healArea', { radius });
        };

        const promptArmorArea = async () => {
            const input = await showPrompt(t('js.armor_area'), t('js.radius_hint'));
            if (input === null) return;
            const radius = parseFloat(input);
            if (isNaN(radius) || radius <= 0) return;
            doAction('armorArea', { radius });
        };

        const promptClearArea = async () => {
            const input = await showPrompt(t('js.clear_area_title'), t('js.radius_5_50'), '15');
            if (input === null) return;
            const radius = Math.min(50, Math.max(5, parseFloat(input)));
            if (isNaN(radius)) return;
            doAction('cleararea', { radius });
        };

        const promptClearVehicles = async () => {
            const input = await showPrompt(t('js.clear_vehicles_title'), t('js.radius_5_50'), '15');
            if (input === null) return;
            const radius = Math.min(50, Math.max(5, parseFloat(input)));
            if (isNaN(radius)) return;
            doAction('clearvehicles', { radius });
        };

        const promptAnnounceJob = async () => {
            const result = await openAnnounceModal('jobAnnounce', t('js.job_announcement'));
            if (!result) return;
            doAction('qmAnnounceJob', { job: result.job.toLowerCase(), message: result.message, duration: result.duration });
        };

        const promptAnnouncement = async () => {
            const result = await openAnnounceModal('announcement', t('js.send_announcement'));
            if (!result) return;
            doAction('announcement', { message: result.message, duration: result.duration });
        };

        // --- Item picker (replaces the free text modal) ---
        // Two-step load path: `requestItemList` only acknowledges, the data comes as NUI message
        // `itemListData`. Hence catch AND watchdog. The catalog is fetched once per menu session;
        // when removing, the player's amounts are added fresh every time.
        const loadItemPicker = () => {
            const p = state.itemPicker;
            const needCatalog = !state.itemCatalogLoaded;
            const needOwned   = p.mode === 'remove';
            p.error = null;
            if (!needCatalog && !needOwned) { p.loading = false; return; }
            p.loading = true;
            const fail = () => {
                p.loading = false;
                p.error   = needOwned
                    ? t('js.items_owned_failed')
                    : t('js.item_list_failed');
            };
            beginLoad('itemList', fail);
            fetch('https://' + RESOURCE_NAME + '/requestItemList', {
                method: 'POST',
                body: JSON.stringify({ targetId: needOwned ? p.targetId : null, withCatalog: needCatalog }),
            }).catch(() => { endLoad('itemList'); fail(); });
        };

        const openItemPicker = (mode) => {
            const p = state.itemPicker;
            if (mode !== 'self' && !state.selectedPlayerId) return;
            p.mode      = mode;
            p.targetId  = mode === 'self' ? null : state.selectedPlayerId;
            p.search    = '';
            p.selected  = null;
            p.count     = '1';
            p.owned     = null;
            p.onlyOwned = true;
            p.visible   = true;
            loadItemPicker();
            nextTick(() => {
                const input = document.getElementById('item-picker-search');
                if (input) input.focus();
            });
        };

        const closeItemPicker = () => {
            const p = state.itemPicker;
            if (!p.visible) return;
            p.visible = false;
            p.loading = false;
            endLoad('itemList');
            // Opened from the Quick Menu the window holds NUI focus. Lua returns it when no
            // panel is open -- without that the player would be stuck with the cursor.
            fetch('https://' + RESOURCE_NAME + '/itemPickerClosed', { method: 'POST', body: '{}' })
                .catch(() => showToast(t('js.focus_failed'), 'error'));
        };

        const selectPickerItem = (item) => {
            const p = state.itemPicker;
            p.selected = item;
            const have = itemPickerOwned(item.name);
            if (p.mode === 'remove' && have > 0 && (parseInt(p.count) || 1) > have) p.count = String(have);
        };

        const confirmItemPicker = () => {
            const p = state.itemPicker;
            if (!p.selected || p.loading) return;
            let count = parseInt(p.count);
            if (!(count >= 1)) return;
            const item     = p.selected.name;
            const mode     = p.mode;
            const targetId = p.targetId;
            if (mode === 'remove') {
                const have = itemPickerOwned(item);
                if (have > 0) count = Math.min(count, have);
            }
            closeItemPicker();
            if (mode === 'self') {
                fetch('https://' + RESOURCE_NAME + '/giveItemSelf', {
                    method: 'POST', body: JSON.stringify({ item, count }),
                }).catch(() => showToast(t('js.item_request_failed'), 'error'));
            } else if (targetId === state.selectedPlayerId) {
                doAction(mode === 'remove' ? 'deleteitem' : 'giveitem', { item, count });
            }
        };

        // Enter confirms; ESC runs through the global ESC chain (otherwise it would close twice)
        const onItemPickerKey = (e) => {
            if (e.key === 'Enter') confirmItemPicker();
        };

        const promptGiveItem   = () => openItemPicker('give');
        const promptDeleteItem = () => openItemPicker('remove');

        // --- Tab "Items": bulk give ---
        // Catalog = the same server path as the item picker (`requestItemList` -> `itemListData`),
        // with its own watchdog. The player list is a separate request so "Reload" fetches the
        // server state without reopening the panel. Both two-step: catch AND watchdog.
        const loadItemGiveCatalog = (force) => {
            const g = state.itemGive;
            g.catalogError = null;
            if (state.itemCatalogLoaded && !force) { g.catalogLoading = false; return; }
            g.catalogLoading = true;
            const fail = () => {
                g.catalogLoading = false;
                g.catalogError   = t('js.item_list_failed');
            };
            beginLoad('itemGiveCatalog', fail);
            fetch('https://' + RESOURCE_NAME + '/requestItemList', {
                method: 'POST',
                body: JSON.stringify({ targetId: null, withCatalog: true }),
            }).catch(() => { endLoad('itemGiveCatalog'); fail(); });
        };

        const loadItemGiveTargets = () => {
            const g = state.itemGive;
            g.targetsError   = null;
            g.targetsLoading = true;
            const fail = () => {
                g.targetsLoading = false;
                g.targetsError   = t('js.player_list_failed');
            };
            beginLoad('itemGiveTargets', fail);
            fetch('https://' + RESOURCE_NAME + '/requestItemGiveTargets', { method: 'POST', body: '{}' })
                .catch(() => { endLoad('itemGiveTargets'); fail(); });
        };

        // When the tab opens: catalog only if it is still missing in this menu session.
        // "Refresh" (force) fetches it again.
        const loadItemGive = (force) => {
            loadItemGiveCatalog(force === true);
            loadItemGiveTargets();
        };

        const isGiveSelected = (name) => state.itemGive.selected.some(i => i.name === name);

        const toggleGiveItem = (item) => {
            const g = state.itemGive;
            const idx = g.selected.findIndex(i => i.name === item.name);
            if (idx !== -1) { g.selected.splice(idx, 1); return; }
            if (g.selected.length >= ITEM_GIVE_MAX_ITEMS) {
                showToast(t('js.too_many_items', { max: ITEM_GIVE_MAX_ITEMS }), 'error');
                return;
            }
            g.selected.push({ name: item.name, label: item.label || item.name, count: '1' });
        };

        const removeGiveItem = (name) => {
            state.itemGive.selected = state.itemGive.selected.filter(i => i.name !== name);
        };
        const clearGiveItems = () => { state.itemGive.selected = []; };

        // On blur clamp to 1..10000 -- the same limit as MenuShared.clampCount on the server
        const clampGiveCount = (entry) => {
            const n = parseInt(entry.count);
            entry.count = String(Math.min(10000, Math.max(1, isNaN(n) ? 1 : n)));
        };

        const setGiveRecipients = (value) => {
            const g = state.itemGive;
            g.recipients = value;
            if (value === 'players' && !g.playersLoaded && !g.targetsLoading) loadItemGiveTargets();
        };
        const isGiveTarget = (id) => state.itemGive.targets.includes(id);
        const toggleGiveTarget = (id) => {
            const g = state.itemGive;
            g.targets = isGiveTarget(id) ? g.targets.filter(t => t !== id) : [...g.targets, id];
        };
        const selectVisibleGiveTargets = () => {
            const g = state.itemGive;
            const set = new Set(g.targets);
            itemGiveFilteredPlayers.value.forEach(p => set.add(p.id));
            g.targets = [...set];
        };
        const clearGiveTargets = () => { state.itemGive.targets = []; };

        // While a give runs, one line per recipient arrives after ~200 ms. If none comes for 10 seconds
        // the run broke off (resource restarted, connection lost) -- then NO "Retry": part of it may
        // already be given, only the log shows that.
        const _itemGiveStalled = () => {
            const g = state.itemGive;
            g.running  = false;
            g.runError = g.progress.length
                ? t('js.give_stalled')
                : t('js.give_no_answer');
        };

        const startItemGive = async () => {
            const g = state.itemGive;
            if (!canStartItemGive.value) return;
            // "All players" gives to the whole server with one click — like clearing an inventory it needs
            // a typed confirmation. Check again afterwards: the selection may have changed or a run may have
            // started during the prompt.
            if (g.recipients === 'all') {
                const confirm = await showPrompt(t('js.give_all_confirm'), t('js.confirm_hint', { word: t('js.confirm_word') }));
                if (!confirm || confirm.toLowerCase() !== t('js.confirm_word')) return;
                if (g.recipients !== 'all' || !canStartItemGive.value) return;
            }
            g.selected.forEach(clampGiveCount);
            const runId = Date.now().toString(36) + Math.random().toString(36).slice(2, 8);
            g.running  = true;
            g.runId    = runId;
            g.total    = 0;
            g.progress = [];
            g.summary  = null;
            g.runError = null;
            beginLoad('itemGive', _itemGiveStalled);
            fetch('https://' + RESOURCE_NAME + '/itemGiveStart', {
                method: 'POST',
                body: JSON.stringify({
                    runId,
                    mode:       g.mode,
                    recipients: g.recipients,
                    items:      g.selected.map(i => ({ name: i.name, count: parseInt(i.count) })),
                    targets:    g.recipients === 'players' ? g.targets : [],
                    radius:     g.recipients === 'radius' ? itemGiveRadiusValue() : null,
                }),
            }).catch(() => {
                endLoad('itemGive');
                g.running  = false;
                g.runError = t('js.give_start_failed');
            });
        };

        const clearItemGiveProgress = () => {
            const g = state.itemGive;
            if (g.running) return;
            g.progress = [];
            g.summary  = null;
            g.runError = null;
            g.total    = 0;
        };

        const itemGiveStatus = (status) => ITEM_GIVE_STATUS[status] || ITEM_GIVE_STATUS.error;

        // --- Bundle window (te_bundle) ---
        // Every action has two steps (callback acknowledges, answer comes as `bundleData`) --
        // hence catch AND watchdog. At least 300 ms between two actions: the server rate limit
        // `bundleAction` (250 ms) would silently drop a faster click, and the UI would show
        // "working" until the watchdog.
        const BUNDLE_MIN_GAP_MS = 300;
        let _bundleSentAt = 0;

        const _bundleReleasePending = () => {
            const wait = Math.max(0, BUNDLE_MIN_GAP_MS - (Date.now() - _bundleSentAt));
            setTimeout(() => { state.bundle.pending = false; }, wait);
        };

        const sendBundleAction = (action, name, count) => {
            const b = state.bundle;
            if (!b.visible || b.pending) return;
            b.pending = true;
            b.notice  = null;
            _bundleSentAt = Date.now();
            const fail = () => {
                b.pending = false;
                b.notice  = { text: t('js.bundle_no_answer'), type: 'error' };
            };
            beginLoad('bundle', fail);
            fetch('https://' + RESOURCE_NAME + '/bundleAction', {
                method: 'POST',
                body: JSON.stringify({ slot: b.slot, bundleId: b.bundleId, action, name, count }),
            }).catch(() => { endLoad('bundle'); fail(); });
        };

        const bundleAmount = (entry) => {
            const n = parseInt(state.bundle.amounts[entry.name]);
            return Math.min(entry.count, Math.max(1, isNaN(n) ? entry.count : n));
        };

        const takeBundleItem       = (entry) => sendBundleAction('take', entry.name, bundleAmount(entry));
        const takeAllBundle        = () => sendBundleAction('takeAll');
        const askDestroyBundle     = () => { state.bundle.confirmDestroy = true; };
        const cancelDestroyBundle  = () => { state.bundle.confirmDestroy = false; };
        const confirmDestroyBundle = () => {
            state.bundle.confirmDestroy = false;
            sendBundleAction('destroy');
        };

        const closeBundle = () => {
            const b = state.bundle;
            if (!b.visible) return;
            b.visible        = false;
            b.confirmDestroy = false;
            b.pending        = false;
            endLoad('bundle');
            // Harmless: if the call fails the resource is gone -- then `onResourceStop`
            // in client/core/state.lua returns focus anyway. A toast would not even be visible
            // for normal players (toasts belong to the admin panel).
            fetch('https://' + RESOURCE_NAME + '/bundleClosed', { method: 'POST', body: '{}' }).catch(() => {});
        };

        const formatBundleDate = (ts) => {
            if (!ts) return '';
            const d = new Date(ts * 1000);
            if (isNaN(d)) return '';
            return d.toLocaleString(numberLocale(), { day: '2-digit', month: '2-digit', year: 'numeric', hour: '2-digit', minute: '2-digit' });
        };

        const promptChangeMoney = async () => {
            const amountRaw = await showPrompt(t('js.money_amount'), t('js.money_amount_hint'));
            if (amountRaw === null) return;
            const amount = parseInt(amountRaw);
            if (isNaN(amount)) return;
            const account = await showPrompt(t('js.money_account'), 'bank | cash | black_money');
            if (!account) return;
            doAction('changemoney', { amount, account: account.trim() });
        };

        const doMoneyAction = (account, type) => {
            const raw = state.moneyInputs[account];
            const amount = parseInt(raw);
            if (isNaN(amount) || amount < 0) return;
            if (type === 'add') {
                if (amount === 0) return;
                doAction('changemoney', { amount, account });
            } else if (type === 'remove') {
                if (amount === 0) return;
                doAction('changemoney', { amount: -amount, account });
            } else if (type === 'set') {
                doAction('setmoney', { amount, account });
            }
            state.moneyInputs[account] = '';
        };

        // --- Job picker (replaces the free text modal "police 2") ---
        // Two steps: `requestJobPicker` only acknowledges, the data comes as NUI message
        // `jobPickerData`. Hence catch AND watchdog. Every open loads fresh: employments
        // belong to the player, and jobs/grades change in the "Jobs" tab.
        const loadJobPicker = () => {
            const p = state.jobPicker;
            p.error   = null;
            p.loading = true;
            const fail = () => {
                p.loading = false;
                p.error   = t('js.job_picker_failed');
            };
            beginLoad('jobPicker', fail);
            fetch('https://' + RESOURCE_NAME + '/requestJobPicker', {
                method: 'POST', body: JSON.stringify({ targetId: p.targetId }),
            }).catch(() => { endLoad('jobPicker'); fail(); });
        };

        const promptChangeJob = () => {
            if (!state.selectedPlayerId) return;
            const p = state.jobPicker;
            p.targetId = state.selectedPlayerId;
            p.search   = '';
            p.jobs     = [];
            p.employed = [];
            p.active   = null;
            p.selected = null;
            p.grade    = null;
            p.visible  = true;
            loadJobPicker();
            nextTick(() => {
                const input = document.getElementById('job-picker-search');
                if (input) input.focus();
            });
        };

        const closeJobPicker = () => {
            const p = state.jobPicker;
            p.visible = false;
            p.loading = false;
            endLoad('jobPicker');
        };

        // Preselect the grade the player already has in this job, otherwise the lowest.
        const selectPickerJob = (job) => {
            const p = state.jobPicker;
            p.selected = job;
            const have = jobPickerEmployedGrade(job.name);
            if (have !== null && job.grades.some(g => g.grade === have)) p.grade = have;
            else if (p.active && p.active.name === job.name) p.grade = p.active.grade;
            else p.grade = job.grades.length ? job.grades[0].grade : null;
        };

        const confirmJobPicker = () => {
            if (!jobPickerReady.value) return;
            const p = state.jobPicker;
            const job = p.selected.name, grade = p.grade, targetId = p.targetId;
            closeJobPicker();
            if (targetId === state.selectedPlayerId) doAction('changejob', { job, grade });
        };

        // Enter in the search: exactly one hit -> select it; otherwise confirm when everything is set.
        // ESC runs through the global ESC chain.
        const onJobPickerKey = (e) => {
            if (e.key !== 'Enter') return;
            const list = jobPickerJobs.value;
            if (list.length === 1 && (!state.jobPicker.selected || state.jobPicker.selected.name !== list[0].name)) {
                selectPickerJob(list[0]);
            } else {
                confirmJobPicker();
            }
        };

        // Faction ban (te_jobs). After success `actionSuccess` reloads the player details so the
        // tile switches between "set" and "lift".
        // Limits from the settings of te_jobs (playerDetail.frakBanDays), otherwise 365/5 as before.
        const promptFrakBan = async () => {
            const limits = (selectedPlayer.value && selectedPlayer.value.frakBanDays) || {};
            const max = Number(limits.max) || 365;
            const suggested = Number(limits.default) || 5;
            const raw = await showPrompt(t('js.faction_ban_set'), t('js.faction_ban_days', { max, default: suggested }));
            if (raw === null) return;
            const days = raw.trim() === '' ? suggested : (/^\d{1,4}$/.test(raw.trim()) ? parseInt(raw.trim(), 10) : NaN);
            if (isNaN(days) || days < 1 || days > max) {
                showToast(t('js.faction_ban_days_invalid', { max }), 'error');
                return;
            }
            doAction('fraksperre', { days });
        };

        const promptFrakBanRemove = async () => {
            const confirm = await showPrompt(t('js.faction_ban_remove'), t('js.confirm_hint', { word: t('js.confirm_word') }));
            if (!confirm || confirm.toLowerCase() !== t('js.confirm_word')) return;
            doAction('fraksperreremove');
        };

        // Final: the plate has to be typed to confirm.
        const deleteVehicleFromDb = async (plate) => {
            if (!state.selectedPlayerId) return;
            const typed = await showPrompt(t('js.delete_vehicle', { plate }), t('js.plate_confirm_hint'));
            if (typed === null) return;
            if (typed.trim().toUpperCase() !== String(plate).trim().toUpperCase()) {
                showToast(t('js.plate_mismatch'), 'error');
                return;
            }
            fetch('https://' + RESOURCE_NAME + '/deleteVehicle', {
                method: 'POST',
                body: JSON.stringify({ targetId: state.selectedPlayerId, plate })
            });
            setTimeout(() => loadPlayerVehicles(), 500);
        };

        const storeVehicleInGarage = (plate) => {
            if (!state.selectedPlayerId) return;
            fetch('https://' + RESOURCE_NAME + '/storeVehicle', {
                method: 'POST',
                body: JSON.stringify({ targetId: state.selectedPlayerId, plate })
            });
            setTimeout(() => loadPlayerVehicles(), 500);
        };

        const teleportToVehicle = (x, y, z, plate) => {
            fetch('https://' + RESOURCE_NAME + '/teleportToVehicle', {
                method: 'POST',
                body: JSON.stringify({ x, y, z, plate })
            });
        };

        const promptGiveVehicle = async (toDB) => {
            const model = await showPrompt(
                toDB ? t('js.give_vehicle_db') : t('js.give_vehicle_temp'),
                t('js.model_hint')
            );
            if (!model) return;
            doAction('givevehicle', { model: model.trim().toLowerCase() });
        };

        const promptGiveVehicleDb = () => {
            const m = state.addCarModal;
            m.ownerOrJob    = state.selectedPlayerId ? String(state.selectedPlayerId) : '';
            m.model         = '';
            m.vehType       = 'car';
            m.plate         = '';
            m.nickname      = '';
            m.garageId      = '';
            m.garages       = [];
            m.garageSource  = 'list';
            m.garageNames   = [];
            m.optsError     = null;
            m.loadingOpts   = true;
            m.visible       = true;
            loadAddCarOptions();
        };

        const loadAddCarOptions = () => {
            const m = state.addCarModal;
            m.optsError   = null;
            m.loadingOpts = true;
            fetch('https://' + RESOURCE_NAME + '/requestAddCarOptions', {
                method: 'POST', body: JSON.stringify({})
            }).then(r => r.json()).then(d => {
                m.garages      = d.garages || [];
                m.garageSource = d.source || 'list';
                m.garageNames  = d.names || [];
                m.loadingOpts  = false;
            }).catch(() => {
                // Without a garage list the vehicle can only go to the default garage --
                // that has to be stated, otherwise the admin wonders about an empty select.
                m.loadingOpts = false;
                m.optsError   = t('js.garages_failed');
            });
        };

        // Garages matching the vehicle type. The garage script filters strictly by
        // garage type when taking a vehicle out -- a boat in a "car" garage would be
        // unreachable for the player.
        const addCarGarages = () => {
            const m = state.addCarModal;
            return (m.garages || []).filter(g => g.type === m.vehType);
        };

        // Drop the selection as soon as it no longer fits the filtered list
        const onAddCarGarageScopeChange = () => {
            const m = state.addCarModal;
            if (m.garageSource === 'list' && m.garageId && !addCarGarages().some(g => g.name === m.garageId)) {
                m.garageId = '';
            }
        };

        const confirmAddCarModal = () => {
            const m = state.addCarModal;
            const model = m.model.trim().toLowerCase();
            if (!model) return;
            doAction('givevehicledb', {
                ownerOrJob: m.ownerOrJob,
                model:      model,
                vehType:    m.vehType,
                plate:      m.plate.trim().toUpperCase(),
                garageId:   m.garageSource === 'none' ? '' : String(m.garageId || '').trim(),
                nickname:   m.nickname.trim(),
            });
            m.visible = false;
        };

        const cancelAddCarModal = () => { state.addCarModal.visible = false; };

        const promptClearInventory = async () => {
            const confirm = await showPrompt(t('js.clear_inventory_confirm'), t('js.confirm_hint', { word: t('js.confirm_word') }));
            if (!confirm || confirm.toLowerCase() !== t('js.confirm_word')) return;
            doAction('clearinventory', {});
        };

        const promptKickAll = async () => {
            const c1 = await showPrompt(t('js.kick_all_confirm'), t('js.kick_all_hint'));
            if (!c1 || c1.toLowerCase() !== 'kickall') return;
            const reason = await showPrompt(t('js.kick_reason'), t('js.reason_hint'));
            doAction('kickall', { reason: reason || t('js.kick_all_default') });
        };

        // --- Dev Tools ---

        const toggleNoclip = () => {
            state.noclipActive = !state.noclipActive;
            doAction('noclip', { active: state.noclipActive });
        };

        const toggleGodmode = () => {
            state.godmodeActive = !state.godmodeActive;
            doAction('godmode', { active: state.godmodeActive });
        };

        const toggleInvis = () => {
            doAction('invisible', { active: !state.invisActive });
        };

        const toggleShowCoords = () => {
            state.showCoordsActive = !state.showCoordsActive;
            doAction('showcoords', { active: state.showCoordsActive });
        };

        const toggleDevLaser = () => {
            state.devLaserActive = !state.devLaserActive;
            doAction('devlaser', { active: state.devLaserActive });
        };

        const copyVector = (with4d) => {
            doAction('copyvector', { with4d: !!with4d });
        };

        const copyHeading = () => {
            doAction('copyheading', {});
        };

        // --- Read-only inventory ---

        const deleteItemFromInv = async (item) => {
            if (!can('deleteitem') || !state.selectedPlayerId) return;
            const countStr = await showPrompt(t('js.remove_item', { item: item.label || item.name }), t('js.remove_item_hint', { count: item.count }));
            if (countStr === null) return;
            const c = Math.min(parseInt(countStr) || 1, item.count);
            if (c < 1) return;
            doAction('deleteitem', { item: item.name, count: c });
            setTimeout(() => { if (state.roInventory !== undefined) loadReadOnlyInventory(); }, 500);
        };

        const loadReadOnlyInventory = () => {
            if (!state.selectedPlayerId) return;
            state.roInventory        = null;
            state.roInventoryError   = null;
            state.roInventoryLoading = true;
            const fail = () => {
                state.roInventoryLoading = false;
                state.roInventoryError   = t('js.inventory_failed');
            };
            beginLoad('roInventory', fail);
            fetch(`https://${RESOURCE_NAME}/requestInventory`, {
                method: 'POST',
                headers: { 'Content-Type': 'application/json' },
                body: JSON.stringify({ targetId: state.selectedPlayerId }),
            }).catch(() => { endLoad('roInventory'); fail(); });
        };

        const closeRoInventory = () => {
            endLoad('roInventory');
            state.roInventory        = null;
            state.roInventoryLoading = false;
            state.roInventoryError   = null;
        };

        // --- Dev Laser Buttons ---

        const devLaserDelete = () => {
            fetch(`https://${RESOURCE_NAME}/devLaserDelete`, {
                method: 'POST',
                headers: { 'Content-Type': 'application/json' },
                body: JSON.stringify({}),
            });
        };

        const devLaserDiscordLog = () => {
            fetch(`https://${RESOURCE_NAME}/devLaserDiscordLog`, {
                method: 'POST',
                headers: { 'Content-Type': 'application/json' },
                body: JSON.stringify({}),
            });
            showToast(t('js.log_sent'), 'success');
        };

        // --- Prop Editor ---

        const peSend = (route, body = {}) => {
            fetch(`https://${RESOURCE_NAME}/${route}`, {
                method: 'POST',
                headers: { 'Content-Type': 'application/json' },
                body: JSON.stringify(body),
            });
        };

        const togglePropEditor = async () => {
            if (state.propEditor.active) {
                doAction('propeditor', { active: false });
                return;
            }
            const model = await showPrompt('Prop Editor', t('js.prop_hint'));
            if (model === null || model.trim() === '') return;
            doAction('propeditor', { active: true, model: model.trim() });
        };

        const pePush = () => {
            const p = state.propEditor;
            peSend('propEditorSet', {
                x: parseFloat(p.x) || 0, y: parseFloat(p.y) || 0, z: parseFloat(p.z) || 0,
                rx: parseFloat(p.rx) || 0, ry: parseFloat(p.ry) || 0, rz: parseFloat(p.rz) || 0,
            });
        };

        const peSetBone     = (index) => peSend('propEditorBone', { index: parseInt(index) });
        const peSetMode     = (mode)  => peSend('propEditorMode', { mode });
        const peSetStep     = (index) => peSend('propEditorStep', { mode: state.propEditor.mode, index: parseInt(index) });
        const peCopy        = (full)  => peSend('propEditorCopy', { full: !!full });
        const peReset       = ()      => peSend('propEditorReset');
        const peStop        = ()      => peSend('propEditorStop');
        const peFocusOff    = ()      => peSend('propEditorFocus', { active: false });

        const peChangeModel = () => {
            const m = (state.propEditor.modelInput || '').trim();
            if (m === '') return;
            peSend('propEditorModel', { model: m });
        };

        const peFieldFocus = () => { state.propEditor.editing = true;  };
        const peFieldBlur  = () => { state.propEditor.editing = false; pePush(); };

        // --- Duty ---

        const toggleDuty = () => {
            doAction('duty', {});
        };

        // --- Staff Center ---

        const loadStaffCenter = () => {
            state.staffCenterError = null;
            // Existing data stays on purpose: if the refresh fails the page shows the
            // error with a way out, and a successful second try is back right away.
            const fail = () => {
                state.staffCenterError = t('js.staffcenter_failed');
            };
            beginLoad('staffCenter', fail);
            fetch('https://' + RESOURCE_NAME + '/requestStaffCenter', {
                method: 'POST',
                body: JSON.stringify({})
            }).catch(() => { endLoad('staffCenter'); fail(); });
        };

        // --- Admin tools of other resources (te_bridge area admin) ---

        // The server checks the right again and opens the tool's own UI; the menu closes for it.
        const openAdminTool = (tool) => {
            if (!tool || typeof tool.key !== 'string') return;
            fetch('https://' + RESOURCE_NAME + '/openAdminTool', {
                method: 'POST',
                body: JSON.stringify({ key: tool.key })
            }).catch(() => {});   // the server answers a refusal with actionError; nothing to undo here
        };

        // --- Load vehicles ---

        const loadPlayerVehicles = () => {
            if (!state.selectedPlayerId) return;
            state.vehicleLoading = true;
            state.vehicleError   = null;
            const fail = () => {
                state.vehicleLoading = false;
                state.vehicleError   = t('js.vehicles_failed');
            };
            beginLoad('vehicles', fail);
            fetch('https://' + RESOURCE_NAME + '/requestVehicles', {
                method: 'POST',
                body: JSON.stringify({ targetId: state.selectedPlayerId })
            }).catch(() => { endLoad('vehicles'); fail(); });
        };

        // --- Load balances ---

        const loadMoneyData = () => {
            if (!state.selectedPlayerId) return;
            state.moneyLoading = true;
            state.moneyError   = null;
            const fail = () => {
                state.moneyLoading = false;
                state.moneyError   = t('js.money_failed');
            };
            beginLoad('money', fail);
            fetch('https://' + RESOURCE_NAME + '/requestMoney', {
                method: 'POST',
                body: JSON.stringify({ targetId: state.selectedPlayerId })
            }).catch(() => { endLoad('money'); fail(); });
        };

        // --- Vehicle Spawner ---

        const loadVspData = () => {
            if (state.vspVehicles.length > 0) return;
            state.vspLoading = true;
            state.vspError   = null;
            fetch('https://' + RESOURCE_NAME + '/requestVehicleList', {
                method: 'POST', body: JSON.stringify({})
            }).then(r => r.json()).then(d => {
                state.vspLoading = false;
                if (d.vehicles)   state.vspVehicles   = d.vehicles;
                if (d.categories) state.vspCategories = d.categories;
            }).catch(() => {
                // Without its own state a failure here looked like "no vehicles found"
                // -- a server error was indistinguishable from an empty list.
                state.vspLoading = false;
                state.vspError   = t('js.vehicle_list_failed');
            });
            // Load favourites from localStorage
            try {
                const stored = localStorage.getItem('te_vsp_favorites');
                state.vspFavorites = stored ? JSON.parse(stored) : [];
            } catch(e) { state.vspFavorites = []; }
        };

        const isVspFavorite = (model) => state.vspFavorites.includes(model);

        const toggleVspFavorite = (model) => {
            const idx = state.vspFavorites.indexOf(model);
            if (idx === -1) state.vspFavorites.push(model);
            else            state.vspFavorites.splice(idx, 1);
            try { localStorage.setItem('te_vsp_favorites', JSON.stringify(state.vspFavorites)); } catch(e) {}
        };

        const spawnAdminVehicle = () => {
            if (!state.vspSelected) return;
            fetch('https://' + RESOURCE_NAME + '/spawnAdminVehicle', {
                method: 'POST',
                body: JSON.stringify({ model: state.vspSelected.model, label: state.vspSelected.label })
            });
        };

        const adminVehicleAction = (action) => {
            fetch('https://' + RESOURCE_NAME + '/adminVehicleAction', {
                method: 'POST', body: JSON.stringify({ action })
            });
        };

        const hexToRgb = (hex) => {
            const r = parseInt(hex.slice(1,3), 16);
            const g = parseInt(hex.slice(3,5), 16);
            const b = parseInt(hex.slice(5,7), 16);
            return { r, g, b };
        };

        const applyVehicleColor = () => {
            fetch('https://' + RESOURCE_NAME + '/adminVehicleAction', {
                method: 'POST',
                body: JSON.stringify({
                    action:    'color',
                    primary:   hexToRgb(state.vspColorPicker.primary),
                    secondary: hexToRgb(state.vspColorPicker.secondary),
                })
            });
            state.vspColorPicker.visible = false;
        };

        const applyVspPreset = (color) => {
            state.vspColorPicker.primary = color;
        };

        const onVspCatsWheel = (e) => {
            e.preventDefault();
            e.currentTarget.scrollLeft += e.deltaY + e.deltaX;
        };

        // --- Select ped ---

        const givePedModel = (model) => {
            if (!state.selectedPlayerId) return;
            doAction('giveped', { model });
            showToast(t('js.ped_set', { model }));
        };

        const setWaypoint = (x, y) => {
            fetch('https://' + RESOURCE_NAME + '/setWaypoint', {
                method: 'POST',
                body: JSON.stringify({ x, y })
            });
            showToast(t('js.waypoint_set'));
        };

        const loadPedList = () => {
            state.pedListError = null;
            fetch('https://' + RESOURCE_NAME + '/requestPedList', {
                method: 'POST',
                body: JSON.stringify({})
            }).then(r => r.json()).then(d => {
                if (d && d.peds) state.pedList = d.peds;
            }).catch(() => {
                state.pedListError = t('js.ped_list_failed');
            });
        };

        const openPedPicker = () => {
            state.pedPickerOpen = true;
            state.pedSearch     = '';
            // Silent before: if loading failed at panel start the picker showed an empty
            // grid without a reason.
            if (state.pedList.length === 0 && !state.pedListError) loadPedList();
        };

        const closePedPicker = () => {
            state.pedPickerOpen = false;
        };

        const selectPed = (model) => {
            givePedModel(model);
            closePedPicker();
        };

        // --- Clipboard ---

        const writeClipboard = (str) => {
            let written = false;
            const onCopy = (e) => {
                e.clipboardData.setData('text/plain', str);
                e.preventDefault();
                written = true;
            };
            document.addEventListener('copy', onCopy, true);
            let executed = false;
            try {
                executed = document.execCommand('copy');
            } catch (e) {
                executed = false;
            }
            document.removeEventListener('copy', onCopy, true);
            if (executed && written) return Promise.resolve(true);
            if (!navigator.clipboard || !navigator.clipboard.writeText) return Promise.resolve(false);
            return navigator.clipboard.writeText(str).then(() => true, () => false);
        };

        const copyToClipboard = (text, label) => {
            const str = String(text);
            writeClipboard(str).then((ok) => {
                if (ok) showToast(label || t('js.copied', { text: str }));
                else showToast(t('js.copy_failed'), 'error');
            });
        };

        // --- Toast ---

        const showToast = (message, type = 'success') => {
            const id = Date.now();
            state.toasts.push({ id, message, type });
            setTimeout(() => {
                const idx = state.toasts.findIndex(t => t.id === id);
                if (idx !== -1) state.toasts.splice(idx, 1);
            }, 3500);
        };

        // In-game notice via te_bridge (NUI callback `hudNotify` in client/menu/nui_callbacks.lua).
        // Toasts at the top only exist in the open menu; everything shown without the menu goes here.
        // Empty catch on purpose: if only the notice fails nothing is lost, and an error about a
        // failed notice would be one itself.
        const hudNotify = (payload) => {
            fetch('https://' + RESOURCE_NAME + '/hudNotify', {
                method: 'POST',
                body: JSON.stringify(payload)
            }).catch(() => {});
        };

        // --- NUI Message Handler ---

        // Two layers: the operator theme of the in-game UI (te_bridge, message te:theme) and on top the
        // design the team member picked in the web panel (scheme, corners, accent). Accent 'panel' or an
        // unknown name keeps the operator accent; the named ones are the swatches of the web panel.
        const DESIGN_ACCENTS = {
            crimson: '#ff2d2d', blue: '#60a5fa', green: '#4ade80', purple: '#c084fc',
            orange: '#fb923c', teal: '#2dd4bf', pink: '#f472b6', yellow: '#fbbf24',
        };
        let operatorTheme = TEUI.normalize(null);
        let menuDesign = {};
        let embedTheme = { theme: {}, scheme: 'pure_black', tokens: {} };
        // The accent tones the light scheme turns below, on top of the ones panel.css names.
        const SCHEME_ACCENTS = ['--te-accent', '--te-accent-base', '--te-accent-hi', '--te-accent-text', '--te-accent-ink'];

        // The colours of the scheme as the menu shows them right now. TE UI has no light scheme, so an embedded page
        // gets the values instead of a name it could not resolve.
        function schemeTokens() {
            const shown = getComputedStyle(document.documentElement);
            const tokens = {};
            for (const name of TEStaffTools.schemeNames(document.styleSheets).concat(SCHEME_ACCENTS)) {
                const value = shown.getPropertyValue(name).trim();
                if (value) tokens[name] = value;
            }
            return tokens;
        }

        function applyUiTheme() {
            const d = menuDesign;
            const accent = DESIGN_ACCENTS[d.accent] || operatorTheme.accent;
            const corners = d.corners === 'rounded' || d.corners === 'sharp' ? d.corners : operatorTheme.corners;
            const applied = TEUI.theme(Object.assign({}, operatorTheme, { accent, corners }));
            const root = document.documentElement;
            const scheme = d.theme === 'dark' || d.theme === 'light' ? d.theme : 'pure_black';
            root.setAttribute('data-theme', scheme);
            if (scheme === 'light') {
                // The accent tones are measured against a dark panel; on white the darker solid tone is the
                // one that still reads as text and as a marker.
                const a = TEUI.accentShades(accent);
                for (const name of ['--te-accent', '--te-accent-base', '--te-accent-hi', '--te-accent-text']) {
                    root.style.setProperty(name, a.solid);
                }
                root.style.setProperty('--te-accent-ink', '#ffffff');
            }
            state.uiLogo = TEUI.resolveLogo(applied.logo);
            operatorScale = applied.scale;
            applyUiZoom();
            // The frame sits inside .panel-shell, whose zoom already carries the operator scale into it.
            embedTheme = { theme: Object.assign({}, applied, { scale: 1 }), scheme, tokens: schemeTokens() };
            if (state.toolFrame.state === 'ready') postToTool({ teAdmin: 'theme', theme: embedTheme.theme, scheme, tokens: embedTheme.tokens });
        }

        function applyMenuDesign(d) {
            if (!d) return;
            menuDesign = { theme: d.theme, corners: d.corners, accent: d.accent };
            applyUiTheme();
        }
        applyUiTheme();

        // New address: retry images that failed with the old source.
        function setItemImageBase(base) {
            if (!isAllowedItemImageBase(base) || (base === state.itemImageBase && state.itemImageFromPanel)) return;
            state.itemImageBase = base;
            state.itemImageFromPanel = true;
            state.itemImgFailed = {};
        }
        // Ask on load; later changes arrive as message 'itemImageBase'.
        // Empty catch: without an answer (resource still starting) the default stays, the message follows.
        fetch('https://' + RESOURCE_NAME + '/getItemImageBase', { method: 'POST', body: '{}' })
            .then((r) => r.json())
            .then((d) => setItemImageBase(d && d.base))
            .catch(() => {});

        window.addEventListener('message', (event) => {
            const data = event.data;
            if (data && typeof data === 'object' && typeof data.teAdmin === 'string') { onToolMessage(event); return; }
            // Everything below comes from the te_staff client; a page in a frame has another origin
            if (event.origin && /^https:\/\/cfx-nui-/.test(event.origin) && event.origin !== location.origin) return;

            switch (data.action) {
                case 'adminTools':
                    applyAdminTools(data.tools);
                    break;

                case 'itemImageBase':
                    setItemImageBase(data.base);
                    break;

                case 'setLocale':
                    setLocale(data.locale);
                    break;

                case 'applyDesign':
                    applyMenuDesign({ theme: data.theme, corners: data.corners, accent: data.accent });
                    break;

                case 'te:theme':
                    operatorTheme = TEUI.normalize(data.theme);
                    applyUiTheme();
                    break;

                case 'openPanel':
                    setLocale(data.locale);
                    applyMenuDesign(data.design);
                    state.token            = data.token;
                    state.rank             = data.rank;
                    state.groupName        = data.groupName  || null;
                    state.groupColor       = data.groupColor || null;
                    state.permissions      = data.permissions || {};
                    state.features         = data.features   || {};
                    state.players          = data.players    || [];
                    applyTeamChats(data.teamChats);
                    state.adminTools       = Array.isArray(data.adminTools) ? data.adminTools : [];
                    state.panelOpen        = true;
                    state.selectedPlayerId = null;
                    // New menu session: fetch the item catalog again on the next picker open
                    state.itemCatalog       = [];
                    state.itemCatalogLoaded = false;
                    // Restore the last page from localStorage, check permissions
                    // data.page: opened for one page (te_bridge's command teadmin → staffcenter), else the last one
                    // 'admintools': the first tool with a page of its own (teadmin), else the Staff Center
                    const _firstTool = toolTabs.value.find((tab) => tab.page);
                    const _wanted = data.page === 'admintools' ? (_firstTool ? _firstTool.id : 'staffcenter') : data.page;
                    const _savedPage = _wanted || localStorage.getItem('te_staff.lastPage') || 'staffcenter';
                    const _savedTool = TEStaffTools.isToolPage(_savedPage) ? toolById(_savedPage) : null;
                    const _perms = state.permissions;
                    const _pageOk =
                        _savedPage === 'players' ||
                        _savedPage === 'staffcenter' ||
                        _savedPage === 'settings' ||
                        (_savedPage === 'vehiclespawner' && _perms.givevehicle) ||
                        (_savedPage === 'items' && can('giveitem')) ||
                        (_savedPage === 'devtools' && (_perms.showcoords || _perms.devlaser || _perms.copyvector || _perms.copyheading)) ||
                        (_savedPage === 'teamchat' && tcTabs.value.length > 0) ||
                        (_savedTool !== null && !!_savedTool.page);
                    state.activePage = _pageOk ? _savedPage : 'staffcenter';
                    if (_savedTool && _pageOk) startToolFrame(_savedTool); else stopToolFrame();
                    state.navMoreOpen = false;
                    measureNav();
                    if (state.activePage === 'staffcenter')    loadStaffCenter();
                    if (state.activePage === 'vehiclespawner') loadVspData();
                    if (state.activePage === 'teamchat')       loadTeamChatHistory(state.teamchat.activeType);
                    if (state.activePage === 'items')          loadItemGive();
                    // Sync the auto settings to Lua on open.
                    // Harmless: the same state is in localStorage and goes out again on every
                    // change and every further open.
                    fetch('https://' + RESOURCE_NAME + '/setDutyAutoSettings', {
                        method: 'POST',
                        body: JSON.stringify(state.dutyAutoSettings)
                    }).catch(() => {});
                    // Load ped list
                    loadPedList();
                    break;

                case 'closePanel':
                    state.panelOpen               = false;
                    state.navMoreOpen             = false;
                    state.toolHidden              = false;
                    stopToolFrame();
                    state.token                   = null;
                    state.selectedPlayerId        = null;
                    state.prompt.visible          = false;
                    // The selection from the Quick Menu ('self') does not belong to the panel
                    if (state.itemPicker.mode !== 'self') state.itemPicker.visible = false;
                    state.sanctionModal.visible   = false;
                    state.addCarModal.visible     = false;
                    state.jobPicker.visible       = false;
                    // Clear running watchdogs: otherwise one fires with the panel closed and
                    // the next look lands on an error for a long forgotten load.
                    endAllLoads();
                    // the tabs load again when opened next time anyway
                    _dutyRetry.clear();
                    state.itemGive.catalogLoading = false;
                    state.itemGive.targetsLoading = false;
                    state.moneyLoading            = false;
                    state.moneyError              = null;
                    state.vehicleLoading          = false;
                    state.vehicleError            = null;
                    state.staffCenterError        = null;
                    state.teamchat.historyLoading = false;
                    state.teamchat.historyError   = null;
                    state.teamchat.sendError      = null;
                    break;

                case 'openQuickMenu':
                    setLocale(data.locale);
                    applyMenuDesign(data.design);
                    state.quickMenuOpen = true;
                    // New menu session (see openPanel)
                    if (!state.itemPicker.visible) {
                        state.itemCatalog       = [];
                        state.itemCatalogLoaded = false;
                    }
                    nextTick(() => {
                        const qm = document.getElementById('quick-menu');
                        if (!qm) return;
                        const saved = localStorage.getItem('te_qm_pos');
                        if (saved) {
                            try {
                                const pos = JSON.parse(saved);
                                qm.style.left = pos.left;
                                qm.style.top  = pos.top;
                            } catch(e) {
                                qm.style.top = Math.max(0, window.innerHeight / 2 - qm.offsetHeight / 2) + 'px';
                            }
                        } else {
                            qm.style.top = Math.max(0, window.innerHeight / 2 - qm.offsetHeight / 2) + 'px';
                        }
                        const header = qm.querySelector('.qm-header');
                        if (header) {
                            header.addEventListener('mousedown', function(e) {
                                if (e.button !== 0) return;
                                _qmDrag.active    = true;
                                _qmDrag.el        = qm;
                                _qmDrag.startX    = e.clientX;
                                _qmDrag.startY    = e.clientY;
                                _qmDrag.startLeft = parseInt(qm.style.left) || 32;
                                _qmDrag.startTop  = parseInt(qm.style.top)  || qm.offsetTop;
                                e.preventDefault();
                            });
                        }
                    });
                    break;

                case 'openQmModal':
                    if (data.type === 'announce') {
                        openAnnounceModal('announcement', t('js.send_announcement')).then(result => {
                            if (result) {
                                fetch('https://' + RESOURCE_NAME + '/qmModalSubmit', {
                                    method: 'POST',
                                    body: JSON.stringify({ type: 'announce', value: result.message, duration: result.duration })
                                });
                            } else {
                                fetch('https://' + RESOURCE_NAME + '/qmModalCancel', {
                                    method: 'POST',
                                    body: JSON.stringify({})
                                });
                            }
                        });
                    } else {
                        state.qmModal.type        = data.type;
                        state.qmModal.title       = data.title;
                        state.qmModal.placeholder = data.placeholder || '';
                        state.qmModal.value       = '';
                        state.qmModal.visible     = true;
                        nextTick(() => {
                            const inp = document.getElementById('qm-modal-input');
                            if (inp) inp.focus();
                        });
                    }
                    break;

                case 'openItemPicker':
                    // Only Lua entry: Quick Menu → "Give item (self)"
                    openItemPicker('self');
                    break;

                case 'jobPickerData': {
                    endLoad('jobPicker');
                    const d = data.data || {};
                    const p = state.jobPicker;
                    if (!p.visible) break;
                    if (d.error) { p.loading = false; p.error = d.error; break; }
                    if (Number(d.targetId) !== Number(p.targetId)) break;   // answer for another player
                    // An empty Lua table arrives as {} -> only take real lists
                    p.jobs       = Array.isArray(d.jobs) ? d.jobs.map(j => ({
                        ...j, grades: Array.isArray(j.grades) ? j.grades : [],
                    })) : [];
                    p.employed   = Array.isArray(d.employed) ? d.employed : [];
                    p.maxJobs    = d.maxJobs || 2;
                    p.defaultJob = d.defaultJob || null;
                    p.active     = d.active && d.active.name ? d.active : null;
                    p.loading    = false;
                    p.error      = null;
                    break;
                }

                case 'itemListData': {
                    // Answers the item picker AND the catalog of the "Items" tab (same server path).
                    // That watchdog only ends with a catalog or an error -- a pure amounts answer of
                    // the picker must not clear it.
                    endLoad('itemList');
                    const d = data.data || {};
                    const p = state.itemPicker;
                    const g = state.itemGive;
                    if (d.error) {
                        p.loading = false;
                        p.error   = d.error;
                        if (g.catalogLoading) {
                            endLoad('itemGiveCatalog');
                            g.catalogLoading = false;
                            g.catalogError   = d.error;
                        }
                        break;
                    }
                    if (Array.isArray(d.items)) {
                        rememberItemImages(d.items);
                        state.itemCatalog       = d.items;
                        state.itemCatalogLoaded = true;
                        endLoad('itemGiveCatalog');
                        g.catalogLoading = false;
                        g.catalogError   = null;
                    }
                    // An empty Lua table arrives as [] -- irrelevant for lookup by name
                    if (d.owned !== undefined && d.targetId === p.targetId) p.owned = d.owned || {};
                    p.loading = false;
                    p.error   = null;
                    break;
                }

                case 'itemGiveTargets': {
                    endLoad('itemGiveTargets');
                    const d = data.data || {};
                    const g = state.itemGive;
                    g.targetsLoading = false;
                    if (d.error) {
                        g.targetsError = d.error;
                        if (d.noDuty) _dutyRetry.add('items');
                        break;
                    }
                    g.players       = Array.isArray(d.players) ? d.players : [];
                    g.playersLoaded = true;
                    g.targetsError  = null;
                    // Whoever went offline drops out of the selection
                    const online = new Set(g.players.map(p => p.id));
                    g.targets = g.targets.filter(id => online.has(id));
                    break;
                }

                case 'itemGiveProgress': {
                    const d = data.data || {};
                    const g = state.itemGive;
                    // Only the own running run -- a late line of an old run must not fill
                    // the new list
                    if (!g.runId || d.runId !== g.runId) break;
                    if (d.phase === 'error') {
                        endLoad('itemGive');
                        g.running  = false;
                        g.runError = d.message || t('js.give_refused');
                    } else if (d.phase === 'start') {
                        g.total = d.total || 0;
                        beginLoad('itemGive', _itemGiveStalled);
                    } else if (d.phase === 'player') {
                        g.progress.push({ id: d.id, name: d.name || ('ID ' + d.id), status: d.status, detail: d.detail || '' });
                        beginLoad('itemGive', _itemGiveStalled);
                    } else if (d.phase === 'done') {
                        endLoad('itemGive');
                        g.running = false;
                        g.summary = d.summary || null;
                        if (g.summary) {
                            showToast(t('js.give_done', { given: g.summary.given, total: g.total }),
                                g.summary.given === g.total ? 'success' : 'error');
                        }
                    }
                    break;
                }

                case 'bundleData': {
                    endLoad('bundle');
                    const d = data.data || {};
                    const b = state.bundle;
                    if (d.closed) {
                        b.visible        = false;
                        b.confirmDestroy = false;
                        b.pending        = false;
                        break;
                    }
                    const sameBundle = b.visible && b.bundleId === d.bundleId;
                    b.slot      = d.slot;
                    b.bundleId  = d.bundleId || '';
                    b.ownerName = d.ownerName || '';
                    b.createdBy = d.createdBy || '';
                    b.createdAt = d.createdAt || null;
                    b.contents  = Array.isArray(d.contents) ? d.contents : [];
                    // Amount per row: default = everything; an own entry stays but is capped
                    // to the new remainder
                    const amounts = {};
                    b.contents.forEach(e => {
                        const prev = sameBundle ? parseInt(b.amounts[e.name]) : NaN;
                        amounts[e.name] = String(prev >= 1 ? Math.min(prev, e.count) : e.count);
                    });
                    b.amounts = amounts;
                    b.notice  = d.message ? { text: d.message, type: d.messageType || 'inform' } : null;
                    if (!b.visible) b.confirmDestroy = false;
                    b.visible = true;
                    if (b.pending) _bundleReleasePending();
                    break;
                }

                case 'closeQuickMenu':
                    if (state.itemPicker.visible && state.itemPicker.mode === 'self') state.itemPicker.visible = false;
                    state.quickMenuOpen     = false;
                    state.qmPositionMode    = false;
                    state.qmItems           = [];
                    state.qmBreadcrumb      = 'TE ADMIN';
                    state.qmSelectedIndex   = 0;
                    state.qmSelectedPlayer  = null;
                    state.qmIsActionsPage   = false;
                    break;

                case 'openQmPositionMode':
                    state.quickMenuOpen  = true;
                    state.qmPositionMode = true;
                    nextTick(() => {
                        const qm = document.getElementById('quick-menu');
                        if (!qm) return;
                        const saved = localStorage.getItem('te_qm_pos');
                        if (saved) {
                            try {
                                const pos = JSON.parse(saved);
                                qm.style.left = pos.left;
                                qm.style.top  = pos.top;
                            } catch(e) {
                                qm.style.top = Math.max(0, window.innerHeight / 2 - qm.offsetHeight / 2) + 'px';
                            }
                        } else {
                            qm.style.top = Math.max(0, window.innerHeight / 2 - qm.offsetHeight / 2) + 'px';
                        }
                        const header = qm.querySelector('.qm-header');
                        if (header) {
                            header.addEventListener('mousedown', function(e) {
                                if (e.button !== 0) return;
                                _qmDrag.active    = true;
                                _qmDrag.el        = qm;
                                _qmDrag.startX    = e.clientX;
                                _qmDrag.startY    = e.clientY;
                                _qmDrag.startLeft = parseInt(qm.style.left) || 32;
                                _qmDrag.startTop  = parseInt(qm.style.top)  || qm.offsetTop;
                                e.preventDefault();
                            });
                        }
                    });
                    break;

                case 'quickMenuUpdate':
                    state.qmBreadcrumb     = data.breadcrumb;
                    state.qmItems          = data.items;
                    state.qmSelectedIndex  = data.selectedIndex - 1;
                    state.qmSelectedPlayer = data.selectedPlayer || null;
                    state.qmIsActionsPage  = data.isActionsPage || false;
                    break;

                case 'playerDetail': {
                    const d = data.detail;
                    const p = state.players.find(p => p.id === d.id);
                    if (p) {
                        p.jobName     = d.jobName;
                        p.jobLabel    = d.jobLabel;
                        p.grade       = d.grade;
                        p.health      = d.health;
                        p.armor       = d.armor;
                        p.isDead      = d.isDead;
                        p.isLastStand = d.isLastStand;
                        p.deathStage  = d.deathStage ?? null;
                        // only set when the session has `setdimension` (otherwise undefined)
                        p.dimension   = d.dimension;
                        // only set when the session has `changejob`: false or an "until" date
                        p.frakBan     = d.frakBan;
                        p.frakBanDays = d.frakBanDays;
                    }
                    break;
                }

                case 'allHealthData': {
                    for (const u of (data.data || [])) {
                        const p = state.players.find(p => p.id === u.id);
                        if (p) {
                            p.health      = u.health;
                            p.armor       = u.armor;
                            p.isDead      = u.isDead;
                            p.isLastStand = u.isLastStand;
                            p.deathStage  = u.deathStage ?? null;
                            p.inVehicle   = u.inVehicle ?? false;
                            if (u.ping != null) p.ping = u.ping;
                            // Without `dist` there are no coordinates (no OneSync, ped gone). Keep the
                            // last known value instead of letting the display flicker.
                            if (u.dist != null) p.dist = u.dist;
                        }
                    }
                    break;
                }

                case 'playerJoined':
                    if (!state.players.find(p => p.id === data.player.id)) {
                        state.players.push(data.player);
                    }
                    // Keep the list in the "Items" tab up to date once it has been loaded
                    if (state.itemGive.playersLoaded && !state.itemGive.players.find(p => p.id === data.player.id)) {
                        state.itemGive.players.push({ id: data.player.id, name: data.player.name, charName: data.player.charName });
                        state.itemGive.players.sort((a, b) => a.id - b.id);
                    }
                    break;

                case 'playerLeft': {
                    const idx = state.players.findIndex(p => p.id === data.playerId);
                    if (idx !== -1) state.players.splice(idx, 1);
                    state.itemGive.players = state.itemGive.players.filter(p => p.id !== data.playerId);
                    state.itemGive.targets = state.itemGive.targets.filter(id => id !== data.playerId);
                    if (state.selectedPlayerId === data.playerId) state.selectedPlayerId = null;
                    if (state.markedPlayerId === data.playerId) state.markedPlayerId = null;
                    break;
                }

                case 'trollState':
                    applyTrollState(data.active);
                    break;

                case 'actionSuccess':
                    showToast(data.message || t('js.action_ok'), 'success');
                    // The tile shows the current dimension -- reload after setting it.
                    // Harmless on failure: the success message is already shown, and the next click
                    // on the player fetches the value anyway.
                    if ((data.actionType === 'setdimension' || data.actionType === 'fraksperre' || data.actionType === 'fraksperreremove') && state.selectedPlayerId) {
                        fetch('https://' + RESOURCE_NAME + '/requestPlayerDetail', {
                            method: 'POST',
                            body: JSON.stringify({ token: state.token, targetId: state.selectedPlayerId })
                        }).catch(() => {});
                    }
                    break;

                case 'actionError':
                    // The prop editor runs without an open panel on purpose -- without counting it
                    // here the NUI would swallow e.g. "Unknown prop model"
                    if (state.panelOpen || state.quickMenuOpen || state.propEditor.active) {
                        showToast(data.message || t('js.error'), 'error');
                    } else {
                        // Menu closed (e.g. key binding without duty): as an in-game notice.
                        // Not a separate toast outside Vue: it would show up twice with the menu open.
                        hudNotify({ title: 'Staff', text: data.message || t('js.error'), kind: 'error', duration: 4000 });
                    }
                    // A toast alone is not enough for the inventory overlay: it would then
                    // read "Inventory is empty." and claim something false about the player.
                    if (state.roInventoryLoading) {
                        endLoad('roInventory');
                        state.roInventoryError = data.message || t('js.inventory_failed');
                    }
                    state.roInventoryLoading = false;
                    break;

                case 'noclipSpeed':
                    // A notice with a fixed id: every scroll replaces the previous one instead
                    // of stacking, and without sound. The setting only lives here in the NUI.
                    if (state.noclipSettings.showSpeedTooltip) {
                        hudNotify({
                            id: 'te_staff:noclipSpeed',
                            title: 'NoClip',
                            text: t('js.noclip_speed', { speed: Number(data.speed || 1).toFixed(2) }),
                            kind: 'info',
                            duration: 1500,
                            sound: false,
                        });
                    }
                    break;

                case 'noclipState':
                    state.noclipActive = data.active;
                    break;

                case 'godmodeState':
                    state.godmodeActive = data.active;
                    break;

                case 'invisibleState':
                    state.invisActive = data.active;
                    break;

                case 'superJumpState':
                    state.superJumpActive = data.active;
                    break;

                case 'showCoordsState':
                    state.showCoordsActive = data.active;
                    break;

                case 'devLaserState':
                    state.devLaserActive = data.active;
                    if (!data.active) state.devLaserData = null;
                    break;

                case 'devLaserData':
                    state.devLaserData = data.data || null;
                    break;

                case 'propEditorState':
                    state.propEditor.active = data.active === true;
                    if (!data.active) {
                        state.propEditor.inputMode = false;
                        state.propEditor.editing   = false;
                    }
                    break;

                case 'propEditorData': {
                    const d = data.data;
                    if (!d) break;
                    const p = state.propEditor;
                    p.model       = d.model;
                    p.bone        = d.bone;
                    p.boneName    = d.boneName;
                    p.boneLabel   = d.boneLabel;
                    p.boneIndex   = d.boneIndex;
                    p.bones       = d.bones || [];
                    p.mode        = d.mode;
                    p.step        = d.step;
                    p.steps       = d.steps || [];
                    p.stepIndex   = d.stepIndex;
                    p.inputMode   = d.inputMode === true;
                    p.snippet     = d.snippet;
                    p.snippetFull = d.snippetFull;
                    if (p.modelInput === '') p.modelInput = d.model;
                    // Only take numbers while nobody is typing
                    if (!p.editing) {
                        p.x = d.x; p.y = d.y; p.z = d.z;
                        p.rx = d.rx; p.ry = d.ry; p.rz = d.rz;
                    }
                    break;
                }

                case 'inventoryData':
                    endLoad('roInventory');
                    rememberItemImages(data.data && data.data.items);
                    state.roInventory        = data.data;
                    state.roInventoryError   = null;
                    state.roInventoryLoading = false;
                    break;

                case 'dutyState':
                    state.dutyActive = data.active;
                    if (data.active && _dutyRetry.size) {
                        const retry = new Set(_dutyRetry);
                        _dutyRetry.clear();
                        if (retry.has('items')) loadItemGive(true);
                    }
                    break;

                case 'staffCenterData':
                    endLoad('staffCenter');
                    state.staffCenter      = data.data;
                    state.staffCenterError = null;
                    break;

                case 'vehicleData':
                    endLoad('vehicles');
                    state.playerVehicles = data.vehicles || [];
                    state.vehicleError   = null;
                    state.vehicleLoading = false;
                    break;

                case 'moneyData':
                    endLoad('money');
                    state.moneyError    = null;
                    state.moneyBalances = {
                        cash:        (data.cash        !== undefined) ? data.cash        : null,
                        bank:        (data.bank        !== undefined) ? data.bank        : null,
                        black_money: (data.black_money !== undefined) ? data.black_money : null,
                        // false = the framework has no black money (QBCore, Qbox): hide the card
                        hasBlack:    data.hasBlack !== false,
                    };
                    state.moneyLoading = false;
                    break;

                case 'copyToClipboard':
                    copyToClipboard(data.text, data.label);
                    break;

                case 'teamchatReceive': {
                    const msg = data.msg;
                    if (!msg || !msg.chatType) break;
                    // the server only sends chats this admin may read; before the first openPanel the list is empty
                    if (!state.teamchat.messages[msg.chatType]) state.teamchat.messages[msg.chatType] = [];
                    state.teamchat.messages[msg.chatType].push(msg);
                    const isViewing = state.panelOpen && state.activePage === 'teamchat' && state.teamchat.activeType === msg.chatType;
                    if (isViewing) {
                        nextTick(() => scrollTeamChatToBottom());
                    } else if (state.teamchat.notifEnabled) {
                        // Harmless: the message itself is already in the state and shown in the
                        // tab. If only the in-game notice fails nothing is lost -- and an error about a
                        // failed notification would be one itself.
                        fetch('https://' + RESOURCE_NAME + '/teamchat:showNotif', {
                            method: 'POST',
                            body: JSON.stringify({ chatType: msg.chatType, label: tcLabel(msg.chatType), senderName: msg.senderName, message: (msg.message || '').substring(0, 80) })
                        }).catch(() => {});
                    }
                    break;
                }

                case 'showSanctionPresenter': {
                    showSanctionPresenter(data);
                    break;
                }
                case 'teamchatHistory': {
                    const { chatType, messages } = data;
                    if (!chatType) break;
                    endLoad('tcHistory');
                    state.teamchat.messages[chatType] = messages || [];
                    state.teamchat.loadedTypes[chatType] = true;
                    state.teamchat.historyLoading = false;
                    state.teamchat.historyError   = null;
                    nextTick(() => scrollTeamChatToBottom());
                    break;
                }
            }
        });

        // --- ESC handler ---

        window.addEventListener('keydown', (e) => {
            if (e.key !== 'Escape') return;
            // The bundle window first: it belongs to the player and lies above everything
            if (state.bundle.visible) {
                if (state.bundle.confirmDestroy) cancelDestroyBundle();
                else closeBundle();
            } else if (state.addCarModal.visible) {
                cancelAddCarModal();
            } else if (state.jobPicker.visible) {
                closeJobPicker();
            } else if (state.sanctionModal.visible) {
                cancelSanctionModal();
            } else if (state.itemPicker.visible) {
                closeItemPicker();
            } else if (state.prompt.visible) {
                cancelPrompt();
            } else if (state.propEditor.active && state.propEditor.inputMode) {
                // has to come from here: with NUI focus no key press reaches
                // the game any more, a Lua key mapping would not fire
                peFocusOff();
            } else if (state.roInventory || state.roInventoryLoading || state.roInventoryError) {
                closeRoInventory();
            } else if (state.pedPickerOpen) {
                closePedPicker();
            } else if (state.navMoreOpen) {
                state.navMoreOpen = false;
            } else if (state.panelOpen) {
                closePanel();
            }
        });

        // --- Team Chat ---

        // Chat list of the te_staff setting teamChats (openPanel); keeps the tab when it still exists
        const applyTeamChats = (teamChats) => {
            // without a list (older te_staff client) the chats of the last openPanel stay
            if (!teamChats) return;
            const info = teamChats;
            state.teamchat.chats = Array.isArray(info.chats) ? info.chats : [];
            state.teamchat.retentionDays = Number.isInteger(info.retentionDays) ? info.retentionDays : 7;
            for (const chat of state.teamchat.chats) {
                if (!state.teamchat.messages[chat.id]) state.teamchat.messages[chat.id] = [];
            }
            if (!tcTabs.value.includes(state.teamchat.activeType) && tcTabs.value.length > 0) {
                state.teamchat.activeType = tcTabs.value[0];
            }
        };

        const loadTeamChatHistory = (chatType) => {
            state.teamchat.historyError = null;
            if (state.teamchat.loadedTypes[chatType]) {
                state.teamchat.historyLoading = false;
                nextTick(() => scrollTeamChatToBottom());
                return;
            }
            state.teamchat.historyLoading = true;
            // Without its own state a failure here was indistinguishable from "no
            // messages yet" -- the tab looked empty although the history just had not arrived.
            const fail = () => {
                state.teamchat.historyLoading = false;
                state.teamchat.historyError   = t('js.tc_history_failed');
            };
            beginLoad('tcHistory', fail);
            fetch('https://' + RESOURCE_NAME + '/teamchat:loadHistory', {
                method: 'POST',
                body: JSON.stringify({ chatType })
            }).catch(() => { endLoad('tcHistory'); fail(); });
        };

        const sendTeamChatMsg = () => {
            const raw = state.teamchat.input;
            const msg = raw.trim();
            if (!msg) return;
            const replyTo = state.teamchat.replyTo;
            state.teamchat.sendError = null;
            fetch('https://' + RESOURCE_NAME + '/teamchat:send', {
                method: 'POST',
                body: JSON.stringify({
                    chatType:  state.teamchat.activeType,
                    message:   msg,
                    replyToId: replyTo ? replyTo.id : null,
                })
            }).then(() => {
                // Clear only NOW: if sending fails the message and its wording must stay.
                // The comparison makes
                // sure no newly typed text is cleared with it.
                if (state.teamchat.input === raw) state.teamchat.input = '';
                if (state.teamchat.replyTo === replyTo) state.teamchat.replyTo = null;
            }).catch(() => {
                state.teamchat.sendError = t('js.tc_send_failed');
            });
        };

        const setTeamChatType = (type) => {
            state.teamchat.activeType = type;
            loadTeamChatHistory(type);
        };

        const setTeamChatReply = (msg) => {
            state.teamchat.replyTo = { id: msg.id, senderName: msg.senderName, message: msg.message };
            nextTick(() => { const i = document.getElementById('tc-input'); if (i) i.focus(); });
        };

        const clearTeamChatReply = () => { state.teamchat.replyTo = null; };

        const scrollTeamChatToBottom = () => {
            const el = document.getElementById('tc-message-list');
            if (el) el.scrollTop = el.scrollHeight;
        };

        const formatTcTime = (createdAt) => {
            if (!createdAt) return '';
            const d = new Date(createdAt.includes('T') ? createdAt : createdAt.replace(' ', 'T'));
            if (isNaN(d)) return '';
            return d.toLocaleTimeString(numberLocale(), { hour: '2-digit', minute: '2-digit' });
        };

        const toggleTcNotif = () => {
            state.teamchat.notifEnabled = !state.teamchat.notifEnabled;
            localStorage.setItem('te_staff.teamchatNotif', JSON.stringify(state.teamchat.notifEnabled));
        };

        const closeSanctionPresenter = () => {
            if (state.sanctionPresenter._timer) {
                clearInterval(state.sanctionPresenter._timer);
                state.sanctionPresenter._timer = null;
            }
            state.sanctionPresenter.visible = false;
        };

        const showSanctionPresenter = (data) => {
            closeSanctionPresenter();
            state.sanctionPresenter.type      = data.type || 'warn';
            state.sanctionPresenter.reason    = data.reason || '';
            state.sanctionPresenter.adminName = data.adminName || 'Admin';
            state.sanctionPresenter.countdown = 20;
            state.sanctionPresenter.visible   = true;
            state.sanctionPresenter._timer = setInterval(() => {
                state.sanctionPresenter.countdown--;
                if (state.sanctionPresenter.countdown <= 0) closeSanctionPresenter();
            }, 1000);
        };

        const parseMention = (text) => {
            if (!text) return [{ type: 'text', text: '' }];
            const parts = [];
            const regex = /@\[(\d+):([^\]]+)\]/g;
            let lastIndex = 0, match;
            while ((match = regex.exec(text)) !== null) {
                if (match.index > lastIndex) parts.push({ type: 'text', text: text.slice(lastIndex, match.index) });
                parts.push({ type: 'mention', id: parseInt(match[1]), name: match[2] });
                lastIndex = match.index + match[0].length;
            }
            if (lastIndex < text.length) parts.push({ type: 'text', text: text.slice(lastIndex) });
            return parts.length ? parts : [{ type: 'text', text }];
        };

        const openPlayerFromMention = (playerId) => {
            state.selectedPlayerId = playerId;
            setPage('players');
        };

        const closeTcMention = () => {
            state.teamchat.mention.active        = false;
            state.teamchat.mention.results       = [];
            state.teamchat.mention.selectedIndex = 0;
            state.teamchat.mention.cursorStart   = -1;
        };

        const selectTcMention = (player) => {
            const input = document.getElementById('tc-input');
            if (!input) return;
            const cursorPos = input.selectionStart;
            const before  = state.teamchat.input.slice(0, state.teamchat.mention.cursorStart);
            const after   = state.teamchat.input.slice(cursorPos);
            const token   = `@[${player.id}:${player.name}]`;
            state.teamchat.input = before + token + ' ' + after;
            closeTcMention();
            nextTick(() => {
                const newPos = (before + token + ' ').length;
                input.setSelectionRange(newPos, newPos);
                input.focus();
            });
        };

        const onTcInput = (e) => {
            const text      = e.target.value;
            const cursorPos = e.target.selectionStart;
            const before    = text.slice(0, cursorPos);
            const atIndex   = before.lastIndexOf('@');
            if (atIndex === -1) { closeTcMention(); return; }
            const query = before.slice(atIndex + 1);
            if (query.includes(' ')) { closeTcMention(); return; }
            const q = query.toLowerCase();
            const results = state.players.filter(p => {
                if (q === '')              return true;
                if (q.startsWith('#'))    return String(p.id).startsWith(q.slice(1));
                if (p.name     && p.name.toLowerCase().includes(q))     return true;
                if (p.charName && p.charName.toLowerCase().includes(q)) return true;
                return false;
            }).slice(0, 8);
            if (!results.length) { closeTcMention(); return; }
            state.teamchat.mention.active        = true;
            state.teamchat.mention.cursorStart   = atIndex;
            state.teamchat.mention.selectedIndex = 0;
            state.teamchat.mention.results       = results;
        };

        const onTcKeydown = (e) => {
            if (state.teamchat.mention.active) {
                if (e.key === 'ArrowDown') {
                    e.preventDefault();
                    state.teamchat.mention.selectedIndex = Math.min(state.teamchat.mention.selectedIndex + 1, state.teamchat.mention.results.length - 1);
                } else if (e.key === 'ArrowUp') {
                    e.preventDefault();
                    state.teamchat.mention.selectedIndex = Math.max(state.teamchat.mention.selectedIndex - 1, 0);
                } else if (e.key === 'Enter' || e.key === 'Tab') {
                    e.preventDefault();
                    const p = state.teamchat.mention.results[state.teamchat.mention.selectedIndex];
                    if (p) selectTcMention(p);
                } else if (e.key === 'Escape') {
                    closeTcMention();
                }
            } else if (e.key === 'Enter' && !e.shiftKey) {
                e.preventDefault();
                sendTeamChatMsg();
            }
        };

        const ui = {
            state,
            t, locale,
            selectedPlayer,
            filteredPlayers,
            filteredPeds,
            can,
            setPage,
            navTabs,
            navShown,
            navOverflow,
            navTitle,
            navIcon,
            shownToolTabs,
            placedTools,
            toolIcon,
            isToolPage,
            reloadToolFrame,
            tcTabs,
            tcLabel,
            tcMessages,
            onNavTabKey,
            onTcTabKey,
            closePanel,
            selectPlayer,
            setPlayerTab,
            loadTrollCatalog,
            trollGroups,
            trollActive,
            trollStart,
            doAction,
            promptAndAction,
            promptWarn,
            promptBan,
            confirmSanctionModal,
            cancelSanctionModal,
            onSanctionModalKey,
            openAnnounceModal,
            confirmAnnounceModal,
            cancelAnnounceModal,
            onAnnounceModalKey,
            promptAnnouncement,
            promptSendPm,
            promptSetDimension,
            promptGiveItem,
            promptDeleteItem,
            openItemPicker,
            closeItemPicker,
            loadItemPicker,
            selectPickerItem,
            confirmItemPicker,
            onItemPickerKey,
            itemPickerOwned,
            itemPickerAll,
            itemPickerItems,
            itemImageUrl,
            ITEM_PICKER_LIMIT,
            ITEM_GIVE_MAX_ITEMS,
            ITEM_GIVE_MAX_RADIUS,
            ITEM_GIVE_RECIPIENTS,
            ITEM_GIVE_MODES,
            itemGiveFiltered,
            itemGivePageCount,
            itemGivePageItems,
            itemGiveFilteredPlayers,
            canStartItemGive,
            loadItemGive,
            loadItemGiveCatalog,
            loadItemGiveTargets,
            isGiveSelected,
            toggleGiveItem,
            removeGiveItem,
            clearGiveItems,
            clampGiveCount,
            setGiveRecipients,
            isGiveTarget,
            toggleGiveTarget,
            selectVisibleGiveTargets,
            clearGiveTargets,
            startItemGive,
            clearItemGiveProgress,
            itemGiveStatus,
            closeBundle,
            takeBundleItem,
            takeAllBundle,
            askDestroyBundle,
            cancelDestroyBundle,
            confirmDestroyBundle,
            formatBundleDate,
            promptChangeMoney,
            doMoneyAction,
            loadMoneyData,
            promptChangeJob,
            loadJobPicker,
            closeJobPicker,
            selectPickerJob,
            confirmJobPicker,
            onJobPickerKey,
            jobPickerEmployedGrade,
            jobPickerJobs,
            jobPickerFull,
            jobPickerReady,
            jobPickerChoice,
            formatAmount,
            promptFrakBan,
            promptFrakBanRemove,
            promptGiveVehicle,
            promptGiveVehicleDb,
            loadAddCarOptions,
            onAddCarGarageScopeChange,
            addCarGarages,
            confirmAddCarModal,
            cancelAddCarModal,
            promptClearInventory,
            promptKickAll,
            promptClearArea,
            promptClearVehicles,
            toggleNoclip,
            toggleGodmode,
            toggleInvis,
            toggleShowCoords,
            toggleDevLaser,
            copyVector,
            copyHeading,
            toggleDuty,
            loadStaffCenter,
            openAdminTool,
            loadPlayerVehicles,
            givePedModel,
            loadPedList,
            openPedPicker,
            closePedPicker,
            selectPed,
            setWaypoint,
            filteredVspVehicles,
            VSP_COLOR_PRESETS,
            loadVspData,
            isVspFavorite,
            toggleVspFavorite,
            spawnAdminVehicle,
            adminVehicleAction,
            applyVehicleColor,
            applyVspPreset,
            onVspCatsWheel,
            copyToClipboard,
            confirmPrompt,
            cancelPrompt,
            onPromptKey,
            qmModalConfirm,
            qmModalCancel,
            onQmModalKey,
            loadReadOnlyInventory,
            closeRoInventory,
            deleteItemFromInv,
            devLaserDelete,
            devLaserDiscordLog,
            togglePropEditor,
            pePush,
            peSetBone,
            peSetMode,
            peSetStep,
            peCopy,
            peReset,
            peStop,
            peFocusOff,
            peChangeModel,
            peFieldFocus,
            peFieldBlur,
            deleteVehicleFromDb,
            storeVehicleInGarage,
            teleportToVehicle,
            filteredPlayerVehicles,
            filterPlayersByJob,
            promptAnnounceJob,
            formatDistance,
            healthFraction,
            healthPercent,
            healthLevel,
            deathLabel,
            promptReviveArea,
            promptHealArea,
            promptArmorArea,
            enterQmPositionMode,
            exitQmPositionMode,
            loadTeamChatHistory,
            sendTeamChatMsg,
            setTeamChatType,
            setTeamChatReply,
            clearTeamChatReply,
            formatTcTime,
            toggleTcNotif,
            closeSanctionPresenter,
            parseMention,
            openPlayerFromMention,
            selectTcMention,
            onTcInput,
            onTcKeydown,
        };

        // All page components work on exactly this object. provide/inject instead
        // of props, because the HTML parser lowercases attribute names in an x-template
        // and :replyTo would silently become :replyto.
        provide('ui', ui);

        return ui;

        // The user visibly waits for both: one wants into position mode, the other
        // out again. A silent failure would mean "the button does nothing" or
        // "I cannot get out of here".
        function enterQmPositionMode() {
            fetch('https://' + RESOURCE_NAME + '/enterQmPositionMode', { method: 'POST', body: '{}' })
                .catch(() => showToast(t('js.qm_pos_start_failed'), 'error'));
        }
        function exitQmPositionMode() {
            fetch('https://' + RESOURCE_NAME + '/exitQmPositionMode', { method: 'POST', body: '{}' })
                .catch(() => showToast(t('js.qm_pos_end_failed'), 'error'));
        }
    },

    template: '#tpl-app'
});

// The markup lives as <script type="text/x-template"> in index.html -- one component per
// page or overlay group. The global Vue build ships the runtime compiler, so loading
// stays without a build step.
const PANEL_COMPONENTS = {
    'hud-overlays':        '#tpl-hud-overlays',
    'page-players':        '#tpl-page-players',
    'player-detail':       '#tpl-player-detail',
    'player-tab-actions':  '#tpl-player-tab-actions',
    'player-tab-money':    '#tpl-player-tab-money',
    'player-tab-vehicles': '#tpl-player-tab-vehicles',
    'player-tab-troll':    '#tpl-player-tab-troll',
    'page-vehiclespawner': '#tpl-page-vehiclespawner',
    'page-devtools':       '#tpl-page-devtools',
    'page-settings':       '#tpl-page-settings',
    'page-staffcenter':    '#tpl-page-staffcenter',
    'page-teamchat':       '#tpl-page-teamchat',
    'page-items':          '#tpl-page-items',
    'admin-tool-page':     '#tpl-admin-tool-page',
    'bundle-window':       '#tpl-bundle-window',
    'prop-editor':         '#tpl-prop-editor',
    'app-modals':          '#tpl-app-modals',
    'quick-menu':          '#tpl-quick-menu',
};

// The component passes the shared state unchanged to its template --
// never destructure, or reactivity is lost.
const usePanelUi = () => inject('ui');

Object.entries(PANEL_COMPONENTS).forEach(function([name, template]) {
    app.component(name, { template, setup: usePanelUi });
});

app.mount('#app');

// ---- Quick Menu Drag ----
const _qmDrag = { active: false, el: null, startX: 0, startY: 0, startLeft: 0, startTop: 0 };

document.addEventListener('mousemove', function(e) {
    if (!_qmDrag.active || !_qmDrag.el) return;
    const el  = _qmDrag.el;
    const dx  = e.clientX - _qmDrag.startX;
    const dy  = e.clientY - _qmDrag.startY;
    const newLeft = Math.max(0, Math.min(window.innerWidth  - el.offsetWidth,  _qmDrag.startLeft + dx));
    const newTop  = Math.max(0, Math.min(window.innerHeight - el.offsetHeight, _qmDrag.startTop  + dy));
    el.style.left = newLeft + 'px';
    el.style.top  = newTop  + 'px';
});

document.addEventListener('mouseup', function() {
    if (!_qmDrag.active) return;
    _qmDrag.active = false;
    if (_qmDrag.el) {
        localStorage.setItem('te_qm_pos', JSON.stringify({ left: _qmDrag.el.style.left, top: _qmDrag.el.style.top }));
    }
    _qmDrag.el = null;
});

// the client opens its windows only after this (TE.nui); the message listener above is registered by now
if (window.TEUI) TEUI.ready();
