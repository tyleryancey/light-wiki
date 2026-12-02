# Cyclopedia

TODO: one paragraph, in your own words — what this tool does and who it's for. See `docs/README-CHECKLIST.md` in light-workspace for what makes this section good.

## Screenshots

TODO: device/emulator captures of the actual states a user sees.

## Install (sideload)

TODO: download the latest release APK from [Releases](https://github.com/tyleryancey/light-cyclopedia/releases) and sideload it via Android Studio / adb, per the LightOS developer docs.

## LP3 / LightOS compatibility

TODO: state what was actually tested — emulator vs. physical Light Phone III, LightOS version. Tool ID: `dev.tyler.cyclopedia`.

## Build from source

```
git clone https://github.com/tyleryancey/light-cyclopedia.git
cd $(basename tyleryancey/light-cyclopedia)
./gradlew :tool:assembleRelease
```

Building against the SDK's GitHub Packages artifacts requires a GitHub token with `read:packages` scope, set as `GH_PACKAGES_USER`/`GH_PACKAGES_TOKEN` env vars or `gpr.user`/`gpr.key` in `local.properties`.

## Attribution

Built on [lightphone/light-sdk](https://github.com/lightphone/light-sdk). This repo inherits its MIT license.
