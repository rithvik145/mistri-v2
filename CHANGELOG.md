# Changelog

## 3.0 (versionCode 3), 2026-12-18

Built on the 2.0 source in this repository. The APK that was supplied (`Mistri.apk`, sent twice, byte-identical)
is version 1.0 (versionCode 1, debug-signed), so it was kept untouched in `original/` for reference only.
All 2.0 features and saved data (machines, baselines, alert history, settings) are kept; new fields in the saved
files are optional, so 2.0 data loads unchanged.

### Machine health check (new)
- Take or pick a photo; an on-device LiteRT (TensorFlow Lite) model suggests the machine type with a confidence.
  Below 50% the owner picks the type by hand. The bundled model is the general MobileNet v1 (ImageNet): it knows
  fans, washing machines, sewing machines and power tools, **not pumps, bare motors or compressors**. Drop a model
  trained on your own machine photos into `app/src/main/assets/ml/machine_type.tflite` (+ `machine_type_labels.txt`
  with one `MachineType` name per line) and it is used instead.
- Mount check before recording: the gyroscope and gravity confirm the phone is lying still, and two taps on the
  machine next to the phone confirm it is touching the machine (the PDF's tap test). It can be skipped.
- Records 10, 20 or 30 s of vibration with a live waveform, and shows the sampling rate the phone really delivers.
- Compares with the healthy reference: this machine's own learned baseline first, else a per-type baseline from
  a dataset (`assets/ml/baselines.json`, not present yet), else it offers to save this recording as normal.
- Result: Healthy / Warning / Critical with a score out of 100, the likely defect with a confidence, a chart of
  live vs. normal spectrum, a plain-language explanation and a suggested action, in English, Hindi and Tamil.
  Rule-based defects show "rule match strength", not a probability. A trained model's answer shows its confidence.
- Every check is saved (newest 200) and listed under "Health checks"; each can be exported as a PDF report and shared.
- Every result says it is a screening tool, not a certified diagnosis, and states the sampling rate and the
  highest frequency the phone can see (half the rate).

### Get help (new)
- Shown for Warning and Critical results and for live alerts. Tabs: Mechanics, Spare parts, My list.
- "Find near me" asks for location permission only then, gets one fix (no Google Play services) and searches
  OpenStreetMap through the Overpass API: name, distance, phone (opens the dialler) and directions (map app,
  or OpenStreetMap in the browser). The location is not saved.
- Spare-parts dealers are searched by shop type and by name, and ones whose name matches the defect come first
  (for example "bearing" for a bearing fault, "coupling/belt" for misalignment).
- Offline: your own list of mechanics and dealers (add, call, delete) and favourites; favourites also appear at
  the top of the Mechanics and Spare parts tabs without any search. "Save" on a search result adds it as a favourite.

### Features from the PDF that were missing or partial
- Misalignment: named when vibration at twice the running speed grows (spoken in all three languages).
- Nameplate speed is now used: rpm / 60 is the running frequency for the fault rules when a nameplate was read.
- Sound and vibration must agree: a sound change the accelerometer does not feel is treated as background noise
  and shown as a note, not an alert.
- Pretrained audio embedding (anomaly layer): YAMNet (AudioSet) scores each second of sound; distance from the
  machine's healthy average is a second way to raise the sound alert. Learned with "Learn again" while the
  microphone is on.
- Slow-drift detection: daily average vibration strength relative to the baseline; a climb of 20% a month or
  more over at least five days shows a "slowly getting worse" card on the home screen.
- Teach: during an alert, "Name this problem" stores the shape of the change; a later alert that looks the same
  shows "Looks like: loose bolt (you named this before)".

### Training pipeline for the dataset (`tools/train_defects.py`)
- Computes exactly the app's features (checked by a unit test against golden values), after resampling recordings
  to a phone rate (default 200 Hz), splits train/test **by recording**, trains a softmax classifier and writes
  `defect_model.json`, `baselines.json` and `training_report.md` into `app/src/main/assets/ml/`.
- **No dataset was provided, so no model is shipped and there are no accuracy numbers.** The app uses its
  vibration rules until a model is added. `--synthetic` runs a self-test on generated signals; its results say
  nothing about real machines and it refuses to write into the app.

### Other
- Version 3.0 (versionCode 3). LiteRT 1.4.2 added (2.x needs a newer Kotlin than the project uses).
- New permissions: approximate and precise location (asked only for "Find near me").
- Server prompt (`server/`) knows the MISALIGNMENT fault.
- The release APK is signed with a new key (the 2.0 key was not available). Android will not install it over an
  app signed with a different key: uninstall the old app first, which deletes its saved data.

### Known limits
- Phone accelerometers deliver about 100 to 500 Hz (often about 200 Hz on Android 12+), so they see vibration only
  up to half that. Bearing faults and other high-frequency problems are usually invisible to them.
- The photo model cannot recognise pumps, motors or compressors until a model trained on such photos is added.
- OpenStreetMap coverage of small repair shops in India is patchy, and phone numbers may be missing or old.
