# Crew Waterway Packs

Every river in Crew—including the built-in courses—is loaded as a self-contained **Waterway Pack**. There are no hardcoded courses in the app.

## Pack layout

```text
my-river/
├── waterway.json          # Required: spline, palette, zones, landmarks, scenery
└── models/                # Optional: custom low-poly glTF 2.0 binary (.glb) props
    └── custom_arch.glb
```

Zip the contents (either the folder or `waterway.json` at the zip root) and rename to `my-river.waterway` (or `.zip`).

## Installing a custom waterway

1. **In-app import (recommended):** Open **Waterways > Import Pack** in Crew and either pick a `.waterway`/`.zip` file on the tablet or paste a direct `https://` download URL.
2. **Local folder drop:** Copy an unzipped pack folder into `/sdcard/Android/data/app.crewrower.crew/files/waterways/<id>/` (or `/sdcard/Crew/waterways/<id>/`). Tap **Reload** in Crew.

## Creating your own waterway

1. Copy [`norwegian-fjords/waterway.json`](norwegian-fjords/waterway.json) or [`river-of-kings/waterway.json`](river-of-kings/waterway.json) as a starting template.
2. Edit `id`, `name`, `waypoints`, `zones`, `landmarks`, and colors using [`SCHEMA.md`](SCHEMA.md).
3. You don't need a 3D editor to start—Crew ships built-in low-poly procedural props (`pine_tree`, `birch_tree`, `mountain_peak`, `waterfall`, `stone_monument`, `stone_arch`, `castle_tower`, `lantern`, `boulder`, `dock`, `buoy`).
4. For bespoke monuments or fantasy scenery, export low-poly meshes from Blender as **glTF 2.0 Binary (`.glb`)** with vertex colors or base color materials, place them in `models/`, and reference `"model": "models/your_mesh.glb"` on any landmark.
