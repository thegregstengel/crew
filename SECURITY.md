# Security Policy

Crew reads local serial/Bluetooth fitness telemetry, imports user-supplied `.waterway` / `.zip` map packs, and downloads and installs updates from GitHub Releases. Please report security issues privately.

## Report a problem

Use [GitHub private vulnerability reporting](https://github.com/thegregstengel/crew/security/advisories/new).
Do not open a public issue. Include:

- The Crew version (from **Settings > Updates**).
- What an attacker could do and what prerequisites are required.
- Steps to reproduce.

## Supported versions

Only the latest release receives security fixes.

## What's in scope

- The Crew Android app, including the in-app updater and SHA-256 checksum verification.
- The `.waterway` / `.zip` pack importer (zip-slip, malformed JSON/GLB handling, resource limits).
- Local telemetry transport and IPC handling.
- The release workflow and APK signing.
