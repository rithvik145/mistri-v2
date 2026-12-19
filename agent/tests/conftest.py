import csv
import sys
import wave
from pathlib import Path
from types import SimpleNamespace

import numpy as np
import pytest
from PIL import Image, ImageFilter

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))


def write_vib(path, seconds=40, rate=200, f=24.5, amp=0.2, f2=None, amp2=0.0, seed=0):
    rng = np.random.default_rng(seed)
    t = np.arange(int(seconds * rate)) / rate
    x = amp * np.sin(2 * np.pi * f * t) + rng.normal(0, 0.01, len(t))
    if f2:
        x += amp2 * np.sin(2 * np.pi * f2 * t)
    with open(path, "w", newline="") as fh:
        w = csv.writer(fh)
        w.writerow(["t", "x", "y", "z"])
        for i in range(len(t)):
            w.writerow([f"{t[i]:.5f}", f"{x[i]:.6f}", f"{rng.normal(0, 0.01):.6f}", f"{9.81 + rng.normal(0, 0.01):.6f}"])
    return str(path)


def write_wav(path, seconds=40, rate=16000, f=49.0, amp=0.1, seed=0):
    rng = np.random.default_rng(seed)
    t = np.arange(int(seconds * rate)) / rate
    x = amp * np.sin(2 * np.pi * f * t) + rng.normal(0, amp / 10, len(t))
    with wave.open(str(path), "wb") as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(rate)
        w.writeframes((np.clip(x, -1, 1) * 32767).astype("<i2").tobytes())
    return str(path)


def write_photo(path, size=(1200, 900), blur=0, dark=False):
    yy, xx = np.mgrid[0:size[1], 0:size[0]]
    a = (((xx // 40) + (yy // 40)) % 2 * 160 + 50).astype(np.uint8)
    if dark:
        a = (a / 8).astype(np.uint8)
    img = Image.fromarray(a).convert("RGB")
    if blur:
        img = img.filter(ImageFilter.GaussianBlur(blur))
    img.save(path)
    return str(path)


class FakeIO:
    def __init__(self, photos=None, confirms=None, files=None):
        self.photos = list(photos or [])
        self.confirms = list(confirms or [])
        self.files = files or {}
        self.asked, self.recorded = [], 0

    def ask_photo(self, role, guidance):
        return self.photos.pop(0) if self.photos else None

    def confirm(self, q):
        self.asked.append(q)
        return self.confirms.pop(0) if self.confirms else False

    def record(self, mode, seconds):
        self.recorded += 1
        return self.files


class FakeBackend:
    """Stands in for the model-backed tools."""
    def __init__(self, verdict="Healthy", confidence=85, reliable=True, findings=None, specs=None, matches=1):
        self.verdict, self.confidence, self.reliable = verdict, confidence, reliable
        self.findings = findings or []
        self.specs = specs if specs is not None else {"rpm_min": 1400, "rpm_max": 1500, "rpm_source": "https://maker.example/spec"}
        self.matches = matches

    def vision_analyze(self, client, photos, hint=""):
        return {"brand": "Acme", "model": "FM-200", "device_type": "induction motor", "label_text": "FM-200",
                "confidence": 90, "full_device_visible": True, "label_readable": True, "photo_problems": [],
                "source": "photo"}

    def web_search(self, client, brand, model, dtype):
        return {"reliable": self.reliable, "matched_model": "Acme FM-200", "healthy_appearance": "grey housing",
                "specs": self.specs if self.reliable else {}, "failure_signs": ["oil leak at shaft seal"],
                "reference_image_urls": ["https://maker.example/a.jpg"] if self.reliable else [],
                "sources": [{"title": "Acme FM-200 manual", "url": "https://maker.example/spec"}] if self.reliable else [],
                "spec_sources": [], "notes": ""}

    def fetch_reference_images(self, urls):
        return [b"img"] * len(urls)

    def reference_compare(self, client, photos, refs, images):
        return {"verdict": self.verdict, "confidence": self.confidence, "findings": self.findings,
                "summary": "ok", "reference_matches": [True] * self.matches,
                "matched_reference_photos": self.matches if images else 0}


@pytest.fixture
def media(tmp_path):
    return SimpleNamespace(
        photo=write_photo(tmp_path / "p.jpg"),
        blurry=write_photo(tmp_path / "b.jpg", blur=8),
        vib_ok=write_vib(tmp_path / "ok.csv"),
        vib_bad=write_vib(tmp_path / "bad.csv", amp=1.5),
        wav=write_wav(tmp_path / "a.wav"),
        tmp=tmp_path)
