# Mistri 3.0: feature checklist

Signed APK: `upgraded/app-v2.apk` (versionName 3.0, versionCode 3, APK signature v2, new release key).
Built and tested in a cloud Linux container: **132 unit tests pass** (JVM and Robolectric). There was no phone or
emulator, so nothing below was tried on real hardware. "Not tested" lists what only a device can show.

| Feature | Status | Where | Not tested |
|---|---|---|---|
| **A1** Photo → machine type (LiteRT), confidence, manual pick when low | Partial: works with the general ImageNet model, which can't recognise pumps, motors or compressors; no machine-photo dataset | `MachineType.kt`, `HealthCheckScreen.kt`, `assets/ml/mobilenet_*` | Running the model on a phone; real photos |
| **A2** Normal baseline per machine type from the dataset | Partial: loader and builder done; no dataset, so the machine's own learned baseline (or "save as normal") is used | `Health.kt` `loadTypeBaselines`, `tools/train_defects.py` | Real dataset baselines |
| **A3** 10–30 s recording, live waveform, sampling rate shown | Done | `Recorder.kt`, `HealthCheckScreen.kt` | Real accelerometer rates and noise |
| Mount check: gyroscope + tap test (PDF) | Done (in the health check) | `Recorder.kt` `TapFinder` | Tap thresholds on real machines |
| **A4** Compare FFT spectrum, RMS, peak frequencies | Done | `Health.kt` `assess` | On real machines |
| **A4** Classifier trained on the dataset's defects, train/test accuracy | Partial: pipeline, group-wise split, report and in-app model loader done; **no dataset → no model, no accuracy numbers** | `tools/train_defects.py`, `Health.kt` `DefectModel` | Real accuracy |
| **A5** Result: status, score /100, defect + confidence, chart, explanation, action | Done (3 languages) | `HealthCheckScreen.kt`, `HealthTexts.kt` | Hindi/Tamil wording should be reviewed by a native speaker |
| **A6** Check history | Done | `Health.kt` `CheckStore`, `ChecksScreen` | |
| **A6** PDF report export | Done; not run | `Report.kt`, `androidTest/ReportTest.kt` | PDF rendering (Robolectric has no PdfDocument; test moved to device tests) |
| **B1** "Get help" on Warning/Critical (and live alerts) | Done | `HelpScreen.kt`, `MainActivity.kt` | |
| **B2** Nearby mechanics: name, distance, tap to call, directions; location asked only then | Done (OpenStreetMap Overpass) | `Places.kt`, `HelpScreen.kt` | GPS fix, dialler, map app; live Overpass call (the connection from the build container was reset) |
| **B3** Spare-parts dealers filtered by defect | Done (shop types + name match, matches first) | `Places.kt` `defectKeywords` | Real search results |
| **B4** Offline local directory + favourite mechanic | Done | `Places.kt` `ContactStore`, `HelpScreen.kt` | |
| PDF: misalignment (2× running speed) | Done | `Faults.kt` | |
| PDF: nameplate rpm sets running frequency | Done | `Faults.kt`, `Engine.kt` | |
| PDF: sound/vibration agreement rejects ambient noise | Done | `Sound.kt` `soundIsMachine`, `Engine.kt` | Real rooms |
| PDF: pretrained audio embedding (anomaly layer) | Done (YAMNet) | `Embedding.kt`, `Engine.kt` | Running YAMNet on a phone; battery cost |
| PDF: slow-drift detector | Done | `Drift.kt` | Needs days of real use |
| PDF: Teach (name a fault, recognised next time) | Done | `Teach.kt`, `MistriScreen.kt` | |
| PDF: small local language model for follow-up questions | Skipped (several hundred MB; the 2.0 cloud explanation is kept) | | |
| PDF: offline Indic speech model | Skipped (the phone's text-to-speech with pre-written sentences is kept) | | |
| PDF: dry run, cavitation, bearing from sound | Skipped as named faults: they raise the general sound alert; bearing can come from a trained model | | |
| Honest limits: sampling rate shown, screening not diagnosis | Done (every result and PDF) | `HealthTexts.kt`, `Report.kt` | |
| Keep existing features and data, bump version | Done (3.0 / 3); 2.0 saved files load unchanged | `app/build.gradle.kts`, `Machines.kt` | Upgrade over a real 2.0 install (different key: needs uninstall) |
| Signed APK + CHANGELOG | Done | `upgraded/app-v2.apk`, `CHANGELOG.md` | |

## To finish when the dataset arrives

```
python3 tools/train_defects.py --manifest path/to/manifest.csv --dataset-name "Name of dataset" --rate 200
```

Then rebuild. The script prints the held-out accuracy and writes `training_report.md` next to the model.
