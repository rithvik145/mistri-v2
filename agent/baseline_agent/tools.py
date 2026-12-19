"""Tool definitions for the agent, and their implementations with the gate applied."""
from __future__ import annotations

import json
from dataclasses import dataclass
from typing import Protocol

from . import imagecheck, llm, signals
from .state import (MAX_PHOTO_TRIES, GateError, Session, SpecResult, Verdict,
                    check_can_compare, check_can_identify, recording_block_reason, store_block_reason)
from .store import BaselineStore


class UserIO(Protocol):
    """How tools reach the person. The phone app implements this with its camera,
    microphone, accelerometer and dialogs; cli.py implements it in a terminal."""
    def ask_photo(self, role: str, guidance: str) -> str | None: ...
    def confirm(self, question: str) -> bool: ...
    def record(self, mode: str, seconds: float) -> dict: ...  # {"audio": wav path|None, "vibration": csv path|None}


@dataclass
class Config:
    default_minutes: float = 2.0
    min_minutes: float = 0.5
    mic_offset_db: float | None = None   # set only after calibrating this phone's microphone


def _tool(name, description, props, required=None):
    return {"name": name, "description": description, "strict": True,
            "input_schema": {"type": "object", "properties": props,
                             "required": list(props) if required is None else required,
                             "additionalProperties": False}}


TOOL_DEFS = [
    _tool("image_upload",
          "Ask the user for one photo and check it is usable (sharp, bright enough, large enough). "
          "Returns accepted, problems, and tries_left. Call once per photo.",
          {"role": {"type": "string", "enum": ["full", "label", "closeup"],
                    "description": "full = whole machine; label = model plate; closeup = wear or damage"},
           "guidance": {"type": "string", "description": "One or two plain sentences shown with the camera."}}),
    _tool("vision_analyze",
          "Identify the machine (brand, model, type) from the accepted photos, reading the label. "
          "Returns confidence 0-100 and whether the whole machine and label are visible.",
          {"user_model_hint": {"type": "string", "description": "Model the user typed or confirmed; empty if none."}}),
    _tool("web_search",
          "Search the web (text only, never the user's photo) for healthy reference photos, the maker's "
          "operating specs, and common failure signs. Returns reliable=false when nothing trustworthy is found.",
          {"brand": {"type": "string"}, "model": {"type": "string"}, "device_type": {"type": "string"}}),
    _tool("reference_compare",
          "Compare the user's photos with the healthy reference. Returns verdict (Healthy/Suspect/Unhealthy), "
          "confidence, findings with photo regions, and source links.", {}),
    _tool("audio_record",
          "Record the machine running (sound, vibration or both). Refused if the photo verdict is Unhealthy. "
          "For Suspect, or when no web reference exists, it asks the user to confirm first.",
          {"minutes": {"type": "number", "description": "Recording length, 0.5-10."},
           "mode": {"type": "string", "enum": ["audio", "vibration", "both"]}}),
    _tool("spec_compare",
          "Check the recording against the web specs (speed, loudness, vibration). Returns pass/warn/fail per check.",
          {"distance_m": {"type": "number", "description": "How far the phone was from the machine, in metres."}}),
    _tool("baseline_store",
          "Save the verified baseline with its metadata. Refused unless the photo and recording checks allow it.",
          {}),
]


class Tools:
    def __init__(self, client, io: UserIO, store: BaselineStore, config: Config | None = None,
                 backend=llm, session: Session | None = None):
        self.client, self.io, self.store = client, io, store
        self.config = config or Config()
        self.backend = backend
        self.s = session or Session()

    def run(self, name: str, args: dict) -> tuple[str, bool]:
        """Returns (json text, is_error)."""
        try:
            fn = getattr(self, "t_" + name)
        except AttributeError:
            return json.dumps({"error": f"Unknown tool {name}"}), True
        try:
            return json.dumps(fn(**args)), False
        except GateError as e:
            return json.dumps({"refused": str(e)}), True
        except (llm.ModelError, ValueError, OSError) as e:
            return json.dumps({"error": str(e)}), True

    # ---- 1. photo ----
    def t_image_upload(self, role: str, guidance: str) -> dict:
        path = self.io.ask_photo(role, guidance)
        if not path:
            return {"accepted": False, "problems": ["The user did not provide a photo."]}
        q = imagecheck.quality(path)
        tries = self.s.photo_tries.get(role, 0)
        if not q["ok"] and tries + 1 < MAX_PHOTO_TRIES:
            self.s.photo_tries[role] = tries + 1
            return {"accepted": False, "problems": q["notes"], "tries_left": MAX_PHOTO_TRIES - tries - 1}
        low = not q["ok"]
        if role == "full":
            self.s.photos = [p for p in self.s.photos if p["role"] != "full"]
        self.s.photos.append({"path": path, "role": role, "low_quality": low})
        return {"accepted": True, "low_quality": low, "problems": q["notes"],
                "note": "Accepted after several tries; results will be less certain." if low else ""}

    # ---- 2. identify ----
    def t_vision_analyze(self, user_model_hint: str) -> dict:
        check_can_identify(self.s)
        d = self.backend.vision_analyze(self.client, self.s.photos, user_model_hint)
        self.s.device = d
        self.s.references = None       # identity changed: search again
        self.s.verdict = None
        d["needs_user_confirmation"] = d["confidence"] < 60 or not d["model"]
        return d

    # ---- 3. search ----
    def t_web_search(self, brand: str, model: str, device_type: str) -> dict:
        if not self.s.device:
            raise GateError("Identify the device with vision_analyze first.")
        r = self.backend.web_search(self.client, brand, model, device_type)
        self.s.references = r
        return {"reliable": r["reliable"], "matched_model": r.get("matched_model", ""),
                "specs": r["specs"], "failure_signs": r["failure_signs"], "sources": r["sources"],
                "reference_photos_found": len(r["reference_image_urls"]), "notes": r.get("notes", "")}

    # ---- 4. compare ----
    def t_reference_compare(self) -> dict:
        check_can_compare(self.s)
        refs = self.s.references
        images = self.backend.fetch_reference_images(refs.get("reference_image_urls", []))
        out = self.backend.reference_compare(self.client, self.s.photos, refs, images)
        verdict, conf, why = combine(out, self.s)
        self.s.verdict, self.s.confidence, self.s.findings = verdict, conf, out["findings"]
        self.s.user_override = False
        return {"verdict": verdict.value, "confidence": conf, "findings": out["findings"],
                "summary": out["summary"], "confidence_limited_because": why,
                "reference_photos_used": out.get("matched_reference_photos", 0),
                "has_reliable_reference": self.s.has_reference(),
                "sources": refs.get("sources", [])}

    # ---- 5. record ----
    def t_audio_record(self, minutes: float, mode: str) -> dict:
        s = self.s
        if s.verdict is None:
            raise GateError("The photo check has not run yet. Call reference_compare first.")
        if s.verdict == Verdict.UNHEALTHY:
            raise GateError(recording_block_reason(s))
        if s.verdict == Verdict.SUSPECT and not s.user_override:
            issues = "; ".join(f["finding"] for f in s.findings if f["severity"] != "info") or "possible problems"
            if not self.io.confirm(f"The photo check found: {issues}. We suggest checking or fixing this first. "
                                   "Have you checked it, and do you want to record anyway?"):
                return {"recorded": False, "reason": "The user chose to check the machine first."}
            s.user_override = True
        if not s.has_reference() and not s.user_vouched_no_reference:
            if not self.io.confirm("We could not find reliable information online for this model. "
                                   "Is the machine working normally right now (no odd noise, smell, heat or shaking)?"):
                return {"recorded": False, "reason": "The user is not sure the machine is working well."}
            s.user_vouched_no_reference = True
        assert recording_block_reason(s) is None
        minutes = min(max(minutes or self.config.default_minutes, self.config.min_minutes), 10)
        files = self.io.record(mode, minutes * 60)
        rec = {}
        if files.get("audio"):
            rec["audio"] = signals.audio_features(*signals.load_wav(files["audio"])).to_dict()
        if files.get("vibration"):
            rec["vibration"] = signals.vibration_features(*signals.load_vibration_csv(files["vibration"])).to_dict()
        if not rec:
            return {"recorded": False, "reason": "No recording was made."}
        s.recording, s.spec, s.user_accepted_spec_warning = rec, None, False
        summary = {k: {"seconds": round(v["duration_s"]), "sampling_rate_hz": round(v["rate"]),
                       "can_see_up_to_hz": v["nyquist_hz"], "top_peaks": v["peaks"]} for k, v in rec.items()}
        return {"recorded": True, "summary": summary,
                "note": "Phone sensors see vibration only up to half their sampling rate; faster faults are invisible."}

    # ---- 6. spec check ----
    def t_spec_compare(self, distance_m: float) -> dict:
        s = self.s
        if not s.recording:
            raise GateError("Nothing recorded yet. Call audio_record.")
        specs = (s.references or {}).get("specs", {})
        out = signals.spec_compare(s.recording.get("audio"), s.recording.get("vibration"), specs,
                                   min_seconds=self.config.min_minutes * 60,
                                   mic_offset_db=self.config.mic_offset_db, distance_m=max(distance_m, 0.1))
        s.spec = out
        out["can_save"] = out["overall"] != "fail"
        return out

    # ---- 7. store ----
    def t_baseline_store(self) -> dict:
        s = self.s
        if (s.spec and s.spec["overall"] == SpecResult.WARN.value and not s.user_accepted_spec_warning
                and recording_block_reason(s) is None):
            warns = " ".join(c["note"] for c in s.spec["checks"] if c["status"] in ("warn", "not_checkable"))
            if not self.io.confirm(f"The recording has warnings: {warns} Save it as this machine's normal anyway?"):
                return {"saved": False, "reason": "The user chose not to save it."}
            s.user_accepted_spec_warning = True
        reason = store_block_reason(s)
        if reason:
            raise GateError(reason)
        verified = (s.verdict == Verdict.HEALTHY and s.has_reference() and s.spec["overall"] == "pass")
        refs = s.references or {}
        record = {
            "device": {k: s.device.get(k) for k in ("brand", "model", "device_type", "confidence", "source")},
            "verdict": s.verdict.value, "confidence": s.confidence, "findings": s.findings,
            "trust": "verified" if verified else "user_confirmed",
            "consent": {"accepted_suspect": s.user_override, "vouched_without_reference": s.user_vouched_no_reference,
                        "accepted_spec_warnings": s.user_accepted_spec_warning},
            "sources": refs.get("sources", []) + [{"title": x["field"], "url": x["url"]} for x in refs.get("spec_sources", [])],
            "specs": refs.get("specs", {}), "spec_check": s.spec, "recording": s.recording,
            "photos": [{"role": p["role"], "low_quality": p["low_quality"]} for p in s.photos],
        }
        saved = self.store.save(record, s.photo_path)
        return {"saved": True, **saved, "trust": record["trust"]}


def combine(out: dict, s: Session) -> tuple[Verdict, int, list[str]]:
    """Code-side rules on top of the model's verdict. Confidence caps are heuristics, not calibrated."""
    verdict = Verdict(out["verdict"])
    if verdict == Verdict.HEALTHY and any(f["severity"] == "major" for f in out["findings"]):
        verdict = Verdict.SUSPECT
    conf, why = max(0, min(100, int(out["confidence"]))), []

    def cap(limit, reason):
        nonlocal conf
        if conf > limit:
            conf = limit
            why.append(reason)
    if verdict == Verdict.HEALTHY:
        cap(90, "a photo cannot show internal faults")
    if not s.has_reference():
        cap(50, "no reliable reference for this model was found online")
    elif out.get("matched_reference_photos", 0) == 0:
        cap(70, "no matching reference photo to compare with")
    if any(p["low_quality"] for p in s.photos):
        cap(60, "photo quality was poor")
    if s.device and (s.device.get("confidence", 0) < 60 or not s.device.get("full_device_visible", True)):
        cap(60, "the machine was not fully identified or not fully visible")
    return verdict, conf, why
