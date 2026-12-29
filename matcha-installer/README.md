# Matcha Client Installer

A small cross-platform (Windows/macOS/Linux) desktop installer for Matcha Client, built with
[Tauri](https://tauri.app/) (Rust backend, vanilla HTML/CSS/JS frontend).

It fetches the latest client release from GitHub, downloads `client.jar` and `manifest.json`,
optionally fetches OptiFine, and installs everything into the local Minecraft launcher
(`versions/`, `libraries/`, and `launcher_profiles.json`) the same way
`matcha-gradle-plugin`'s `installToLauncher` task does for local development.

## Development

```sh
npm install
npm run tauri dev
```

## Building

```sh
npm run tauri build
```

Release builds are produced by `.github/workflows/installer-release.yml`, triggered by publishing
a GitHub release tagged `installer-vX.Y.Z`.
