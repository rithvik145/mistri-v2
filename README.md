# Mistri: the pocket machine doctor

Your phone feels your machine vibrate and tells you when it stops running like it usually does. Built for the iQOO Builders Cup, India Edition 2026 (Smart Living track).

This repository holds version 2.0 of the app. The earlier public code is at https://github.com/MozhiMukundhan/mistri-the-pocket-machine-doctor. See CHANGELOG.md for what changed.

## Build

```
./gradlew testDebugUnitTest assembleDebug
```

The release build needs a signing key kept outside the repository (see `app/build.gradle.kts`).
