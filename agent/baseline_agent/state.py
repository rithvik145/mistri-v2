"""Session state and the baseline gate.

The gate lives here, in code, not in the prompt. The model can ask for any
tool, but these rules decide whether the tool runs. Consent for a Suspect
device or a device with no web reference is recorded only from the user's
own answer (UserIO.confirm), never from tool input the model writes.
"""
from __future__ import annotations

from dataclasses import dataclass, field
from enum import Enum


class Verdict(str, Enum):
    HEALTHY = "Healthy"
    SUSPECT = "Suspect"
    UNHEALTHY = "Unhealthy"


class SpecResult(str, Enum):
    PASS = "pass"
    WARN = "warn"
    FAIL = "fail"


MAX_PHOTO_TRIES = 3


@dataclass
class Session:
    photos: list[dict] = field(default_factory=list)   # {"path", "role", "low_quality"}
    photo_tries: dict = field(default_factory=dict)    # role -> failed tries

    @property
    def photo_path(self) -> str | None:
        return next((p["path"] for p in self.photos if p["role"] == "full"), None)

    device: dict | None = None            # brand, model, type, confidence, source
    references: dict | None = None        # web_search output
    verdict: Verdict | None = None
    confidence: int | None = None
    findings: list[dict] = field(default_factory=list)

    user_override: bool = False           # user accepted a Suspect verdict
    user_vouched_no_reference: bool = False  # no web reference; user says it works well

    recording: dict | None = None         # features from audio_record
    spec: dict | None = None              # spec_compare output
    user_accepted_spec_warning: bool = False

    def has_reference(self) -> bool:
        return bool(self.references and self.references.get("reliable"))


class GateError(Exception):
    """Raised when a tool is asked for before its gate is open. Message is shown to the model."""


def check_can_identify(s: Session) -> None:
    if not s.photo_path:
        raise GateError("No photo yet. Call image_upload first.")


def check_can_compare(s: Session) -> None:
    check_can_identify(s)
    if not s.device:
        raise GateError("Device not identified yet. Call vision_analyze first.")
    if s.references is None:
        raise GateError("No web search yet. Call web_search first (it may find nothing; that is fine).")


def recording_block_reason(s: Session) -> str | None:
    """None if recording is allowed; otherwise a plain reason."""
    if s.verdict is None:
        return "The photo check has not run yet. Call reference_compare first."
    if s.verdict == Verdict.UNHEALTHY:
        return "Photo check says Unhealthy. Baseline learning is blocked until it is repaired and re-checked."
    if s.verdict == Verdict.SUSPECT and not s.user_override:
        return "Photo check says Suspect. The user must confirm before recording (audio_record asks them)."
    if not s.has_reference() and not s.user_vouched_no_reference:
        return "No reliable web reference. The user must confirm the device works well (audio_record asks them)."
    return None


def store_block_reason(s: Session) -> str | None:
    r = recording_block_reason(s)
    if r:
        return r
    if not s.recording:
        return "Nothing recorded yet. Call audio_record."
    if not s.spec:
        return "Recording not checked against specs yet. Call spec_compare."
    result = SpecResult(s.spec["overall"])
    if result == SpecResult.FAIL:
        return "Recording deviates sharply from the normal specs. It cannot be saved as the baseline."
    if result == SpecResult.WARN and not s.user_accepted_spec_warning:
        return "Recording has warnings. The user must accept them (baseline_store asks them)."
    return None
