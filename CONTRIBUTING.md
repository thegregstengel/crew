# Contributing to Crew

Contributions are welcome—both code improvements and community waterway packs.

## Before you start

- For a bug, open an [issue](https://github.com/thegregstengel/crew/issues/new/choose).
- For a security problem, follow [SECURITY.md](SECURITY.md) instead of opening a public issue.
- For new waterways, read [`waterways/README.md`](waterways/README.md) and [`waterways/SCHEMA.md`](waterways/SCHEMA.md).

## Pull requests

1. Fork the repository and work on a branch.
2. Run the CI checks before opening a PR:

   ```bash
   cd android
   ./gradlew testReleaseUnitTest lintRelease
   ```

3. Add a line under `## [Unreleased]` in [CHANGELOG.md](CHANGELOG.md) for user-visible changes.
4. Open a pull request against `main` describing what changed and how you tested it.

## Ground rules

- **Never commit secrets or device data.** No keystores, passwords, or device dumps.
- **Keep third-party IP out of the main repo.** Built-in waterways must use original or public-domain names and assets. Community-created fictional waterways should be distributed as external `.waterway` packs.
- **Clean-room code only.** All code and assets submitted to Crew must be original work compatible with the MIT License.

By contributing, you agree that your contributions are licensed under the [MIT License](LICENSE).
