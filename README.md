# Crew

An open-source low-poly 3D rowing game for Android tablets and connected indoor rowers.

Row real and fictional waterways, race family ghost boats, complete daily/weekly/monthly challenges, unlock custom boats and trophies, and import community waterway packs.

<p align="center">
  <img src="docs/images/regatta-cockpit.jpg" alt="Crew Regatta Cockpit concept — close 3rd-person low-poly rowing HUD" width="840">
</p>

> **Work in progress.** Crew is under active development ahead of its first full release.

## Highlights

- **Connected rower sensors:** Reads live stroke kinematics, power curve, split, SPM, distance, drag control, and Bluetooth heart rate (plus a built-in simulated rower mode for testing on any Android device).
- **Regatta Cockpit HUD:** Close 3rd-person view from the rower to the bow with live power curve, stroke gauge, drag/current indicator, race minimap, and family ghost boats.
- **Progression & daily replayability:** Daily check-in streaks, rotating daily/weekly/monthly challenges, head-to-head ghost races, trophies, and unlockable custom boats & jerseys.
- **First-class custom waterways:** Every course—including built-in maps—uses an open `.waterway` pack format (`waterway.json` + optional `.glb` low-poly models) in [`waterways/`](waterways/). Import `.waterway` / `.zip` packs from storage or HTTPS URL directly inside the app.
- **In-app updates:** Checks GitHub Releases (stable or beta), verifies SHA-256 checksums, and installs updates directly in-app.

## Building

Requires JDK 17 and Android SDK (platform 35, build-tools 35):

```bash
cd android
./gradlew testReleaseUnitTest lintRelease assembleDebug
```

## Custom waterways

See [`waterways/README.md`](waterways/README.md) and [`waterways/SCHEMA.md`](waterways/SCHEMA.md) to author or share your own real or fictional waterways.

## License

MIT. See [LICENSE](LICENSE).
