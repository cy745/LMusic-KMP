# Code signing policy

## Current distribution

- **Windows** — The x64 installer is unsigned. SignPath signing is pending approval and integration.
- **macOS** — The packaging workflow signs with Developer ID, submits the DMG for Apple notarization, staples the ticket and verifies the result.
- **Android** — The workflow builds a signed release APK and checks it with `apksigner verify`.
- **Linux** — The DEB has no separate publisher signature. A SHA-256 checksum only checks file integrity against a trusted digest.
- **iOS** — Optional [TestFlight distribution](docs/testflight.md) uses a separate Apple signing and review process.

See the [shared packaging workflow](.github/workflows/packages.yml) for the checks performed by CI.

## Proposed Windows signing scope

Only the final Windows x64 Setup executable built by the [release workflow](.github/workflows/release.yml) from a reviewed commit on `main` is proposed for signing. The release tag is created at that commit when the verified draft is published. We do not request separate signatures for third-party binaries, update archives or Snapshot builds.

The workflow pins [SetupKit](https://github.com/cy745/setupkit-kmp) via the [Gradle version catalog](gradle/libs.versions.toml) and resolves both the plugin and runtime from Maven Central. The Windows build includes [Kotlin/Native dependency adaptations](target-overrides/README.md), a [Compose window patch](docs/patches/desktop-native-window-atomic-resize.patch) and a [source change to Okio](tools/windows-native-setup/player_okio.py) that allows shared reads of data.kres.

The approver will check the source revision, build origin, product name and version before authorizing each request. The release process must verify the resulting signature and use the signed file for published sizes and checksums.

## Windows signing responsibilities

- Committer and reviewer — [cy745](https://github.com/cy745)
- Signing approver — [cy745](https://github.com/cy745), with manual approval and multi-factor authentication

## Attribution for future SignPath-signed releases

Free code signing provided by [SignPath.io](https://about.signpath.io/), certificate by [SignPath Foundation](https://signpath.org/).

See the [privacy policy](PRIVACY.md) for local storage, update requests and optional network services.
