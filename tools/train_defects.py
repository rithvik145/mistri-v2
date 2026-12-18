#!/usr/bin/env python3
"""
Trains Mistri's defect classifier and builds per-machine-type healthy baselines from a labelled vibration dataset.

The features are computed exactly as the app computes them (Detector.kt `analyze`): 512-sample windows with 50%
overlap, Hann window, power spectrum summed over the axes, 8 log band energies from 3 to 100 Hz plus the overall
level. Recordings are first resampled to the phone's rate (default 200 Hz), because a model trained on 12 kHz lab
data would rely on frequencies a phone accelerometer never sees.

Input: a manifest CSV with columns
    path,label,machine_type[,sample_rate][,group][,units]
  path          file with the signal: .csv/.txt (1 to 3 numeric columns), .npy, or .mat (first *DE_time or numeric array)
  label         "normal" or the defect name (imbalance, misalignment, looseness, bearing_..., ...)
  machine_type  one of FAN, WATER_PUMP, MOTOR, COMPRESSOR, WASHING_MACHINE, SEWING_MACHINE, POWER_TOOL, OTHER
  sample_rate   Hz of the recording (or pass --sample-rate for all)
  group         the physical machine or test rig the recording came from (defaults to machine_type). The healthy
                reference for each recording is the normal recordings of its group, from the training split only.
  units         "g" or "ms2" (default: --units)

Train/test split is by recording (never windows of one recording on both sides), stratified by label.
Accuracy is reported on the held-out recordings, per window and per recording (majority vote).

Outputs (into --out, default app/src/main/assets/ml):
    defect_model.json   softmax model the app loads (Health.kt DefectModel)
    baselines.json      healthy reference per machine type (Health.kt loadTypeBaselines)
    training_report.md  the numbers, including the confusion matrix, for the CHANGELOG

--synthetic runs the whole pipeline on generated signals to check the code. Its numbers say nothing about real
machines and it refuses to write into the app's assets.
"""
import argparse
import csv
import json
import math
import os
import sys
from collections import Counter, defaultdict

import numpy as np
from scipy.signal import resample_poly
from sklearn.linear_model import LogisticRegression
from sklearn.metrics import accuracy_score, confusion_matrix
from sklearn.model_selection import StratifiedShuffleSplit

WINDOW = 512
BAND_EDGES_HZ = [3.0, 8.0, 13.0, 18.0, 25.0, 35.0, 50.0, 70.0, 100.0]
MACHINE_TYPES = ["FAN", "WATER_PUMP", "MOTOR", "COMPRESSOR", "WASHING_MACHINE", "SEWING_MACHINE", "POWER_TOOL", "OTHER"]
G = 9.80665


def analyze(axes, rate):
    """Port of Detector.kt analyze(). axes: list of 1-D float arrays of length WINDOW (power of two)."""
    n = len(axes[0])
    power = np.zeros(n // 2)
    variance = 0.0
    i = np.arange(n)
    hann = 0.5 - 0.5 * np.cos(2 * np.pi * i / (n - 1))
    for a in axes:
        a = np.asarray(a, dtype=np.float64)
        v = a - a.mean()
        variance += float(np.sum(v * v) / n)
        f = np.fft.fft(v * hann)
        power += (f.real[: n // 2] ** 2 + f.imag[: n // 2] ** 2) / (n * n)
    hz_per_bin = rate / n
    freqs = np.arange(n // 2) * hz_per_bin
    ok = np.where(freqs >= 3.0)[0]
    peak = int(ok[np.argmax(power[ok])]) if len(ok) else 0
    rms = math.sqrt(variance)
    feats = []
    for b in range(len(BAND_EDGES_HZ)):
        if b == len(BAND_EDGES_HZ) - 1:
            feats.append(math.log10(rms + 1e-4) * 2)
        else:
            m = (freqs >= BAND_EDGES_HZ[b]) & (freqs < BAND_EDGES_HZ[b + 1])
            feats.append(math.log10(float(power[m].sum()) + 1e-5))
    return {"rms": rms, "peakHz": peak * hz_per_bin, "spectrum": power, "hzPerBin": hz_per_bin, "features": np.array(feats)}


def windows(signal, rate):
    """signal: (samples, axes). Yields analyze() of each 50%-overlap window."""
    for start in range(0, signal.shape[0] - WINDOW + 1, WINDOW // 2):
        chunk = signal[start : start + WINDOW]
        yield analyze([chunk[:, k] for k in range(chunk.shape[1])], rate)


def resample(signal, rate, target):
    if abs(rate - target) < 1e-6:
        return signal
    frac = np.round(target / rate, 6)
    from fractions import Fraction
    f = Fraction(frac).limit_denominator(1000)
    return resample_poly(signal, f.numerator, f.denominator, axis=0)


def load_signal(path):
    ext = os.path.splitext(path)[1].lower()
    if ext == ".npy":
        a = np.load(path)
    elif ext == ".mat":
        from scipy.io import loadmat
        m = loadmat(path)
        keys = [k for k in m if not k.startswith("__")]
        key = next((k for k in keys if k.endswith("DE_time")), None) or next(k for k in keys if isinstance(m[k], np.ndarray) and m[k].dtype.kind == "f")
        a = m[key]
    else:
        a = np.genfromtxt(path, delimiter="," if ext == ".csv" else None)
        if a.ndim == 2 and np.isnan(a[0]).all():
            a = a[1:]
    a = np.asarray(a, dtype=np.float64)
    if a.ndim == 1:
        a = a[:, None]
    if a.shape[0] < a.shape[1]:
        a = a.T
    return a[:, :3]


def learned_json(analyses):
    """The app's Learned (Machines.kt learnedToJson) from healthy windows."""
    f = np.stack([a["features"] for a in analyses])
    mean = f.mean(axis=0)
    spread = np.maximum(f.std(axis=0), 0.15)
    rms = float(np.mean([a["rms"] for a in analyses]))
    spec = np.mean(np.stack([a["spectrum"] for a in analyses]), axis=0)
    return {
        "mean": mean.tolist(), "spread": spread.tolist(), "rms": rms,
        "baseline": {
            "rms": rms, "peakHz": float(np.mean([a["peakHz"] for a in analyses])), "hzPerBin": analyses[0]["hzPerBin"],
            "spectrum": spec.tolist(), "features": mean.tolist(), "gravity": [0.0, 0.0, 0.0],
        },
    }


def synthetic_manifest(rate=2000, seconds=20, per_class=12, seed=0):
    """Generated recordings: a machine at a random running speed, with each defect's textbook signature."""
    rng = np.random.default_rng(seed)
    rows = []
    t = np.arange(int(rate * seconds)) / rate
    for label in ["normal", "imbalance", "misalignment", "looseness"]:
        for k in range(per_class):
            group = f"rig{k % 4}"
            f0 = 14 + (k % 4) * 3 + rng.uniform(-0.5, 0.5)
            axes = []
            for ax in range(3):
                s = 0.3 * np.sin(2 * np.pi * f0 * t + rng.uniform(0, 6)) + 0.05 * np.sin(2 * np.pi * 2 * f0 * t)
                if label == "imbalance":
                    s += rng.uniform(0.5, 1.0) * np.sin(2 * np.pi * f0 * t + rng.uniform(0, 6))
                elif label == "misalignment":
                    s += rng.uniform(0.3, 0.6) * np.sin(2 * np.pi * 2 * f0 * t + rng.uniform(0, 6))
                elif label == "looseness":
                    for h in (3, 4, 5):
                        s += rng.uniform(0.1, 0.25) * np.sin(2 * np.pi * h * f0 * t + rng.uniform(0, 6))
                    s += rng.normal(0, 0.15, t.size)
                s += rng.normal(0, 0.03, t.size)
                axes.append(s)
            rows.append({"signal": np.stack(axes, axis=1), "label": label, "machine_type": "FAN", "sample_rate": rate, "group": group, "units": "ms2", "path": f"synthetic/{label}_{k}"})
    return rows


def read_manifest(path, default_rate, default_units):
    rows = []
    base = os.path.dirname(os.path.abspath(path))
    with open(path, newline="") as fh:
        for r in csv.DictReader(fh):
            rate = float(r.get("sample_rate") or default_rate or 0)
            if rate <= 0:
                sys.exit(f"No sample rate for {r['path']}: add a sample_rate column or pass --sample-rate")
            mt = r["machine_type"].strip().upper()
            if mt not in MACHINE_TYPES:
                sys.exit(f"Unknown machine_type {mt!r} in {r['path']}; use one of {MACHINE_TYPES}")
            p = r["path"] if os.path.isabs(r["path"]) else os.path.join(base, r["path"])
            rows.append({"path": p, "label": r["label"].strip().lower(), "machine_type": mt, "sample_rate": rate,
                         "group": (r.get("group") or mt).strip(), "units": (r.get("units") or default_units).strip().lower()})
    return rows


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--manifest")
    ap.add_argument("--synthetic", action="store_true")
    ap.add_argument("--dataset-name", default="")
    ap.add_argument("--rate", type=float, default=200.0, help="phone sampling rate to simulate (Hz)")
    ap.add_argument("--sample-rate", type=float, default=0.0)
    ap.add_argument("--units", default="g", choices=["g", "ms2"])
    ap.add_argument("--test-size", type=float, default=0.25)
    ap.add_argument("--seed", type=int, default=42)
    ap.add_argument("--out", default=os.path.join(os.path.dirname(__file__), "..", "app", "src", "main", "assets", "ml"))
    args = ap.parse_args()
    if args.synthetic == bool(args.manifest):
        sys.exit("Give either --manifest or --synthetic")
    out = os.path.abspath(args.out)
    if args.synthetic and os.path.join("src", "main", "assets") in out:
        sys.exit("Refusing to write a synthetic model into the app's assets. Pass --out to a scratch folder.")

    rows = synthetic_manifest() if args.synthetic else read_manifest(args.manifest, args.sample_rate, args.units)
    name = "synthetic signals (pipeline self-test only)" if args.synthetic else (args.dataset_name or os.path.basename(args.manifest))

    recs = []
    for r in rows:
        sig = r["signal"] if "signal" in r else load_signal(r["path"])
        if r["units"] == "g":
            sig = sig * G
        sig = resample(sig, r["sample_rate"], args.rate)
        an = list(windows(sig, args.rate))
        if not an:
            print(f"skip (shorter than one window after resampling): {r['path']}", file=sys.stderr)
            continue
        recs.append({**r, "analyses": an})
    if len(recs) < 4:
        sys.exit("Too few usable recordings.")

    labels = np.array([str(r["label"]) for r in recs])
    counts = Counter(labels)
    if min(counts.values()) < 2:
        sys.exit(f"Every label needs at least 2 recordings for a held-out test: {dict(counts)}")
    split = StratifiedShuffleSplit(n_splits=1, test_size=args.test_size, random_state=args.seed)
    train_idx, test_idx = next(split.split(np.zeros(len(recs)), labels))

    # Healthy reference per group and per type, from training recordings only.
    normal_by_group, normal_by_type = defaultdict(list), defaultdict(list)
    for i in train_idx:
        if recs[i]["label"] == "normal":
            normal_by_group[recs[i]["group"]] += recs[i]["analyses"]
            normal_by_type[recs[i]["machine_type"]] += recs[i]["analyses"]
    if not normal_by_type:
        sys.exit("No normal recordings in the training split.")

    def ref(r):
        pool = normal_by_group.get(r["group"]) or normal_by_type.get(r["machine_type"]) or next(iter(normal_by_type.values()))
        return np.mean(np.stack([a["features"] for a in pool]), axis=0)

    def xy(idx):
        X, y, owner = [], [], []
        for i in idx:
            nref = ref(recs[i])
            for a in recs[i]["analyses"]:
                X.append(np.concatenate([a["features"], a["features"] - nref]))
                y.append(recs[i]["label"])
                owner.append(i)
        return np.array(X), np.array(y), np.array(owner)

    Xtr, ytr, _ = xy(train_idx)
    Xte, yte, own = xy(test_idx)
    mean = Xtr.mean(axis=0)
    scale = np.where(Xtr.std(axis=0) < 1e-6, 1.0, Xtr.std(axis=0))
    clf = LogisticRegression(max_iter=5000)
    clf.fit((Xtr - mean) / scale, ytr)
    pred = clf.predict((Xte - mean) / scale)
    win_acc = accuracy_score(yte, pred)
    rec_true, rec_pred = [], []
    for i in test_idx:
        m = own == i
        rec_true.append(recs[i]["label"])
        rec_pred.append(Counter(pred[m]).most_common(1)[0][0])
    rec_acc = accuracy_score(rec_true, rec_pred)
    classes = list(clf.classes_)
    cm = confusion_matrix(yte, pred, labels=classes)
    majority = Counter(ytr).most_common(1)[0][1] / len(ytr)

    os.makedirs(out, exist_ok=True)
    model = {
        "format": "mistri-softmax-v1", "dataset": name, "classes": classes,
        "mean": mean.tolist(), "scale": scale.tolist(), "weights": clf.coef_.tolist(), "bias": clf.intercept_.tolist(),
        "sample_rate": args.rate, "window": WINDOW,
        "test_accuracy": round(float(win_acc), 4), "test_accuracy_by_recording": round(float(rec_acc), 4),
        "train_windows": int(len(ytr)), "test_windows": int(len(yte)),
        "train_recordings": int(len(train_idx)), "test_recordings": int(len(test_idx)),
    }
    if len(classes) == 2:
        # sklearn stores one row for two classes; the app wants one row per class.
        w = np.array(clf.coef_[0]); b = float(clf.intercept_[0])
        model["weights"] = [(-w / 2).tolist(), (w / 2).tolist()]
        model["bias"] = [-b / 2, b / 2]
    with open(os.path.join(out, "defect_model.json"), "w") as fh:
        json.dump(model, fh)
    baselines = {t: learned_json(a) for t, a in normal_by_type.items()}
    with open(os.path.join(out, "baselines.json"), "w") as fh:
        json.dump(baselines, fh)

    lines = [
        f"# Defect classifier training report", "",
        f"- Dataset: {name}",
        f"- Recordings: {len(recs)} ({ {str(k): int(v) for k, v in counts.items()} }); train {len(train_idx)}, test {len(test_idx)} (split by recording, stratified, seed {args.seed})",
        f"- Resampled to {args.rate:g} Hz (simulated phone), windows of {WINDOW} samples with 50% overlap: train {len(ytr)}, test {len(yte)}",
        f"- **Test accuracy per window: {win_acc:.1%}**; per recording (majority vote): {rec_acc:.1%}",
        f"- Baseline (always guessing the most common training label): {majority:.1%}",
        f"- Healthy baselines written for: {', '.join(sorted(baselines))}", "",
        "Confusion matrix (rows = true, columns = predicted), test windows:", "",
        "| | " + " | ".join(classes) + " |", "|" + "---|" * (len(classes) + 1),
    ]
    for c, row in zip(classes, cm):
        lines.append(f"| {c} | " + " | ".join(str(int(v)) for v in row) + " |")
    lines += ["", "Limits: features stop at 100 Hz (a phone at 200 Hz sees up to 100 Hz). Lab sensors bolted to a rig "
              "differ from a phone resting on a machine, so accuracy on phones will be lower than this test number."]
    if args.synthetic:
        lines.insert(1, "\n**SYNTHETIC SELF-TEST: these numbers only show the code runs. They say nothing about real machines.**\n")
    with open(os.path.join(out, "training_report.md"), "w") as fh:
        fh.write("\n".join(lines) + "\n")
    print("\n".join(lines))


if __name__ == "__main__":
    main()
