"""Local photo checks (no network): sharpness, size, exposure; resize for the vision model."""
from __future__ import annotations

import io
import math

import numpy as np
from PIL import Image, ImageOps

MIN_SHORT_SIDE = 600
MIN_SHARPNESS = 40.0      # Laplacian variance on a 1000 px copy; below this is usually blurry
DARK, BRIGHT = 45, 215    # mean grey level limits

# Claude 4.7 and later (Opus 5.5 included) process images up to 2576 px / 4784 visual tokens.
MAX_EDGE, MAX_TOKENS = 2576, 4784


def load(path: str) -> Image.Image:
    img = Image.open(path)
    return ImageOps.exif_transpose(img).convert("RGB")


def sharpness(img: Image.Image) -> float:
    g = img.convert("L")
    scale = 1000 / max(g.size)
    if scale < 1:
        g = g.resize((round(g.width * scale), round(g.height * scale)))
    a = np.asarray(g, dtype=np.float32)
    lap = (-4 * a[1:-1, 1:-1] + a[:-2, 1:-1] + a[2:, 1:-1] + a[1:-1, :-2] + a[1:-1, 2:])
    return float(lap.var())


def quality(path: str) -> dict:
    """Return {"ok": bool, "notes": [...], "width", "height", "sharpness", "brightness"}."""
    try:
        img = load(path)
    except Exception as e:  # unreadable, not an image
        return {"ok": False, "notes": [f"Could not open the photo ({type(e).__name__})."]}
    notes = []
    if min(img.size) < MIN_SHORT_SIDE:
        notes.append(f"Photo is small ({img.width}x{img.height}). Use the full camera resolution.")
    sharp = sharpness(img)
    if sharp < MIN_SHARPNESS:
        notes.append("Photo looks blurry. Hold the phone still and tap to focus.")
    bright = float(np.asarray(img.convert("L")).mean())
    if bright < DARK:
        notes.append("Photo is too dark. Turn on a light or move closer to a window.")
    elif bright > BRIGHT:
        notes.append("Photo is too bright or washed out. Avoid direct sun or flash glare.")
    return {"ok": not notes, "notes": notes, "width": img.width, "height": img.height,
            "sharpness": round(sharp, 1), "brightness": round(bright, 1)}


def resized_size(width: int, height: int, max_edge: int = MAX_EDGE, max_tokens: int = MAX_TOKENS):
    """The size Claude would resize an image to (from the API's vision-coordinates guide)."""
    def fits(w, h):
        return (math.ceil(w / 28) * 28 <= max_edge and math.ceil(h / 28) * 28 <= max_edge
                and math.ceil(w / 28) * math.ceil(h / 28) <= max_tokens)
    if fits(width, height):
        return width, height
    if height > width:
        h, w = resized_size(height, width, max_edge, max_tokens)
        return w, h
    aspect = width / height
    lo, hi = 1, width
    while lo + 1 < hi:
        mid = (lo + hi) // 2
        if fits(mid, max(round(mid / aspect), 1)):
            lo = mid
        else:
            hi = mid
    return lo, max(round(lo / aspect), 1)


def for_model(path: str) -> tuple[bytes, int, int]:
    """JPEG bytes already at the size the model uses, so returned pixel boxes map 1:1.

    EXIF (GPS, camera serial) is dropped because we re-encode without it.
    """
    img = load(path)
    w, h = resized_size(img.width, img.height)
    if (w, h) != img.size:
        img = img.resize((w, h), Image.LANCZOS)
    buf = io.BytesIO()
    img.save(buf, "JPEG", quality=90)
    return buf.getvalue(), w, h
