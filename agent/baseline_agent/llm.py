"""The three model-backed tools: vision_analyze, web_search, reference_compare.

Privacy: the user's photo goes only to the Claude API (vision). Web search gets
text only (brand, model, type). Reference photos are downloaded here and sent
to the model; the user's photo is never uploaded to a search engine.
"""
from __future__ import annotations

import base64
import json
import os
import urllib.parse
import urllib.request

from . import imagecheck

MODEL = "claude-opus-5-5"
# Server-side fallback: if the model declines a request, the API retries it on
# a fallback model chosen by refusal category. Remove these two lines to opt out.
FALLBACK = {"betas": ["server-side-fallback-2026-07-01"], "fallbacks": "default"}


class ModelError(Exception):
    pass


def _json_call(client, content, schema: dict, *, effort: str, system: str) -> dict:
    resp = client.beta.messages.create(
        model=MODEL, max_tokens=16000, system=system,
        output_config={"effort": effort, "format": {"type": "json_schema", "schema": schema}},
        messages=[{"role": "user", "content": content}], **FALLBACK)
    if resp.stop_reason == "refusal":
        raise ModelError("The model declined this request.")
    if resp.stop_reason == "max_tokens":
        raise ModelError("The model's answer was cut off.")
    text = next(b.text for b in resp.content if b.type == "text")
    return json.loads(text)


def _image_block(data: bytes) -> dict:
    return {"type": "image", "source": {"type": "base64", "media_type": "image/jpeg",
                                        "data": base64.standard_b64encode(data).decode()}}


def _obj(props: dict, required=None) -> dict:
    return {"type": "object", "properties": props, "required": required or list(props),
            "additionalProperties": False}


S, N, B = {"type": "string"}, {"type": "number"}, {"type": "boolean"}
BOX = _obj({"x0": N, "y0": N, "x1": N, "y1": N})


# ---------- vision_analyze ----------

IDENTIFY_SCHEMA = _obj({
    "brand": S, "model": S, "device_type": S, "label_text": S,
    "confidence": {"type": "integer"},
    "full_device_visible": B, "label_readable": B,
    "photo_problems": {"type": "array", "items": S},
})


def vision_analyze(client, photos: list[dict], user_hint: str = "") -> dict:
    """photos: [{"path", "role"}]. Returns identity + photo completeness."""
    content = []
    for i, p in enumerate(photos):
        data, w, h = imagecheck.for_model(p["path"])
        content += [{"type": "text", "text": f"Photo {i} ({p['role']}, {w}x{h} px):"}, _image_block(data)]
    hint = f'The user says the model is: "{user_hint}". Check it against the label.' if user_hint else ""
    content.append({"type": "text", "text": (
        "Identify this machine. Read every character on the nameplate/label exactly (OCR). "
        "Give brand, model number, and device type (e.g. ceiling fan, water pump, induction motor). "
        "Use an empty string for anything you cannot read; never guess a model number. "
        "confidence is 0-100 for the brand+model being right. "
        "full_device_visible: is the whole machine in at least one photo? "
        "label_readable: can the label be read? photo_problems: short plain notes "
        f"(blur, glare, cut off, too dark). {hint}")})
    out = _json_call(client, content, IDENTIFY_SCHEMA, effort="medium",
                     system="You identify machines from photos. Be literal and never invent text that is not visible.")
    out["confidence"] = max(0, min(100, int(out["confidence"])))
    if user_hint and not out["model"]:
        out.update(model=user_hint, source="user")
    else:
        out["source"] = "photo"
    return out


# ---------- web_search ----------

REFERENCE_SCHEMA = _obj({
    "reliable": B,
    "matched_model": S,
    "healthy_appearance": S,
    "specs": _obj({
        "rpm_min": N, "rpm_max": N, "noise_db": N, "noise_distance_m": N,
        "vibration_mm_s": N, "power_w": N, "current_a": N, "max_temp_c": N,
    }),
    "spec_sources": {"type": "array", "items": _obj({"field": S, "url": S})},
    "failure_signs": {"type": "array", "items": S},
    "reference_image_urls": {"type": "array", "items": S},
    "sources": {"type": "array", "items": _obj({"title": S, "url": S})},
    "notes": S,
})


def web_search(client, brand: str, model: str, device_type: str) -> dict:
    """Two steps: search (with real result URLs), then extract to JSON.

    Any URL the extraction step returns that did not come from a search result
    or a fetched page is dropped, so the user only sees links that exist.
    """
    query = " ".join(x for x in (brand, model, device_type) if x)
    messages = [{"role": "user", "content": (
        f"Research this machine: {query}.\n"
        "Find, preferring the manufacturer's own pages and manuals:\n"
        "1. What a new, healthy unit looks like (colour, parts, guards, label position).\n"
        "2. Rated operating figures: speed (RPM), noise (dB and at what distance), vibration limit, "
        "power/current, temperature.\n"
        "3. Common failure signs for this model or type.\n"
        "4. Direct links to product photos (image files) of this exact model, if a page lists them.\n"
        "Say clearly if you only found information for a similar model or the general device type. "
        "Write every figure with the URL it came from.")}]
    tools = [{"type": "web_search_20260318", "name": "web_search", "max_uses": 6},
             {"type": "web_fetch_20260318", "name": "web_fetch", "max_uses": 4}]
    seen: set[str] = set()
    notes: list[str] = []
    for _ in range(4):  # resume pause_turn a few times at most
        resp = client.beta.messages.create(model=MODEL, max_tokens=16000, tools=tools,
                                           output_config={"effort": "medium"}, messages=messages, **FALLBACK)
        for b in resp.content:
            if b.type == "web_search_tool_result" and isinstance(b.content, list):
                seen.update(r.url for r in b.content if getattr(r, "url", None))
            elif b.type == "web_fetch_tool_result" and getattr(b.content, "url", None):
                seen.add(b.content.url)
            elif b.type == "text":
                notes.append(b.text)
        if resp.stop_reason == "refusal":
            raise ModelError("The model declined the search.")
        messages.append({"role": "assistant", "content": resp.content})
        if resp.stop_reason != "pause_turn":
            break
    research = "\n".join(notes)
    if not research.strip():
        return {"reliable": False, "notes": "Web search returned nothing.", "sources": [], "specs": {},
                "failure_signs": [], "reference_image_urls": [], "spec_sources": [], "healthy_appearance": ""}
    out = _json_call(client, [{"type": "text", "text": (
        f"Machine searched: {query}\n\nResearch notes:\n{research}\n\nURLs actually visited:\n"
        + "\n".join(sorted(seen)) + "\n\nExtract the findings. Use 0 for any figure not found. "
        "reliable = true only if the notes contain manufacturer or retailer information for this exact "
        "model (not just the device type). Only use URLs that appear in the notes or the visited list.")}],
        REFERENCE_SCHEMA, effort="low", system="You extract facts into JSON. Never invent figures or links.")
    norm = lambda u: u.split("#")[0].rstrip("/")
    seen_n = {norm(u) for u in seen}
    ok = lambda u: norm(u) in seen_n
    out["sources"] = [s for s in out["sources"] if ok(s["url"])]
    out["spec_sources"] = [s for s in out["spec_sources"] if ok(s["url"])]
    # Image links may live on a page's own CDN, so they are checked by download later instead.
    specs = {k: v for k, v in out["specs"].items() if v and v > 0}
    for s in out["spec_sources"]:
        specs.setdefault(f"{s['field']}_source", s["url"])
    out["specs"] = specs
    if not out["sources"]:
        out["reliable"] = False
    out["reference_image_urls"] += google_image_search(query)
    return out


def google_image_search(query: str, n: int = 4) -> list[str]:
    """Optional: Google Programmable Search image results for the model name (text query only).

    Enabled when GOOGLE_CSE_KEY and GOOGLE_CSE_ID are set. Untested here: no key.
    """
    key, cx = os.environ.get("GOOGLE_CSE_KEY"), os.environ.get("GOOGLE_CSE_ID")
    if not (key and cx and query):
        return []
    url = "https://www.googleapis.com/customsearch/v1?" + urllib.parse.urlencode(
        {"key": key, "cx": cx, "q": query, "searchType": "image", "num": n})
    try:
        with urllib.request.urlopen(url, timeout=15) as r:
            return [it["link"] for it in json.load(r).get("items", [])]
    except Exception:
        return []


def fetch_reference_images(urls: list[str], limit: int = 3, max_bytes: int = 5_000_000) -> list[bytes]:
    """Download candidate reference photos; keep only real images. Nothing of the user's is sent."""
    out = []
    for u in urls:
        if len(out) >= limit or not u.startswith("https://"):
            continue
        try:
            req = urllib.request.Request(u, headers={"User-Agent": "baseline-agent/0.1"})
            with urllib.request.urlopen(req, timeout=15) as r:
                if not r.headers.get("Content-Type", "").startswith("image/"):
                    continue
                data = r.read(max_bytes + 1)
            if len(data) > max_bytes:
                continue
            import io
            from PIL import Image
            img = Image.open(io.BytesIO(data)).convert("RGB")
            w, h = imagecheck.resized_size(img.width, img.height)
            buf = io.BytesIO()
            img.resize((w, h)).save(buf, "JPEG", quality=85)
            out.append(buf.getvalue())
        except Exception:
            continue
    return out


# ---------- reference_compare ----------

COMPARE_SCHEMA = _obj({
    "reference_matches": {"type": "array", "items": B},
    "verdict": {"type": "string", "enum": ["Healthy", "Suspect", "Unhealthy"]},
    "confidence": {"type": "integer"},
    "findings": {"type": "array", "items": _obj({
        "finding": S, "severity": {"type": "string", "enum": ["info", "minor", "major"]},
        "photo_index": {"type": "integer"}, "region": S, "box_px": BOX})},
    "summary": S,
})


def reference_compare(client, photos: list[dict], refs: dict, ref_images: list[bytes]) -> dict:
    content, sizes = [], []
    for i, p in enumerate(photos):
        data, w, h = imagecheck.for_model(p["path"])
        sizes.append((w, h))
        content += [{"type": "text", "text": f"USER photo {i} ({p['role']}, {w}x{h} px):"}, _image_block(data)]
    for j, data in enumerate(ref_images):
        content += [{"type": "text", "text": f"REFERENCE photo {j} (from the web, supposedly a new unit):"},
                    _image_block(data)]
    content.append({"type": "text", "text": (
        f"Device: {refs.get('matched_model') or 'unknown'}\n"
        f"What a healthy unit looks like (from the web): {refs.get('healthy_appearance') or 'not found'}\n"
        f"Known failure signs: {'; '.join(refs.get('failure_signs', [])) or 'not found'}\n\n"
        "1. reference_matches: for each REFERENCE photo, true only if it clearly shows the same model.\n"
        "2. Inspect the USER photos for damage, wear, corrosion/rust, leaks or stains, burn marks, "
        "missing or loose parts (screws, guards, covers), bent blades, cracked housing, frayed cables, "
        "dust build-up blocking vents, and anything that differs from a healthy unit.\n"
        "3. For each finding give photo_index, a plain region name (e.g. 'lower left of motor housing') "
        "and box_px in that photo's pixel coordinates.\n"
        "4. verdict: Healthy (nothing of concern), Suspect (something worth checking first), "
        "Unhealthy (clear damage that should be repaired before use). A photo cannot show internal "
        "faults, so never be more than 90 confident in Healthy.\n"
        "5. confidence 0-100 in the verdict. summary: one or two plain sentences.")})
    out = _json_call(client, content, COMPARE_SCHEMA, effort="high",
                     system="You inspect machines for visible faults. Be specific, and say when you cannot tell.")
    for f in out["findings"]:
        i = min(max(f["photo_index"], 0), len(sizes) - 1)
        w, h = sizes[i]
        b = f.pop("box_px")
        f["box"] = {"x0": round(min(max(b["x0"] / w, 0), 1), 3), "y0": round(min(max(b["y0"] / h, 0), 1), 3),
                    "x1": round(min(max(b["x1"] / w, 0), 1), 3), "y1": round(min(max(b["y1"] / h, 0), 1), 3)}
    out["matched_reference_photos"] = sum(1 for m in out["reference_matches"] if m)
    return out
