"""Recording features, the spec cross-check, and drift. Pure numpy, no network.

Honest limits, also shown to the user:
- Phone microphones are not calibrated, so dB here is dBFS (relative), not sound
  pressure. Comparing with a manufacturer's dB(A) figure needs a calibration offset.
- Phone accelerometers sample at about 100-500 Hz, so vibration is seen only up to
  half the sampling rate (the Nyquist limit). Faster faults are invisible.
- A phone held or taped to a housing is not a mounted vibration sensor. Severity
  numbers are a screening estimate, not an ISO 10816 measurement.
"""
from __future__ import annotations

import csv
import math
import wave
from dataclasses import dataclass

import numpy as np

# ISO 10816-1 class I (small machines up to 15 kW): zone boundaries in mm/s RMS.
ISO_CLASS_I_GOOD = 1.8      # A/B: fine for long-term operation
ISO_CLASS_I_LIMIT = 4.5     # C/D: damage may occur

AUDIO_BANDS = [(20, 63), (63, 125), (125, 250), (250, 500), (500, 1000),
               (1000, 2000), (2000, 4000), (4000, 8000)]
VIB_BANDS = [(3, 6), (6, 12), (12, 25), (25, 50), (50, 100), (100, 200)]


# ---------- loading ----------

def load_wav(path: str) -> tuple[np.ndarray, int]:
    with wave.open(path, "rb") as w:
        rate, n, ch, width = w.getframerate(), w.getnframes(), w.getnchannels(), w.getsampwidth()
        raw = w.readframes(n)
    if width == 2:
        x = np.frombuffer(raw, "<i2").astype(np.float64) / 32768.0
    elif width == 4:
        x = np.frombuffer(raw, "<i4").astype(np.float64) / 2147483648.0
    elif width == 1:
        x = (np.frombuffer(raw, np.uint8).astype(np.float64) - 128) / 128.0
    else:
        raise ValueError(f"Unsupported WAV sample width {width}")
    if ch > 1:
        x = x.reshape(-1, ch).mean(axis=1)
    return x, rate


def load_vibration_csv(path: str) -> tuple[np.ndarray, float]:
    """CSV with header t,x,y,z (t in seconds, accel in m/s^2). Returns (N,3) array and rate."""
    t, xyz = [], []
    with open(path, newline="") as f:
        for row in csv.DictReader(f):
            t.append(float(row["t"]))
            xyz.append((float(row["x"]), float(row["y"]), float(row["z"])))
    t = np.asarray(t)
    if len(t) < 64:
        raise ValueError("Vibration file is too short.")
    rate = 1.0 / float(np.median(np.diff(t)))
    return np.asarray(xyz), rate


# ---------- features ----------

def _psd(x: np.ndarray, rate: float, nperseg: int) -> tuple[np.ndarray, np.ndarray]:
    """Welch PSD (one-sided, units^2/Hz). x is 1-D or (N, axes); axes are summed."""
    x = np.atleast_2d(x.T).T if x.ndim == 1 else x
    nperseg = min(nperseg, len(x))
    step = nperseg // 2
    win = np.hanning(nperseg)
    scale = 1.0 / (rate * (win ** 2).sum())
    acc, count = None, 0
    for start in range(0, len(x) - nperseg + 1, step):
        seg = x[start:start + nperseg]
        seg = (seg - seg.mean(axis=0)) * win[:, None]
        p = (np.abs(np.fft.rfft(seg, axis=0)) ** 2).sum(axis=1) * scale
        p[1:-1] *= 2
        acc = p if acc is None else acc + p
        count += 1
    return np.fft.rfftfreq(nperseg, 1 / rate), acc / count


def _band_log(f, p, bands):
    df = f[1] - f[0]
    return [float(math.log10(p[(f >= lo) & (f < hi)].sum() * df + 1e-12)) for lo, hi in bands]


def _peaks(f, p, fmin, n=3):
    m = f >= fmin
    fm, pm = f[m], p[m]
    if len(pm) < 3:
        return []
    idx = [i for i in range(1, len(pm) - 1) if pm[i] >= pm[i - 1] and pm[i] >= pm[i + 1]]
    idx.sort(key=lambda i: pm[i], reverse=True)
    top = pm[idx[0]] if idx else 1
    return [{"hz": round(float(fm[i]), 2), "rel": round(float(pm[i] / top), 3)} for i in idx[:n]]


def _windows(x, rate, bands, nperseg, win_s=1.0):
    """Per-window band energies; used for the baseline's spread and for drift."""
    step = int(rate * win_s)
    out = []
    for s in range(0, len(x) - step + 1, step):
        f, p = _psd(x[s:s + step], rate, nperseg)
        out.append(_band_log(f, p, bands))
    return np.asarray(out)


@dataclass
class Features:
    kind: str                 # "audio" or "vibration"
    rate: float
    duration_s: float
    level: float              # audio: dBFS RMS; vibration: accel RMS m/s^2 (gravity removed)
    clip_fraction: float
    peaks: list
    bands: list
    band_mean: list
    band_std: list
    velocity_mm_s: float | None = None

    @property
    def nyquist(self) -> float:
        return self.rate / 2

    def to_dict(self) -> dict:
        d = dict(self.__dict__)
        d["nyquist_hz"] = round(self.nyquist, 1)
        return d


def audio_features(x: np.ndarray, rate: int) -> Features:
    rms = float(np.sqrt(np.mean(x ** 2)) + 1e-12)
    f, p = _psd(x, rate, 8192)
    w = _windows(x, rate, AUDIO_BANDS, 4096)
    return Features("audio", float(rate), len(x) / rate, round(20 * math.log10(rms), 1),
                    float(np.mean(np.abs(x) > 0.99)), _peaks(f, p, 20), _band_log(f, p, AUDIO_BANDS),
                    w.mean(0).tolist(), (w.std(0) + 0.05).tolist())


def vibration_features(xyz: np.ndarray, rate: float) -> Features:
    a = xyz - xyz.mean(axis=0)                      # remove gravity and sensor offset
    rms = float(np.sqrt((a ** 2).sum(axis=1).mean()))
    f, p = _psd(a, rate, 512)
    hi = min(1000.0, rate / 2 * 0.9)
    m = (f >= 10) & (f <= hi)                       # ISO 10816 band is 10-1000 Hz
    df = f[1] - f[0]
    vel = float(np.sqrt((p[m] / (2 * np.pi * f[m]) ** 2).sum() * df)) * 1000 if m.any() else None
    bands = [b for b in VIB_BANDS if b[1] <= rate / 2]
    w = _windows(a, rate, bands, 256)
    return Features("vibration", rate, len(a) / rate, round(rms, 4), 0.0, _peaks(f, p, 3),
                    _band_log(f, p, bands), w.mean(0).tolist(), (w.std(0) + 0.05).tolist(),
                    None if vel is None else round(vel, 3))


# ---------- spec cross-check ----------

def _check(name, status, measured, expected, note, source=None):
    return {"check": name, "status": status, "measured": measured, "expected": expected,
            "note": note, "source": source}


def spec_compare(audio: dict | None, vib: dict | None, specs: dict, *,
                 min_seconds: float, mic_offset_db: float | None = None,
                 distance_m: float = 1.0) -> dict:
    """Compare recording features with web-sourced specs.

    specs keys (all optional): rpm_min, rpm_max, noise_db, noise_distance_m,
    vibration_mm_s, and "<key>_source" URLs. Returns {"overall", "checks"}.
    """
    checks = []
    src = lambda k: specs.get(f"{k}_source")

    # 1. Is the recording usable at all?
    for feat in (audio, vib):
        if not feat:
            continue
        k = feat["kind"]
        if feat["duration_s"] < min_seconds:
            checks.append(_check(f"{k} length", "fail", f"{feat['duration_s']:.0f} s", f">= {min_seconds:.0f} s",
                                 "Recording is too short to learn from."))
        if k == "audio" and feat["level"] < -60:
            checks.append(_check("audio level", "fail", f"{feat['level']} dBFS", "> -60 dBFS",
                                 "Almost silent. Is the machine running and the phone close to it?"))
        if feat["clip_fraction"] > 0.01:
            checks.append(_check("audio clipping", "warn", f"{feat['clip_fraction']:.1%}", "< 1%",
                                 "Sound is too loud for the microphone. Move the phone a little further away."))

    # 2. Running speed: the strongest vibration should sit at RPM/60 or a low harmonic.
    if specs.get("rpm_min") or specs.get("rpm_max"):
        lo = (specs.get("rpm_min") or specs["rpm_max"]) / 60 * 0.9   # induction motors slip below sync speed
        hi = (specs.get("rpm_max") or specs["rpm_min"]) / 60 * 1.05
        feat = vib if vib and hi < vib["nyquist_hz"] else audio
        if not feat or hi >= feat["nyquist_hz"]:
            checks.append(_check("running speed", "not_checkable", None, f"{lo:.0f}-{hi:.0f} Hz",
                                 "The phone's sampling rate is too low to see this speed.", src("rpm")))
        else:
            peaks = feat["peaks"]
            top = peaks[0] if peaks else None
            at_speed = max((pk["rel"] for pk in peaks if lo <= pk["hz"] <= hi), default=0.0)
            top_at_2x = top is not None and 2 * lo <= top["hz"] <= 2 * hi
            if top_at_2x and at_speed < 0.5:
                status, note = "warn", "Strongest tone is at twice the rated speed. This can mean misalignment or looseness."
            elif at_speed >= 0.3:
                status, note = "pass", "A strong tone matches the rated speed."
            else:
                status, note = "warn", ("No clear tone at the rated speed. Could be background noise, "
                                        "a different speed setting, or a fault.")
            top = top["hz"] if top else None
            checks.append(_check("running speed", status, f"top peak {top} Hz ({feat['kind']})",
                                 f"{lo:.1f}-{hi:.1f} Hz", note, src("rpm")))

    # 3. Loudness, only if the microphone has been calibrated.
    if specs.get("noise_db") is not None:
        if audio is None or mic_offset_db is None:
            checks.append(_check("loudness", "not_checkable", None, f"{specs['noise_db']} dB",
                                 "Phone microphones are not calibrated, so we cannot compare with the maker's dB figure.",
                                 src("noise_db")))
        else:
            spl = audio["level"] + mic_offset_db
            spl_at_spec = spl + 20 * math.log10(distance_m / specs.get("noise_distance_m", 1.0))
            over = spl_at_spec - specs["noise_db"]
            status = "fail" if over > 10 else "warn" if over > 5 else "pass"
            checks.append(_check("loudness", status, f"{spl_at_spec:.0f} dB", f"<= {specs['noise_db']} dB",
                                 f"{over:+.0f} dB compared with the rated level.", src("noise_db")))

    # 4. Vibration severity: maker's limit if known, else ISO 10816-1 class I zones.
    if vib and vib.get("velocity_mm_s") is not None:
        v = vib["velocity_mm_s"]
        if specs.get("vibration_mm_s"):
            limit = specs["vibration_mm_s"]
            status = "fail" if v > 2 * limit else "warn" if v > limit else "pass"
            checks.append(_check("vibration", status, f"{v:.2f} mm/s", f"<= {limit} mm/s",
                                 "Estimate from the phone, not a mounted sensor.", src("vibration_mm_s")))
        else:
            status = "fail" if v > ISO_CLASS_I_LIMIT else "warn" if v > ISO_CLASS_I_GOOD else "pass"
            checks.append(_check("vibration", status, f"{v:.2f} mm/s", f"<= {ISO_CLASS_I_GOOD} mm/s (ISO 10816-1 class I)",
                                 "General limit for small machines; estimate from the phone, not a mounted sensor."))

    statuses = [c["status"] for c in checks]
    if "fail" in statuses:
        overall = "fail"
    elif "warn" in statuses or not any(s == "pass" for s in statuses):
        overall = "warn"   # nothing could be compared: don't call it a pass
    else:
        overall = "pass"
    return {"overall": overall, "checks": checks}


# ---------- drift (later monitoring) ----------

def drift(baseline: dict, live: dict) -> dict:
    """Compare live features with a saved baseline channel (same kind)."""
    mean, std = np.asarray(baseline["band_mean"]), np.asarray(baseline["band_std"])
    now = np.asarray(live["band_mean"][: len(mean)])   # same 1 s windows as the baseline
    z = (now - mean) / std
    level_change = live["level"] - baseline["level"]
    if live["kind"] == "vibration":
        level_change = 20 * math.log10((live["level"] + 1e-9) / (baseline["level"] + 1e-9))
    score = float(np.mean(np.abs(z)))
    status = "alert" if score > 6 or level_change > 10 else "watch" if score > 3 or level_change > 5 else "ok"
    better = level_change < -6 and float(np.mean(z)) < -3
    return {"status": status, "score": round(score, 2), "level_change_db": round(level_change, 1),
            "worst_band": int(np.argmax(np.abs(z))), "much_better_than_baseline": better}
