# Waterway Pack Schema (`schemaVersion: 1`)

## Top-level fields

| Field | Type | Required | Description |
| --- | --- | --- | --- |
| `schemaVersion` | int | yes | Must be `1`. |
| `id` | string | yes | URL-safe slug (`[a-z0-9-]+`), unique per waterway. |
| `name` | string | yes | Display title shown in the broadcast banner and catalog. |
| `subtitle` | string | no | Short flavor tagline. |
| `author` | string | yes | Creator name or handle. |
| `version` | string | yes | Pack version string (e.g. `"1.0.0"`). |
| `category` | string | yes | `"real"`, `"fantasy"`, or `"custom"`. |
| `difficulty` | string | no | `"scenic"`, `"moderate"`, or `"challenging"`. |
| `lengthMeters` | number | yes | Total course length in meters (e.g. `3000`). |
| `description` | string | no | Multi-sentence course description. |
| `sky` | object | yes | `zenith`, `horizon`, `fog`, `sun` hex colors (`#RRGGBB`), `fogDensity` (`0.001..0.02`). |
| `water` | object | yes | `shallow`, `deep`, `foam` hex colors, `flowSpeed` (`0.5..4.0`), `waveHeight` (`0.05..0.8`). |
| `terrain` | object | yes | `bankLow`, `bankMid`, `bankHigh`, `snowCap` hex colors, `roughness` (`0.2..2.0`). |
| `waypoints` | array | yes | Ordered spline control points (`distanceM`, `x`, `width`, `bankHeight`). At least 2 points. |
| `zones` | array | no | River segments (`startM`, `endM`, `type`: `calm`/`rapids`/`headwind`/`tailwind`/`sprint`, `label`, `dragDelta`). |
| `landmarks` | array | no | Named props/callouts (`name`, `distanceM`, `side`: `-1` left / `1` right / `0` span, `lateralOffset`, `type`, optional `model`: `"models/foo.glb"`, `scale`, `yawDeg`, `color`, `announce`). |
| `scenery` | object | no | Procedural bank density (`treeDensity`, `treeStyle`: `pine`/`birch`/`mixed`, `rockDensity`, `lanternSpacingM`). |

## Built-in landmark `type` archetypes

- `waterfall` — Multi-tier animated low-poly cliff waterfall with mist foam.
- `stone_monument` — Towering carved faceted guardian statue/pillar.
- `stone_arch` — Ancient low-poly stone gateway/ruin arch.
- `castle_tower` — Fortified hilltop stone keep/tower.
- `mountain_peak` — Dramatic angular peak beyond the shoreline.
- `lantern` — Glowing bank lantern post.
- `dock` — Low-poly timber riverbank pier.
- `buoy` — Floating course marker buoy.
- `boulder` — Faceted shoreline rock cluster.
- `custom_glb` — Renders the custom `.glb` mesh referenced by `model`.
