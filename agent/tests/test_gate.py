import json

from baseline_agent.state import Verdict
from baseline_agent.store import BaselineStore
from baseline_agent.tools import Tools
from conftest import FakeBackend, FakeIO, write_vib


def make(media, backend, io):
    return Tools(client=None, io=io, store=BaselineStore(media.tmp / "store"), backend=backend)


def run(t, name, **args):
    text, err = t.run(name, args)
    return json.loads(text), err


def photo_steps(t):
    assert run(t, "image_upload", role="full", guidance="g")[0]["accepted"]
    run(t, "vision_analyze", user_model_hint="")
    run(t, "web_search", brand="Acme", model="FM-200", device_type="motor")
    return run(t, "reference_compare")[0]


def test_nothing_runs_out_of_order(media):
    t = make(media, FakeBackend(), FakeIO())
    out, err = run(t, "baseline_store")
    assert err and "refused" in out
    out, err = run(t, "audio_record", minutes=1, mode="vibration")
    assert err and "photo check" in out["refused"]
    out, err = run(t, "vision_analyze", user_model_hint="")
    assert err


def test_healthy_path_saves_verified_baseline(media):
    io = FakeIO(photos=[media.photo], files={"vibration": media.vib_ok})
    t = make(media, FakeBackend(), io)
    cmp = photo_steps(t)
    assert cmp["verdict"] == "Healthy" and cmp["confidence"] == 85 and cmp["sources"]
    assert run(t, "audio_record", minutes=1, mode="vibration")[0]["recorded"]
    assert io.asked == []                        # no consent needed
    spec = run(t, "spec_compare", distance_m=0.3)[0]
    assert spec["overall"] == "pass", spec
    out, err = run(t, "baseline_store")
    assert not err and out["trust"] == "verified"
    rec = BaselineStore(media.tmp / "store").load(out["id"])
    for k in ("device", "verdict", "confidence", "sources", "saved_at", "photo", "recording", "spec_check"):
        assert k in rec
    assert rec["device"]["model"] == "FM-200"


def test_unhealthy_blocks_recording(media):
    io = FakeIO(photos=[media.photo], files={"vibration": media.vib_ok})
    t = make(media, FakeBackend(verdict="Unhealthy", findings=[
        {"finding": "oil leak", "severity": "major", "photo_index": 0, "region": "base", "box": {}}]), io)
    photo_steps(t)
    out, err = run(t, "audio_record", minutes=1, mode="vibration")
    assert err and "blocked" in out["refused"] and io.recorded == 0


def test_major_finding_downgrades_healthy_to_suspect(media):
    io = FakeIO(photos=[media.photo], confirms=[False])
    t = make(media, FakeBackend(verdict="Healthy", findings=[
        {"finding": "missing guard screw", "severity": "major", "photo_index": 0, "region": "front", "box": {}}]), io)
    assert photo_steps(t)["verdict"] == "Suspect"


def test_suspect_needs_users_own_yes(media):
    finding = [{"finding": "rust on base", "severity": "minor", "photo_index": 0, "region": "base", "box": {}}]
    io = FakeIO(photos=[media.photo], confirms=[False])
    t = make(media, FakeBackend(verdict="Suspect", findings=finding), io)
    photo_steps(t)
    out, _ = run(t, "audio_record", minutes=1, mode="vibration")
    assert out["recorded"] is False and io.recorded == 0 and "rust on base" in io.asked[0]

    io2 = FakeIO(photos=[media.photo], confirms=[True], files={"vibration": media.vib_ok})
    t2 = make(media, FakeBackend(verdict="Suspect", findings=finding), io2)
    photo_steps(t2)
    assert run(t2, "audio_record", minutes=1, mode="vibration")[0]["recorded"]
    run(t2, "spec_compare", distance_m=0.3)
    out, err = run(t2, "baseline_store")
    assert not err and out["trust"] == "user_confirmed"


def test_no_reference_caps_confidence_and_asks_user(media):
    io = FakeIO(photos=[media.photo], confirms=[True, True], files={"vibration": media.vib_ok})
    t = make(media, FakeBackend(reliable=False, confidence=95), io)
    cmp = photo_steps(t)
    assert cmp["confidence"] == 50 and not cmp["has_reliable_reference"]
    assert run(t, "audio_record", minutes=1, mode="vibration")[0]["recorded"]
    assert "could not find reliable information" in io.asked[0]
    spec = run(t, "spec_compare", distance_m=0.3)[0]
    assert spec["overall"] in ("pass", "warn")   # only the general ISO limit applies
    out, err = run(t, "baseline_store")
    assert not err and out["trust"] == "user_confirmed"


def test_sharp_deviation_is_never_saved(media):
    io = FakeIO(photos=[media.photo], confirms=[True], files={"vibration": media.vib_bad})
    t = make(media, FakeBackend(), io)
    photo_steps(t)
    run(t, "audio_record", minutes=1, mode="vibration")
    assert run(t, "spec_compare", distance_m=0.3)[0]["overall"] == "fail"
    out, err = run(t, "baseline_store")
    assert err and "deviates" in out["refused"]


def test_warning_asks_user_before_saving(media):
    warn_vib = write_vib(media.tmp / "w.csv", amp=0.03, f2=49.0, amp2=0.12)
    io = FakeIO(photos=[media.photo], confirms=[False], files={"vibration": warn_vib})
    t = make(media, FakeBackend(), io)
    photo_steps(t)
    run(t, "audio_record", minutes=1, mode="vibration")
    assert run(t, "spec_compare", distance_m=0.3)[0]["overall"] == "warn"
    out, _ = run(t, "baseline_store")
    assert out["saved"] is False and "Save it" in io.asked[-1]


def test_blurry_photo_reprompted_then_accepted_low_quality(media):
    io = FakeIO(photos=[media.blurry, media.blurry, media.blurry])
    t = make(media, FakeBackend(), io)
    a = run(t, "image_upload", role="full", guidance="g")[0]
    assert not a["accepted"] and a["tries_left"] == 2
    run(t, "image_upload", role="full", guidance="g")
    c = run(t, "image_upload", role="full", guidance="g")[0]
    assert c["accepted"] and c["low_quality"]
    run(t, "vision_analyze", user_model_hint="")
    run(t, "web_search", brand="Acme", model="FM-200", device_type="motor")
    assert run(t, "reference_compare")[0]["confidence"] <= 60


def test_reidentifying_resets_verdict(media):
    io = FakeIO(photos=[media.photo])
    t = make(media, FakeBackend(), io)
    photo_steps(t)
    run(t, "vision_analyze", user_model_hint="FM-300")
    assert t.s.verdict is None
    out, err = run(t, "audio_record", minutes=1, mode="vibration")
    assert err
