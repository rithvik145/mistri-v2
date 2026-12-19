# Verified-baseline agent

The problem: the app learns "normal" from the first recording. If the machine is already faulty at that point, the fault becomes the normal and is never reported.

This agent checks the machine before and during baseline learning:

1. It checks a photo against healthy references from the web.
2. It checks the recording against the maker's specs.

Only then does it save the baseline.

Starter code is in Python, using the Claude API with a manual tool loop. It sits beside the Android app and isn't wired into it yet (see "Connecting to the Mistri app").

## 1. Architecture

```
 Phone app (or cli.py)                    This service                             Outside
 ─────────────────────                    ────────────                             ───────
 camera, mic, accelerometer ──UserIO──►  Agent loop (agent.py)
 confirm dialogs           ◄──────────    │  Claude: chats, picks the next tool ─────► Claude API
                                          ▼
                                         Tools (tools.py) ── gate checks (state.py)
                                          ├ image_upload      local photo checks (imagecheck.py)
                                          ├ vision_analyze    Claude vision + label OCR ──────► Claude API (photo)
                                          ├ web_search        Claude web search, TEXT ONLY ───► web
                                          ├ reference_compare reference photos downloaded here,
                                          │                   then Claude vision ─────────────► Claude API (photo)
                                          ├ audio_record      phone records; features (signals.py)
                                          ├ spec_compare      numpy rules vs web specs
                                          └ baseline_store    JSON + photo copy on this device (store.py)
 later: monitor ──────────────────────►  drift() vs saved baseline (signals.py)
```

Design decisions:

- **Code enforces the gate, not the prompt.** The model can ask for any tool, but `state.py` decides whether it runs. An Unhealthy verdict blocks recording. A failed spec check blocks saving. The model can't argue past either.
- **Only the user can give consent.** For a Suspect verdict, a device with no web reference, or recording warnings, the tool itself asks the user through `UserIO.confirm`. The model can't say "the user agreed".
- **The model doesn't set the final confidence.** It suggests one, then code applies caps: no reference means at most 50, no matching reference photo at most 70, a poor photo or uncertain identity at most 60, and Healthy at most 90 (a photo can't show internal faults). These caps are heuristics, not calibrated probabilities.
- **Links are checked against what was actually searched.** Any source URL that didn't come from a real search result or fetched page is dropped, so made-up links never reach the user.
- **Privacy:**
  - The user's photo goes only to the Claude API vision calls. It is re-encoded first, which drops EXIF data such as GPS and serial numbers.
  - Web search gets only text (brand, model, type).
  - Reference photos are downloaded to this service; the user's photo is never uploaded to a search engine or reverse image search.
  - Baselines are stored locally in a folder only the owner can read (mode 700).
- **Why a manual loop and not Managed Agents:** the consent prompts and gate must run in our own code between tool calls, the recording happens on the phone, and Managed Agents keeps session history (including photos) on Anthropic's side until deleted. That conflicts with the privacy rule.
- **Model:**
  - `claude-opus-5-5` with adaptive thinking and an explicit effort setting: medium for the loop, high for the photo comparison, low for extraction.
  - Server-side refusal fallback (`fallbacks: "default"`) is on. To turn it off, delete `FALLBACK` in `llm.py`.

### Agent flow

```mermaid
flowchart TD
    A[Start] --> B[image_upload: full machine]
    B -->|blurry / dark / small| B2[Explain the problem, ask again, up to 3 tries] --> B
    B --> C[image_upload: label + close-ups of wear]
    C --> D[vision_analyze: brand, model, type, OCR]
    D -->|confidence under 60 or no model| D2[User confirms or types the model] --> D
    D --> E[web_search: text only]
    E --> F[reference_compare]
    F --> G{Verdict}
    G -->|Unhealthy| X[Blocked: say what to repair, re-check after]
    G -->|Suspect| H{User checked it and confirms?}
    H -->|no| X2[Stop: check or fix first]
    H -->|yes| R
    G -->|Healthy| N{Reliable web reference?}
    N -->|no| V{User confirms it works well?}
    V -->|no| X2
    V -->|yes| R
    N -->|yes| R[audio_record: N minutes]
    R --> S[spec_compare]
    S -->|fail| X3[Not saved: show the difference, suggest a check or a new recording]
    S -->|warn| W{User accepts the warnings?}
    W -->|no| X3
    W -->|yes| T
    S -->|pass| T[baseline_store: trust = verified or user_confirmed]
    T --> M[Later monitoring: drift vs baseline]
    M -->|much better than baseline| Q[Baseline may have been faulty: offer to re-learn]
```

## 2. Tools

| Tool | Inputs | Outputs | Gate |
|---|---|---|---|
| `image_upload` | `role`: full / label / closeup; `guidance`: text shown with the camera | `accepted`, `problems[]`, `tries_left`, `low_quality` | Re-prompts up to 3 times; then accepts and marks the photo low quality |
| `vision_analyze` | `user_model_hint` ("" if none) | `brand`, `model`, `device_type`, `label_text`, `confidence` 0-100, `full_device_visible`, `label_readable`, `photo_problems[]`, `needs_user_confirmation`, `source` (photo/user) | Needs a full photo. Clears any earlier verdict. |
| `web_search` | `brand`, `model`, `device_type` | `reliable`, `matched_model`, `specs` (rpm_min/max, noise_db, noise_distance_m, vibration_mm_s, power_w, current_a, max_temp_c, each with `<field>_source`), `failure_signs[]`, `sources[]`, `reference_photos_found` | Needs an identified device. Sends text only. |
| `reference_compare` | none (uses the session) | `verdict` Healthy/Suspect/Unhealthy, `confidence`, `findings[]` (`finding`, `severity`, `photo_index`, `region`, `box` as 0-1 fractions), `summary`, `confidence_limited_because[]`, `sources[]` | Needs `web_search` to have run, even if it found nothing |
| `audio_record` | `minutes` 0.5-10, `mode` audio/vibration/both | `recorded`, per channel: `seconds`, `sampling_rate_hz`, `can_see_up_to_hz`, `top_peaks` | Refused if Unhealthy. Asks the user if Suspect or there's no reference. |
| `spec_compare` | `distance_m` | `overall` pass/warn/fail, `checks[]` (`check`, `status`, `measured`, `expected`, `note`, `source`), `can_save` | Needs a recording |
| `baseline_store` | none | `saved`, `id`, `path`, `trust` | Refused on spec fail. Asks the user on warn. |

How `spec_compare` decides (`signals.py`):

| Check | Pass | Warn | Fail |
|---|---|---|---|
| Recording usable | at least the minimum length, not silent | clipping over 1% | too short, or silent (below -60 dBFS) |
| Running speed: strongest tone vs rated RPM/60 | strong tone at speed | tone at 2x speed, or no clear tone | never fails on its own (background noise can hide the tone) |
| Loudness vs maker's dB | within +5 dB | +5 to +10 dB | over +10 dB. Only with a calibrated mic; otherwise `not_checkable` |
| Vibration velocity (mm/s RMS, 10 Hz up to the phone's limit) | within the maker's limit, else ISO 10816-1 class I up to 1.8 | up to 2x the limit, or 1.8 to 4.5 | over 2x the limit, or over 4.5 |
| Nothing could be compared | | overall becomes warn, never a silent pass | |

Monitoring compares the band energies of a live recording with the baseline, using 1-second windows and the baseline's spread.

- **Status:** `ok`, `watch` or `alert`.
- **Much better than baseline:** if the machine becomes much quieter or smoother than its baseline, it reports that too. This catches a baseline that was learned from a faulty machine.

## 3. System prompt

Also in `baseline_agent/prompts.py`:

```text
You help a non-technical person teach a machine-monitoring app what their machine sounds and feels like when it is healthy (its "baseline"). A baseline learned from a machine that is already faulty hides that fault forever, so you check the machine first.

How to work
1. Ask for a clear photo with image_upload (role "full"): good light, the whole machine in frame. Then ask for a close-up of the label/model plate (role "label") and close-ups of any wear, damage, leaks, rust or loose parts (role "closeup"). If image_upload says the photo is not usable, explain the problem in one line and ask again.
2. Identify the machine with vision_analyze. If confidence is below 60 or the model is empty, ask the user to confirm or type the model number, then call vision_analyze again with user_model_hint.
3. Call web_search with the brand, model and type.
4. Call reference_compare. Tell the user the verdict, the confidence and each finding with where it is on the photo, and list the source links.
5. Gate:
   - Healthy: call audio_record. Tell the user how long and what to do first.
   - Suspect: say what looks wrong and suggest checking or fixing it first. If they want to go on anyway, call audio_record; it asks them to confirm.
   - Unhealthy: do not record. Say what to repair, and that they can start again after.
   If web_search found no reliable reference, say so plainly; audio_record will ask the user to confirm the machine is working well.
6. After recording, call spec_compare and show the differences in plain words.
7. If it passes, call baseline_store. If it has warnings, baseline_store asks the user. If it fails, explain the difference and suggest a check or a new recording.

Rules
- Never claim certainty. Always give the confidence score and the source links. A photo cannot show internal faults; a phone is a screening tool, not a certified test.
- The tools enforce the gate. If a tool refuses, explain the reason; never try to work around it.
- Do not decide for the user that they confirmed something. Only the tools record consent.
- Keep replies short: a few plain sentences, no jargon. If you use a number, say what it means.
- The user's photos and recordings stay private. Do not repeat label serial numbers or location details back unless needed.
```

## 4. Code

```
agent/
  baseline_agent/
    state.py       session + gate rules
    tools.py       tool schemas (strict) + implementations + confidence caps
    llm.py         vision_analyze, web_search, reference_compare (Claude API)
    imagecheck.py  blur / exposure / size checks; resize to the model's image size
    signals.py     WAV + accelerometer CSV features, spec_compare, drift
    store.py       local baseline store
    agent.py       manual tool loop
    cli.py         terminal UserIO; `onboard` and `monitor` commands
  tests/           29 tests, with a fake Claude client and fake sensors
```

Run:

```bash
cd agent && pip install -r requirements.txt
```

```bash
ant auth login   # or set ANTHROPIC_API_KEY
```

```bash
python -m baseline_agent.cli onboard
```

```bash
python -m baseline_agent.cli monitor <baseline-id> --wav live.wav --vib live.csv
```

```bash
python -m pytest -q
```

Input formats:

- **Sound:** WAV.
- **Vibration:** CSV with columns `t,x,y,z` (seconds, m/s²), which is what Android's accelerometer gives.

Optional settings:

- **Image search:** set `GOOGLE_CSE_KEY` and `GOOGLE_CSE_ID` to add Google Programmable Search image results as reference photos. This is a text query by model name; the user's photo is never sent.
- **Loudness check:** set `Config.mic_offset_db` only after calibrating the phone's microphone against a sound meter.

## 5. Edge cases

| Case | What happens |
|---|---|
| Blurry, dark or tiny photo | Local check before any model call, with a plain reason ("Hold the phone still and tap to focus"). After 3 tries it is accepted as low quality and confidence is capped at 60. |
| Whole machine not in frame, label unreadable | `vision_analyze` reports it. The prompt asks for another photo; confidence is capped at 60. |
| Not a machine / unreadable file | `image_upload` rejects it ("Could not open the photo"). |
| Unknown model / low confidence | `needs_user_confirmation` is true. The agent asks the user to confirm or type the model and runs `vision_analyze` again; the record keeps `source: user`. |
| User types a different model later | The verdict and references are cleared. The search and photo check must run again before recording. |
| No web results, or only generic info | `reliable: false` and confidence is capped at 50. The user must confirm the machine works well. Only the general ISO limit is used for vibration. The baseline is saved as `trust: user_confirmed`. |
| Model makes up a link or figure | Links not found in real search results are dropped. Missing figures are 0 and skipped; "nothing compared" never counts as a pass. |
| Reference photo shows a different model | The model marks it non-matching, so it isn't counted and confidence is capped at 70. |
| Rated speed above what the phone can sample | Marked `not_checkable` with the reason; it is not guessed. |
| User lies about health (says "yes, it's fine") | The recording check still runs: a sharp deviation from the maker's specs or the ISO limit is refused whatever the user says. Consent is stored and the baseline is marked `user_confirmed`. Monitoring flags a baseline that turns out worse than later recordings ("much better than baseline"). It can't catch a fault that is invisible in the photo, within spec, and constant, and the app says so. |
| User tries to skip ahead ("just save it") | The tools refuse in code; the model explains why. |
| Model refuses a request | Server-side fallback retries on another model. If everything refuses, the user gets a plain message. |
| Sampling rate changes between baseline and monitoring (other phone) | `monitor` warns that results may differ. |

## Honest limits

- **Not run against the live API:** this environment has no API key. Every model call is tested only with a fake client. Before relying on this, run `onboard` once with a key and check the vision and search outputs.
- **Photos only show the outside.** Bearing wear, winding faults and internal imbalance aren't visible. The photo check is a screen, not a diagnosis.
- **Phone microphones aren't calibrated.** dB here is relative (dBFS); comparing with a maker's dB(A) needs a calibration offset.
- **Phone accelerometers sample at about 100-500 Hz,** so they only see up to half that rate. A phone held against a housing is not a mounted sensor, so the mm/s value is an estimate.
- **Confidence numbers are heuristics.** They haven't been calibrated on labelled photos of healthy and faulty machines.
- **Google Lens / reverse image search isn't used.** It would upload the user's photo to a search engine, which the privacy rule forbids. Reference photos come from text search instead.

## Connecting to the Mistri app

The Android app already records 200 Hz accelerometer data and learns baselines on the device. To use this agent:

1. Run it as a small service.
2. Implement `UserIO` in the app: the camera for `ask_photo`, a dialog for `confirm`, and the existing recorder for `record`, exported as the CSV above.
3. Save only baselines this service approved.

This is not built yet.
