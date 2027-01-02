# Changelog

All notable changes to Crew will be documented in this file.

## [Unreleased]

## [2027.01.02.5]

- **Filament PBR Visual, Startup & Performance Overhaul:**
  - Precompiled all 5 Filament `.mat` shaders via Google's official `matc` tool in CI and removed `filamat-android` — cutting APK size from 66 MB down to ~13 MB and Regatta startup time from ~36s down to <0.3s!
  - Fixed atmospheric fog extinction (`density = 0.0042f`, `distance = 95f`), flipped directional sun to upper-left-rear `(+0.62, -0.64, -0.45)` so the rower's left shoulder, right fjord cliffs, snow peaks, and Twin Falls are warmly sunlit with crisp cockpit shadows, and calibrated PBR fjord water (`reflectance = 0.35`, `roughness = 0.20`) for rich emerald-turquoise reflections without silver washout.
  - Tuned real-time shadow mapping (`512px` single-cascade focused on hero boat/rower) + `1120×630` FXAA for 25–35 FPS on PowerVR GE8300.
  - Refined rigged `hero_rower.glb` with compact realistic fists gripping the oars, smooth downward-sloping athletic deltoids & bent elbows, fuller athletic waist/shorts, sleeker baseball cap dome, and athletic mid-drive idle posture.

## [2027.01.02.4]

- Fixed Filament 1.56 cubemap mipmap upload by uploading level 0 and generating GPU mipmaps via `generateMipmaps(engine)`.

## [2027.01.02.3]

- **Engine Level-Up — Google Filament PBR + Native Rigged glTF 2.0 (`.glb`) 3D Pipeline:**
  - Replaced raw hand-rolled OpenGL ES 3.0 rendering in `RegattaCockpitScreen` with **Google Filament 1.56.0** (`FilamentRiverView`, `FilamentMaterials`, `FilamentMeshBridge`).
  - Added **real-time cascaded directional sunlight & soft PCF shadows** (rower casts shadows into the white cockpit; mountains & pines cast shadows across the fjord), **procedural Alpine Skybox + IBL reflections**, **ACES Filmic tone mapping**, **FXAA anti-aliasing**, **subtle sunlit bloom**, and **atmospheric horizon fog**.
  - Added native **glTF 2.0 skeletal rigged hero rower (`assets/models/hero_rower.glb`)** built on a CC0 stylized low-poly humanoid skeleton (31 bones, 1024×1024 embedded `CREW` singlet + shorts UV textures, Head-rigged baseball cap, and baked `RowingStroke` animation driven smoothly on the GPU by live handle position).
  - Upgraded fjord water to a custom Filament PBR material with dual-layer scrolling normal-mapped ripples, skybox IBL reflections, exact teardrop hull cutout, and lacy wake/oar-blade splash foam.

## [2027.01.02.2]

- Real-tablet 300% zoom character polish pass:
  - Upgraded `rower_torso_uv.png` to crisp `1024×1024` with `GL_TEXTURE_MAX_LEVEL = 1` in `TextureLoader` so `CREW` and all singlet seams stay razor-sharp on hardware GPUs.
  - Sculpted athletic arm contour (rounded deltoid cap → insertion taper → tricep belly → crisp elbow → forearm), taller bold-faceted cap with clearer U-arch rear cutout & cyan temple bands, and prominent curved cyan outer shorts thigh stripes.

## [2027.01.02]

- Dedicated hero rower character concept-art fidelity pass (300% zoom side-by-side matched):
  - **Sculpted proportions & directional key light:** Dedicated boat-heading-aligned upper-left-rear alpine key light illuminating the rower's left shoulder, neck & arm facets with warm bronze shading across the right side; compact athletic neck seamlessly overlapping the skull (zero neck gap) and sleeker V-tapered torso (`buildRowerTorsoTextured`).
  - **Athletic bent arms & rounded deltoids:** Upgraded zero-GC `DynamicGpuMesh` arm chain to 7 stations × 8 sides (`phase = 0.5f`) with smoothly sloped rounded deltoids and perspective-calibrated oar-level bent elbows across Catch, Drive, and Finish.
  - **Exact racerback singlet & typography (`rower_torso_uv.png`):** Horizontally pre-compensated bold off-white `CREW` centered cleanly between compact dark-navy shoulder strap triangles, crisp turquoise yoke & chevron wings, wide hexagonal ocean-teal center panel, and subtle cool slate-ice tapering lower flank wedges.
  - **Exact cap, hair & seated shorts:** Sleeker slate-charcoal faceted cap crown, deep navy rear dome, slim cyan temple bands above warm tucked ears, center-back-only dark hair arch cutout above a slim navy adjuster strap, and compact seated dark-navy shorts with curved outer cyan thigh stripes & neat tanned knee wedges.

## [2027.01.01.9]

- Final concept-art visual polish pass:
  - Luminous bright sunlit Twin Falls curtains & denser billowing base mist positioned prominently in view, plus lower alpine snowline framing upper-left & upper-right fjord ridges with snow-capped peaks.
  - Brighter sunlit back-fill lighting on the UV-mapped hero rower so the turquoise racerback and crisp white `CREW` wordmark pop cleanly, plus richer frothy oar-blade splash wakes.

## [2027.01.01.8]

- Full-screen Regatta Cockpit concept-art fidelity overhaul (HUD + Textured OpenGL ES 3.0 + Fjord Terrain + UV-Mapped Hero Character):
  - **Pixel-exact 1920×1080 (160 dpi) HUD overlays:** Rescaled all cockpit glass panels to match concept-art proportions — `146dp` frosted bottom dock with 5 individual rounded inner metric tiles & bold 46–54sp typography, `652dp` top broadcast banner with glowing cyan top accent strip & hanging rank pill, full-size `272dp` left `POWER CURVE` (smooth glowing cubic Bezier spline) & `STROKE` (Catch upper / Finish lower) + `DRAG` rail, and tall `276×506dp` `RACE MAP`.
  - **Textured OpenGL ES 3.0 pipeline (`TextureLoader`, `TexturedMesh`, `ObjLoader`):** Added mipmapped `GL_TEXTURE_2D` asset loading and pre-baked seamless normal/foam/cascade/mist/hero PNG textures.
  - **Normal-mapped fjord water:** Replaced smooth sine-wave blobs with dual-layer scrolling pre-baked high-frequency ripple normal maps, realistic dark alpine cliff/pine shore reflections, fine crisp sunlight sparkle glints, and lacy organic wake & oar-blade splash foam centered right on the spoon blades.
  - **Silky alpha-blended Twin Falls & dramatic fjord cliffs:** Rebuilt steep craggy dark-taupe/slate fjord walls rising sharply from the water, increased shoreline granite boulders & rich dark-emerald pine forest density, and replaced solid waterfall rectangles with curved alpha-blended scrolling cascade curtains + churning billowing base mist plumes.
  - **UV-mapped sculpted hero torso:** Bound the 16-sided faceted anatomical torso to a 512×512 anti-aliased racerback singlet texture (`rower_torso_uv.png`) featuring razor-sharp `CREW` typography, smooth curved turquoise/ocean-teal/navy paneling, and baked spine & waist ambient occlusion.

## [2027.01.01.7]

- Real-tablet concept-art perfection pass on hero rower, boat & oars:
  - Seamless zero-GC dynamic 6-station faceted anatomical arms (`addFacetedChain` + `DynamicGpuMesh`) eliminating shoulder & elbow joint creases completely across the entire rowing stroke.
  - Extended cockpit aft into the bottom dock (removing the blank white stern-deck gap), positioned the bold cyan V-chevron right beneath the bottom dock, slightly widened the pointed white bow framing the rower's neck, and angled the gleaming white+teal spoon blades right to the waterline cleanly above the dock corners.

## [2027.01.01.6]

- Exact Regatta Cockpit character & racing-shell overhaul matched side-by-side against concept art:
  - Crisp faceted low-poly hero rower with athletic proportions, sturdy neck, sculpted faceted deltoids & tucked 2-bone IK arms, exact racerback singlet graphics (bright turquoise yoke & curved outer flanks, ocean-teal center-back arch, flush dark-navy shoulder strap corners, crisp bold white `CREW` wordmark), dark-navy shorts & cyan-striped thighs, and fuller two-tone baseball cap with rear arch cutout & adjuster strap.
  - Sleek narrow white racing shell with pointed bow framing the neck, bold cyan stern V-chevron peeking cleanly below the bottom dock, bold silver open-triangle truss wing riggers with low-profile oarlock gates, and 100% collinear carbon sculling oars with lime collars and gleaming white+teal spoon blades sitting completely inside the viewport above the dock.

## [2027.01.01.5]

- Silky-smooth continuous forward motion on V2 ergometers: added 120 Hz hydrodynamic hull velocity/coasting integration between discrete stroke packets in `SessionAccumulator`, critically-damped per-frame visual glide phase-locking in `RiverGLRenderer`, and a blazing-fast zero-hash analytic 3-wave water fragment shader for higher GPU FPS.
- Concept-art hero rower & framing overhaul: unified smooth-shaded athletic body with dedicated smooth-edged curved racerback singlet patches (zero stair-stepping), bright turquoise V-shield + white `CREW` wordmark, sleek two-tone cap with rear strap & dark hair nape, horizontal-pull athletic 2-bone IK arms, and tuned Regatta Cockpit camera framing keeping the full rower & wing riggers cleanly above the bottom dock across Catch through Finish.

## [2027.01.01.4]

- Smooth-shaded athletic rower character overhaul: interpolated vertex normals on torso, trapezius bridges, proportionate neck, rounded head, subtle ears, snug cap, smooth muscular 2-bone IK arms, and crisp vector `CREW` back lettering on the racing singlet.
- Redesigned Race Map matching the Regatta Cockpit concept: taller frosted panel, subtle topographic canyon contours, graceful centered S-curve with glowing cyan/orange channels, non-overlapping `RAPIDS` (left) and `You` / Ghost labels (right).

## [2027.01.01.3]

- ~3x GPU frame-rate boost on mobile PowerVR hardware (720p hardware-upscaled 3D viewport with razor-sharp native 1080p Compose HUD + streamlined 2-octave FBM water ripples).
- Unbroken Twin Falls cascade ribbons pouring cleanly down the cliff face + cleaner Race Map `RAPIDS` label placement.

## [2027.01.01.2]

- Concept-art fidelity overhaul matching the Regatta Cockpit visual bar:
  - Organic multi-octave FBM rippled emerald-turquoise water (eliminating corrugated wave stripes) with alpine reflections, bank shadow depth, and oar-tip splash rings.
  - Luminous pale alpine sky, sweeping distant snow-capped mountain vista closing the fjord horizon, warm-taupe craggy cliffs with grassy shore slopes (removing the concrete canal band), denser slender 6-tiered alpine pines, and prominent Twin Falls with perched cliff pines right in view.
  - Higher-detail 12-sided sculpted athletic rower and hero concept-art camera framing.
  - Restyled unified centered frosted-glass 5-metric bottom dock with dividers, glowing area-filled Power Curve, ticked white-cyan Stroke gauge, and inline `You` / `RAPIDS` / Ghost labels on the Race Map.

## [2027.01.01]

- Full low-poly 3D Regatta Cockpit visual overhaul: reflective Fresnel turquoise fjord water with shoreline foam, V-wake, and hull cutout (zero water clipping into the cockpit), ridged snow-capped peaks, 5-tiered alpine pines, organic faceted clouds, and terraced waterfalls.
- Sculpted curved racing shell with tubular wing riggers, athletic low-poly rower, dynamic 2-bone IK arms locked to inboard oar looms, true backward-drive oar sweep with smooth dip/feathering, and boat drive surge.
- Procedural zero-asset rowing audio engine (ambient hull glide, oar-blade splash bursts, milestone chimes) with in-cockpit mute toggle.
- Three bundled starter waterways: `norwegian-fjords`, `river-of-kings`, and new 2K `sunset-harbor`, plus `.waterway`/`.zip` file and URL importer.
- Visual Boathouse racing-shell and jersey previews, post-row power-by-stroke chart, solo PB ghost racing, family profiles/leaderboards, challenges, and 12 trophies.
- Verified V2 ergometer telemetry with auto-calibrated handle Catch/Finish range, zero-regex 120 Hz parser, mid-range drag normalization, scoped HUD recompositions, and signed GitHub Releases SHA-256 updater.
