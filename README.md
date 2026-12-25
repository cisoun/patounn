# Patounn 🐾

A small Android app to keep track of the cats you meet in the street. The name comes from *patounne*, an affectionate French word for a cat’s paw.

## Features

- Photo grid of your cats, most recent first
- Add a cat with a photo, an optional name, an optional location (typed or from your current position), and a date and time
- Tap a cat in the grid to edit or remove it
- Data stays on the device: no account, no server

The app’s interface is in French.

## Build

Requires Android 8.0 (API 26) or later.

- **Android Studio:** open the project folder, let Gradle sync, then click **Run**.
- **GitHub Actions:** push the project to GitHub, then download the `Patounn-apk` artifact from the **Actions** tab.

## Tech

Kotlin, Jetpack Compose, Material 3, Coil.

## Limitations

Uninstalling the app deletes all saved cats. Debug APKs built by GitHub Actions use a new signing key on each run, so installing a newer build requires uninstalling the old one first.
