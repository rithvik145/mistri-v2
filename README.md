# Mistri: the pocket machine doctor

Your phone feels your machine vibrate and tells you when it stops running like it usually does. Built for the iQOO Builders Cup, India Edition 2026 (Smart Living track).

This repository holds version 3.0 of the app: a photo-to-results machine health check, nearby help after a defect, and the PDF's remaining features. The earlier public code is at https://github.com/MozhiMukundhan/mistri-the-pocket-machine-doctor. See CHANGELOG.md for what changed.

## Build

```
./gradlew testDebugUnitTest assembleDebug
```

The release build needs a signing key kept outside the repository (see `app/build.gradle.kts`).

Gradle needs JDK 25 (see `gradle/gradle-daemon-jvm.properties`) and an Android SDK with platform 37.

## Defect model from a dataset

`tools/train_defects.py` trains the health check's defect classifier from a labelled vibration dataset and builds
per-machine-type healthy baselines, using exactly the app's features at a phone's sampling rate. Run it with
`--help` for the manifest format. The app falls back to its built-in vibration rules when no model is present.
