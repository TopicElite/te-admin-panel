# Third-party notices

The TE Admin Panel and its game resources are licensed under the AGPL-3.0 (see `LICENSE`). They ship the
following parts made by others, each under its own license. The full license text of every part lies next to its
files as well; this list is the overview.

The Java and Kotlin dependencies of the panel are not bundled in this repository: Gradle downloads them, and every
release carries a software bill of materials (CycloneDX, `te-admin-panel-<version>.cdx.json`) that lists them with
their licenses.

## Panel web interface (`src/main/resources/static/vendor/`)

| Part | Version | License | Files | License text |
|---|---|---|---|---|
| [Chart.js](https://www.chartjs.org) | 4.5.1 | MIT, © Chart.js Contributors | `chartjs/chart.umd.min.js` | `chartjs/LICENSE.md` |
| [CodeMirror](https://codemirror.net/5/) (with the Lua mode and the theme Material Darker) | 5.65.16 | MIT, © Marijn Haverbeke and others | `codemirror/` | `codemirror/LICENSE` |
| [emoji-mart](https://github.com/missive/emoji-mart) and its data (`native.json`, `de.json`) | — | MIT, © Missive | `emoji-mart/` | `emoji-mart/LICENSE` |
| [FullCalendar](https://fullcalendar.io) (standard bundle and German locale) | 6.1.15 | MIT, © Adam Shaw | `fullcalendar/` | `fullcalendar/LICENSE.txt` |
| [DM Sans](https://github.com/googlefonts/dm-fonts), [DM Mono](https://github.com/googlefonts/dm-mono) | — | SIL Open Font License 1.1 | `fonts/dm-*.woff2` | `fonts/OFL-DM-Sans.txt`, `fonts/OFL-DM-Mono.txt` |

## Fonts in the game resources

All under the [SIL Open Font License 1.1](https://openfontlicense.org). The license text with the copyright line of
the family lies in the same folder as the font files (`OFL-<family>.txt`).

| Family | Copyright | Where |
|---|---|---|
| Fira Sans, Fira Sans Condensed, Fira Mono | © The Mozilla Foundation and Telefonica S.A. | `te_bridge/ui/fonts/` (shared in-game UI, `OFL-FiraSans.txt`, `OFL-FiraMono.txt`), copies in `te_staff/html/te-ui/fonts/`, `te_world/web/te-ui/fonts/`, `te_jobs/web/te-ui/fonts/` and `te_bridge/hub/te-ui/fonts/` (admin hub) |
| [DM Sans](https://github.com/googlefonts/dm-fonts), [DM Mono](https://github.com/googlefonts/dm-mono) (latin subset) | © The DM Sans Project Authors, © The DM Mono Project Authors | `te_bridge/ui/fonts/` (shared in-game UI, `OFL-DM-Sans.txt`, `OFL-DM-Mono.txt`), copies in `te_staff/html/te-ui/fonts/`, `te_world/web/te-ui/fonts/`, `te_jobs/web/te-ui/fonts/` and `te_bridge/hub/te-ui/fonts/` (admin hub) |

## JavaScript libraries in the game resources

| Part | Version | License | Where | License text |
|---|---|---|---|---|
| [Vue](https://vuejs.org) | 3.5.29 | MIT, © Yuxi (Evan) You and Vue contributors | `te_staff/html/js/vue.global.js` | `te_staff/html/js/LICENSE-vue.txt` |

## Game imagery

Some images are taken from Grand Theft Auto V (© Rockstar Games / Take-Two Interactive), as is usual for FiveM
servers, which only run with a licensed copy of the game:

| Files | What |
|---|---|
| `src/main/resources/static/pictures/blip-sprites.png`, `te_world/web/blip-sprites.png` | map blip symbols |
| `src/main/resources/static/pictures/livemap/` | map of the game world for the live map |

They are not covered by the AGPL-3.0 of this project.
